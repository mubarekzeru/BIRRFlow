package com.example.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.data.repository.SaveTransactionResult
import com.example.notification.ExpenseNotificationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class SmsProcessingOutcome {
    data class Recorded(val transaction: TransactionEntity) : SmsProcessingOutcome()
    data class DuplicateSkipped(val reason: String) : SmsProcessingOutcome()
    data class FailedIgnored(val reason: String) : SmsProcessingOutcome()
    data class Unrecognized(val reason: String) : SmsProcessingOutcome()
}

data class SmsInboxScanSummary(
    val scannedCount: Int,
    val importedCount: Int,
    val duplicateCount: Int,
    val failedIgnoredCount: Int,
    val permissionGranted: Boolean
)

class CbeSmsProcessor(
    private val context: Context,
    private val repository: FinanceRepository,
    private val notificationManager: ExpenseNotificationManager
) {
    suspend fun processIncomingSms(
        sender: String,
        body: String,
        receivedTimestampMillis: Long = System.currentTimeMillis(),
        requireCbeSender: Boolean = false,
        showNotificationForOutgoing: Boolean = true
    ): SmsProcessingOutcome = withContext(Dispatchers.IO) {
        val parsed = CbeSmsParser.parse(
            sender = sender,
            body = body,
            receivedTimestampMillis = receivedTimestampMillis,
            requireCbeSender = requireCbeSender
        )

        when (parsed) {
            is ParsedSmsResult.Unrecognized -> SmsProcessingOutcome.Unrecognized(parsed.reason)
            is ParsedSmsResult.FailedTransaction -> SmsProcessingOutcome.FailedIgnored(parsed.reason)
            is ParsedSmsResult.Success -> {
                val tx = parsed.transaction
                val initialStatus = if (tx.type == TransactionType.EXPENSE) {
                    TransactionStatus.PENDING_REASON
                } else {
                    TransactionStatus.CONFIRMED
                }

                val saveResult = repository.recordTransaction(
                    type = tx.type,
                    amount = tx.totalAmount,
                    counterpartyName = tx.counterpartyName,
                    timestampMillis = tx.timestampMillis,
                    referenceNumber = tx.referenceNumber,
                    accountBalanceAfter = tx.accountBalanceAfter,
                    categoryId = null,
                    subcategoryId = null,
                    reasonText = "",
                    notes = "",
                    source = TransactionSource.CBE_SMS,
                    smsSender = tx.smsSender,
                    smsHash = tx.smsHash,
                    status = initialStatus,
                    updateReasonMemory = false,
                    baseAmount = tx.amount,
                    totalAmount = tx.totalAmount,
                    serviceCharge = tx.serviceCharge,
                    vatAmount = tx.vat,
                    disasterRecoveryCharge = tx.disasterRecoveryCharge,
                    sourceAccount = tx.sourceAccount,
                    destinationAccount = tx.destinationAccount,
                    bankName = tx.bank,
                    debugSmsRedacted = tx.redactedSmsForDebug,
                    transactionSubtype = tx.transactionSubtype
                )

                when (saveResult) {
                    is SaveTransactionResult.Duplicate -> SmsProcessingOutcome.DuplicateSkipped(saveResult.reason)
                    is SaveTransactionResult.IgnoredFailed -> SmsProcessingOutcome.FailedIgnored(saveResult.message)
                    is SaveTransactionResult.Inserted -> {
                        val savedTx = saveResult.transaction
                        if (showNotificationForOutgoing && savedTx.type == TransactionType.EXPENSE) {
                            val prefs = repository.getPreferencesOnce()
                            if (prefs.notificationsEnabled) {
                                val lookupKey = savedTx.counterpartyName.ifBlank { savedTx.displayCounterpartyName }
                                val suggestions = repository.getSuggestedReasonsForRecipient(lookupKey)
                                val categories = repository.getAllExpenseCategoriesOnce()
                                notificationManager.showOutgoingExpenseNotification(
                                    transaction = savedTx,
                                    topSuggestion = suggestions.firstOrNull(),
                                    defaultCategories = categories
                                )
                            }
                        }
                        SmsProcessingOutcome.Recorded(savedTx)
                    }
                }
            }
        }
    }

    /**
     * Scans the device SMS inbox for CBE transaction alerts when READ_SMS has been explicitly granted.
     * Safely returns permissionGranted=false without crashing if permission is denied or unavailable.
     */
    suspend fun scanSmsInbox(limit: Int = 250): SmsInboxScanSummary = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return@withContext SmsInboxScanSummary(0, 0, 0, 0, permissionGranted = false)
        }

        var scanned = 0
        var imported = 0
        var duplicates = 0
        var failedIgnored = 0

        try {
            val projection = arrayOf(
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE
            )
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)

                while (cursor.moveToNext() && scanned < limit) {
                    val sender = cursor.getString(addrIdx).orEmpty()
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val dateMillis = cursor.getLong(dateIdx)
                    if (!CbeSmsParser.isLikelyCbeSender(sender) && !CbeSmsParser.containsCbeBankIdentifier(body)) {
                        continue
                    }
                    scanned++
                    when (
                        processIncomingSms(
                            sender = sender,
                            body = body,
                            receivedTimestampMillis = dateMillis,
                            requireCbeSender = true,
                            showNotificationForOutgoing = false // Batch scan stays quiet; pending items appear in Dashboard
                        )
                    ) {
                        is SmsProcessingOutcome.Recorded -> imported++
                        is SmsProcessingOutcome.DuplicateSkipped -> duplicates++
                        is SmsProcessingOutcome.FailedIgnored -> failedIgnored++
                        is SmsProcessingOutcome.Unrecognized -> Unit
                    }
                }
            }
            repository.syncAuthoritativeCbeBalanceFromDatabase()
            repository.updatePreferences { it.copy(lastSmsSyncMillis = System.currentTimeMillis()) }
        } catch (_: SecurityException) {
            return@withContext SmsInboxScanSummary(0, 0, 0, 0, permissionGranted = false)
        } catch (_: Exception) {
            // Safely ignore malformed provider responses without logging financial details
        }

        SmsInboxScanSummary(
            scannedCount = scanned,
            importedCount = imported,
            duplicateCount = duplicates,
            failedIgnoredCount = failedIgnored,
            permissionGranted = true
        )
    }
}
