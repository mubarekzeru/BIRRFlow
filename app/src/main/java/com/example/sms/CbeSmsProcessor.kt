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
    val permissionGranted: Boolean,
    val discoveredInstitutions: List<String> = emptyList(),
    val incremental: Boolean = false,
    val pendingReasonCount: Int = 0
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
        val parsed = SmsInstitutionDetector.parseOrDiscover(
            sender = sender,
            body = body,
            receivedTimestampMillis = receivedTimestampMillis,
            requireKnownSender = requireCbeSender
        )

        when (parsed) {
            is MultiBankParseResult.Unrecognized -> SmsProcessingOutcome.Unrecognized(parsed.reason)
            is MultiBankParseResult.FailedTransaction -> SmsProcessingOutcome.FailedIgnored(parsed.reason)
            is MultiBankParseResult.Success -> {
                val multi = parsed.result
                val tx = multi.parsed
                // Every newly imported/detected incoming or outgoing transaction without a saved reason
                // enters the pending-reasons queue. Suggestions are NEVER auto-saved as a user reason.
                val initialStatus = TransactionStatus.PENDING_REASON
                val sourceTag = if (multi.institutionId == "cbe") {
                    TransactionSource.CBE_SMS
                } else {
                    TransactionSource.BANK_SMS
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
                    source = sourceTag,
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
                    transactionSubtype = tx.transactionSubtype,
                    institutionId = multi.institutionId,
                    currency = multi.currency
                )

                when (saveResult) {
                    is SaveTransactionResult.Duplicate -> SmsProcessingOutcome.DuplicateSkipped(saveResult.reason)
                    is SaveTransactionResult.IgnoredFailed -> SmsProcessingOutcome.FailedIgnored(saveResult.message)
                    is SaveTransactionResult.Inserted -> {
                        val savedTx = saveResult.transaction
                        if (showNotificationForOutgoing && savedTx.needsReason) {
                            val prefs = repository.getPreferencesOnce()
                            if (prefs.notificationsEnabled && prefs.askTransactionReasonEnabled) {
                                val smartSuggestions = repository.getReasonSuggestionsForTransaction(savedTx)
                                if (savedTx.type == TransactionType.EXPENSE) {
                                    val lookupKey = savedTx.counterpartyName.ifBlank { savedTx.displayCounterpartyName }
                                    val learned = repository.getSuggestedReasonsForRecipient(lookupKey)
                                    val topExpenseSuggestion = learned.firstOrNull() ?: smartSuggestions.firstOrNull()?.let { s ->
                                        com.example.data.repository.SuggestedReason(
                                            historyId = 0L,
                                            categoryId = s.categoryId,
                                            categoryName = s.categoryName,
                                            subcategoryId = s.subcategoryId,
                                            subcategoryName = s.subcategoryName,
                                            reasonText = s.suggestedReasonText,
                                            usageCount = 1,
                                            lastUsedAt = savedTx.timestampEpochMillis,
                                            score = s.score
                                        )
                                    }
                                    val categories = repository.getAllExpenseCategoriesOnce()
                                    notificationManager.showOutgoingExpenseNotification(
                                        transaction = savedTx,
                                        topSuggestion = topExpenseSuggestion,
                                        defaultCategories = categories
                                    )
                                } else {
                                    val incomeCategories = repository.getAllIncomeCategoriesOnce()
                                    notificationManager.showIncomingTransactionNotification(
                                        transaction = savedTx,
                                        topSuggestion = smartSuggestions.firstOrNull(),
                                        defaultIncomeCategories = incomeCategories
                                    )
                                }
                            }
                        }
                        SmsProcessingOutcome.Recorded(savedTx)
                    }
                }
            }
        }
    }

    /**
     * Scans the device SMS inbox locally to automatically discover Ethiopian banks & digital
     * wallets and import their transactions when READ_SMS has been granted.
     *
     * Historical transactions imported here are added quietly to the Pending Reasons queue
     * (never interrupting the user with dozens of notifications).
     */
    suspend fun scanSmsInbox(
        limit: Int = 500,
        forceFullScan: Boolean = false
    ): SmsInboxScanSummary = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return@withContext SmsInboxScanSummary(0, 0, 0, 0, permissionGranted = false)
        }

        val prefs = repository.getPreferencesOnce()
        val isIncremental = !forceFullScan && prefs.lastSmsSyncMillis > 0L
        val sinceMillis = if (isIncremental) {
            (prefs.lastSmsSyncMillis - 60_000L).coerceAtLeast(0L)
        } else {
            0L
        }
        val maxRowsToInspect = if (isIncremental) 300 else 1500
        val existingInstitutionIds = repository.getAllAccountsOnce().map { it.institutionId }.toSet()

        var inspectedRows = 0
        var scanned = 0
        var imported = 0
        var pendingAdded = 0
        var duplicates = 0
        var failedIgnored = 0
        var newestSmsTimestamp = prefs.lastSmsSyncMillis

        try {
            val projection = arrayOf(
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE
            )
            val selection = if (isIncremental) "${Telephony.Sms.DATE} > ?" else null
            val selectionArgs = if (isIncremental) arrayOf(sinceMillis.toString()) else null

            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)

                while (cursor.moveToNext() && scanned < limit && inspectedRows < maxRowsToInspect) {
                    inspectedRows++
                    val sender = cursor.getString(addrIdx).orEmpty()
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val dateMillis = cursor.getLong(dateIdx)
                    if (dateMillis > newestSmsTimestamp) {
                        newestSmsTimestamp = dateMillis
                    }
                    if (!SmsInstitutionDetector.isLikelyFinancialTransactionSms(sender, body)) {
                        continue
                    }
                    scanned++
                    when (
                        val outcome = processIncomingSms(
                            sender = sender,
                            body = body,
                            receivedTimestampMillis = dateMillis,
                            requireCbeSender = true,
                            showNotificationForOutgoing = false // Batch historical import stays quiet; items enter Pending Reasons queue
                        )
                    ) {
                        is SmsProcessingOutcome.Recorded -> {
                            imported++
                            if (outcome.transaction.needsReason) {
                                pendingAdded++
                            }
                        }
                        is SmsProcessingOutcome.DuplicateSkipped -> duplicates++
                        is SmsProcessingOutcome.FailedIgnored -> failedIgnored++
                        is SmsProcessingOutcome.Unrecognized -> Unit
                    }
                }
            }
            repository.syncAuthoritativeCbeBalanceFromDatabase()
            val syncWatermark = maxOf(newestSmsTimestamp, System.currentTimeMillis())
            repository.updatePreferences { it.copy(lastSmsSyncMillis = syncWatermark) }
        } catch (_: SecurityException) {
            return@withContext SmsInboxScanSummary(0, 0, 0, 0, permissionGranted = false)
        } catch (_: Exception) {
            // Safely ignore malformed provider responses without logging financial details
        }

        val discovered = repository.getAllAccountsOnce()
            .filter { it.institutionId !in existingInstitutionIds }
            .map { it.institutionName }
            .distinct()

        SmsInboxScanSummary(
            scannedCount = scanned,
            importedCount = imported,
            duplicateCount = duplicates,
            failedIgnoredCount = failedIgnored,
            permissionGranted = true,
            discoveredInstitutions = discovered,
            incremental = isIncremental,
            pendingReasonCount = pendingAdded
        )
    }
}
