package com.example.data.repository

import com.example.calendar.EthiopianCalendar
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.InstitutionKind
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.AccountType
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.ExpenseSubcategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.ReasonHistoryEntity
import com.example.data.db.RecipientEntity
import com.example.data.db.RentalPaymentEntity
import com.example.data.db.RentalStatus
import com.example.data.db.ReportRecordEntity
import com.example.data.db.SenderEntity
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.InternalTransferEngine
import com.example.domain.ReasonSuggestionEngine
import com.example.domain.TransactionReasonSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln

data class SuggestedReason(
    val historyId: Long,
    val categoryId: Long,
    val categoryName: String,
    val subcategoryId: Long?,
    val subcategoryName: String,
    val reasonText: String,
    val usageCount: Int,
    val lastUsedAt: Long,
    val score: Double
)

sealed class SaveTransactionResult {
    data class Inserted(val transaction: TransactionEntity) : SaveTransactionResult()
    data class Duplicate(val existingId: Long, val reason: String) : SaveTransactionResult()
    data class IgnoredFailed(val message: String) : SaveTransactionResult()
}

data class BackupRestoreSummary(
    val transactionsRestored: Int,
    val tenantsRestored: Int,
    val rentalPaymentsRestored: Int,
    val reasonHistoriesRestored: Int,
    val categoriesRestored: Int,
    val additionalRecordsRestored: Int = 0
)

class FinanceRepository(private val db: AppDatabase) {

    val accounts: Flow<List<AccountEntity>> = db.accountDao().observeAll()
    val transactions: Flow<List<TransactionEntity>> = db.transactionDao().observeAll()
    val pendingExpenses: Flow<List<TransactionEntity>> = db.transactionDao().observePendingExpenses()
    val pendingReasons: Flow<List<TransactionEntity>> = db.transactionDao().observePendingReasons()
    val skippedReasons: Flow<List<TransactionEntity>> = db.transactionDao().observeSkippedReasons()
    val incomeCategories: Flow<List<IncomeCategoryEntity>> = db.incomeCategoryDao().observeAll()
    val expenseCategories: Flow<List<ExpenseCategoryEntity>> = db.expenseCategoryDao().observeAll()
    val expenseSubcategories: Flow<List<ExpenseSubcategoryEntity>> = db.expenseSubcategoryDao().observeAll()
    val recipients: Flow<List<RecipientEntity>> = db.recipientDao().observeAll()
    val senders: Flow<List<SenderEntity>> = db.senderDao().observeAll()
    val reasonHistory: Flow<List<ReasonHistoryEntity>> = db.reasonHistoryDao().observeAll()
    val tenants: Flow<List<TenantEntity>> = db.tenantDao().observeAll()
    val rentalPayments: Flow<List<RentalPaymentEntity>> = db.rentalPaymentDao().observeAll()
    val additionalRecords: Flow<List<AdditionalRecordEntity>> = db.additionalRecordDao().observeAll()
    val reports: Flow<List<ReportRecordEntity>> = db.reportRecordDao().observeAll()
    val preferences: Flow<UserPreferenceEntity> = db.userPreferenceDao().observe().map {
        it ?: UserPreferenceEntity()
    }

    suspend fun ensureDefaultsSeeded() = withContext(Dispatchers.IO) {
        if (db.userPreferenceDao().getOnce() == null) {
            db.userPreferenceDao().save(UserPreferenceEntity())
        }
        val existingIncome = db.incomeCategoryDao().getAllOnce()
        if (existingIncome.isEmpty()) {
            DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES.forEachIndexed { idx, name ->
                db.incomeCategoryDao().insert(IncomeCategoryEntity(name = name, isDefault = true, sortOrder = idx))
            }
        }
        val existingExpense = db.expenseCategoryDao().getAllOnce()
        if (existingExpense.isEmpty()) {
            DefaultFinanceCatalog.DEFAULT_EXPENSE_CATEGORIES.forEachIndexed { idx, name ->
                db.expenseCategoryDao().insert(ExpenseCategoryEntity(name = name, isDefault = true, sortOrder = idx))
            }
        }
        val miscCat = db.expenseCategoryDao().findByName(DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY)
        if (miscCat != null) {
            val existingSubs = db.expenseSubcategoryDao().getAllOnce().filter { it.categoryId == miscCat.id }
            if (existingSubs.isEmpty()) {
                DefaultFinanceCatalog.DEFAULT_MISC_SUBCATEGORIES.forEach { subName ->
                    db.expenseSubcategoryDao().insert(
                        ExpenseSubcategoryEntity(categoryId = miscCat.id, name = subName, isDefault = true)
                    )
                }
            }
        }
        syncAuthoritativeCbeBalanceFromDatabase()
    }

    suspend fun getPreferencesOnce(): UserPreferenceEntity = withContext(Dispatchers.IO) {
        db.userPreferenceDao().getOnce() ?: UserPreferenceEntity()
    }

    suspend fun updatePreferences(transform: (UserPreferenceEntity) -> UserPreferenceEntity) =
        withContext(Dispatchers.IO) {
            val current = db.userPreferenceDao().getOnce() ?: UserPreferenceEntity()
            db.userPreferenceDao().save(transform(current))
        }

    /**
     * Updates the persisted authoritative CBE balance ONLY when the incoming CBE SMS carries an
     * explicit bank-reported balance AND its timestamp is newer than (or equal to) the newest
     * previously recorded balance timestamp. Older SMS messages never overwrite a newer balance.
     */
    suspend fun updateAuthoritativeCbeBalanceIfNewer(
        reportedBalance: Double,
        smsTimestampMillis: Long
    ) = withContext(Dispatchers.IO) {
        if (reportedBalance.isNaN() || reportedBalance.isInfinite() || reportedBalance < 0.0) return@withContext
        val current = db.userPreferenceDao().getOnce() ?: UserPreferenceEntity()
        val shouldUpdate = current.latestCbeBalance == null ||
            smsTimestampMillis >= current.latestCbeBalanceTimestamp
        if (shouldUpdate) {
            db.userPreferenceDao().save(
                current.copy(
                    latestCbeBalance = reportedBalance,
                    latestCbeBalanceTimestamp = smsTimestampMillis
                )
            )
        }
    }

    /**
     * Synchronizes the persisted authoritative CBE balance from the newest valid CBE SMS already
     * stored in Room without modifying or deleting any historical transactions.
     */
    suspend fun syncAuthoritativeCbeBalanceFromDatabase(clearIfNone: Boolean = false): Double? =
        withContext(Dispatchers.IO) {
            val latestTx = db.transactionDao().getLatestCbeBalanceTransaction()
            val current = db.userPreferenceDao().getOnce() ?: UserPreferenceEntity()
            if (latestTx != null && latestTx.accountBalanceAfter != null) {
                val txBal = latestTx.accountBalanceAfter
                val txTs = latestTx.timestampEpochMillis
                if (current.latestCbeBalance != txBal || current.latestCbeBalanceTimestamp != txTs) {
                    db.userPreferenceDao().save(
                        current.copy(
                            latestCbeBalance = txBal,
                            latestCbeBalanceTimestamp = txTs
                        )
                    )
                }
                txBal
            } else if (clearIfNone) {
                if (current.latestCbeBalance != null || current.latestCbeBalanceTimestamp != 0L) {
                    db.userPreferenceDao().save(
                        current.copy(latestCbeBalance = null, latestCbeBalanceTimestamp = 0L)
                    )
                }
                null
            } else {
                current.latestCbeBalance
            }
        }

    // ---- Multi-Bank & Multi-Wallet Accounts ----

    suspend fun getAllAccountsOnce(): List<AccountEntity> = withContext(Dispatchers.IO) {
        db.accountDao().getAllOnce()
    }

    suspend fun getAccountById(accountId: Long): AccountEntity? = withContext(Dispatchers.IO) {
        db.accountDao().getById(accountId)
    }

    suspend fun saveAccount(account: AccountEntity): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingAll = db.accountDao().getAllOnce()
        val makePrimary = account.isPrimary || (account.id == 0L && existingAll.isEmpty())
        if (makePrimary) {
            db.accountDao().clearPrimaryFlags()
        }
        val institution = EthiopianInstitutionDirectory.findById(account.institutionId)
        val normalizedCurrency = account.currency.trim().uppercase(Locale.US).ifEmpty { "ETB" }
        val normalizedBalanceSource = when {
            account.currentBalance == null -> BalanceSource.UNKNOWN
            account.balanceSource == BalanceSource.UNKNOWN -> BalanceSource.MANUAL
            else -> account.balanceSource
        }
        val toSave = account.copy(
            institutionName = account.institutionName.trim().ifEmpty { institution?.officialName ?: "Financial Account" },
            institutionKind = account.institutionKind.ifBlank { institution?.kind ?: InstitutionKind.BANK },
            nickname = account.nickname.trim(),
            maskedAccountNumber = account.maskedAccountNumber.trim(),
            currency = normalizedCurrency,
            balanceSource = normalizedBalanceSource,
            lastSyncedAt = if (account.currentBalance != null && account.lastSyncedAt == 0L) now else account.lastSyncedAt,
            isPrimary = makePrimary,
            createdAt = if (account.createdAt == 0L) now else account.createdAt
        )
        if (toSave.id == 0L) {
            db.accountDao().insert(toSave)
        } else {
            db.accountDao().update(toSave)
            toSave.id
        }
    }

    suspend fun updateManualAccountBalance(
        accountId: Long,
        newBalance: Double,
        currency: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (newBalance.isNaN() || newBalance.isInfinite() || newBalance < 0.0) return@withContext false
        val existing = db.accountDao().getById(accountId) ?: return@withContext false
        val now = System.currentTimeMillis()
        db.accountDao().update(
            existing.copy(
                currentBalance = newBalance,
                currency = currency?.trim()?.uppercase(Locale.US)?.ifEmpty { existing.currency } ?: existing.currency,
                balanceSource = BalanceSource.MANUAL,
                lastSyncedAt = now
            )
        )
        true
    }

    suspend fun setAccountIncludedInTotal(accountId: Long, include: Boolean) = withContext(Dispatchers.IO) {
        val existing = db.accountDao().getById(accountId) ?: return@withContext
        db.accountDao().update(
            existing.copy(includeInTotal = include)
        )
    }

    suspend fun setAccountStatus(accountId: Long, status: String) = withContext(Dispatchers.IO) {
        val existing = db.accountDao().getById(accountId) ?: return@withContext
        db.accountDao().update(
            existing.copy(accountStatus = status)
        )
    }

    suspend fun setPrimaryAccount(accountId: Long) = withContext(Dispatchers.IO) {
        val existing = db.accountDao().getById(accountId) ?: return@withContext
        db.accountDao().clearPrimaryFlags()
        db.accountDao().update(
            existing.copy(
                isPrimary = true,
                accountStatus = AccountStatus.ACTIVE
            )
        )
    }

    /**
     * Deletes an account cleanly while preserving ALL historical transactions by setting
     * transaction.accountId = NULL first. Unrelated financial history is never deleted.
     */
    suspend fun deleteAccountKeepingTransactions(accountId: Long) = withContext(Dispatchers.IO) {
        db.transactionDao().unlinkAccountFromTransactions(accountId)
        db.additionalRecordDao().unlinkAccount(accountId)
        db.accountDao().deleteById(accountId)
    }

    /**
     * Updates a specific account's authoritative balance ONLY when the incoming SMS carries an
     * explicit balance and its timestamp is newer than (or equal to) the account's last sync time.
     * Older SMS messages NEVER overwrite a newer balance, and accounts remain strictly isolated.
     */
    suspend fun updateAccountAuthoritativeBalanceIfNewer(
        accountId: Long,
        reportedBalance: Double,
        smsTimestampMillis: Long,
        balanceSource: String = BalanceSource.BANK_REPORTED
    ) = withContext(Dispatchers.IO) {
        if (reportedBalance.isNaN() || reportedBalance.isInfinite() || reportedBalance < 0.0) return@withContext
        val account = db.accountDao().getById(accountId) ?: return@withContext
        val isUnverifiedSource = account.balanceSource == BalanceSource.UNKNOWN ||
            account.balanceSource == BalanceSource.ESTIMATED
        val shouldUpdate = account.currentBalance == null ||
            isUnverifiedSource ||
            smsTimestampMillis >= account.lastSyncedAt
        if (shouldUpdate) {
            db.accountDao().update(
                account.copy(
                    currentBalance = reportedBalance,
                    balanceSource = balanceSource,
                    lastSyncedAt = smsTimestampMillis
                )
            )
        }
    }

    suspend fun syncAccountBalanceFromDatabase(accountId: Long) = withContext(Dispatchers.IO) {
        val account = db.accountDao().getById(accountId) ?: return@withContext
        val latestSms = db.transactionDao().getLatestSmsBalanceForAccount(accountId)
        if (latestSms != null && latestSms.accountBalanceAfter != null) {
            db.accountDao().update(
                account.copy(
                    currentBalance = latestSms.accountBalanceAfter,
                    balanceSource = BalanceSource.BANK_REPORTED,
                    lastSyncedAt = latestSms.timestampEpochMillis
                )
            )
        } else if (account.balanceSource == BalanceSource.BANK_REPORTED ||
            account.balanceSource == BalanceSource.SMS_DERIVED
        ) {
            db.accountDao().update(
                account.copy(
                    currentBalance = null,
                    balanceSource = BalanceSource.UNKNOWN,
                    lastSyncedAt = 0L
                )
            )
        }
    }

    /**
     * Resolves an existing account for an incoming bank/wallet SMS or creates a new real account
     * record automatically when that institution/account mask has not been added yet.
     */
    suspend fun findOrCreateAccountForSms(
        institutionId: String,
        bankName: String,
        maskedAccountNumber: String,
        currency: String = "ETB"
    ): Long = withContext(Dispatchers.IO) {
        val cleanInstId = institutionId.trim().lowercase(Locale.US).ifEmpty {
            EthiopianInstitutionDirectory.inferInstitutionId(bankName)
        }
        val cleanMask = maskedAccountNumber.trim()
        val maskLast4 = extractLastFourDigits(cleanMask)
        val existingForInst = db.accountDao().getByInstitution(cleanInstId)

        if (cleanMask.isNotEmpty()) {
            val exact = existingForInst.firstOrNull {
                it.maskedAccountNumber.equals(cleanMask, ignoreCase = true)
            }
            if (exact != null) return@withContext exact.id

            if (maskLast4 != null) {
                val suffixMatch = existingForInst.firstOrNull {
                    extractLastFourDigits(it.maskedAccountNumber) == maskLast4
                }
                if (suffixMatch != null) {
                    if (suffixMatch.maskedAccountNumber.length < cleanMask.length) {
                        db.accountDao().update(
                            suffixMatch.copy(maskedAccountNumber = cleanMask)
                        )
                    }
                    return@withContext suffixMatch.id
                }
            }

            // Adopt an unmasked single account for this institution if one exists
            val unmasked = existingForInst.firstOrNull { it.maskedAccountNumber.isBlank() }
            if (unmasked != null) {
                db.accountDao().update(
                    unmasked.copy(maskedAccountNumber = cleanMask)
                )
                return@withContext unmasked.id
            }
        } else if (existingForInst.isNotEmpty()) {
            return@withContext existingForInst.first().id
        }

        val info = EthiopianInstitutionDirectory.findById(cleanInstId)
        val isWallet = info?.kind == InstitutionKind.WALLET
        val label = when {
            isWallet -> "${info.shortName} Wallet"
            maskLast4 != null -> "Account ••••$maskLast4"
            else -> "Primary Account"
        }
        saveAccount(
            AccountEntity(
                institutionId = cleanInstId,
                institutionName = info?.officialName ?: bankName.ifBlank { "Financial Institution" },
                institutionKind = info?.kind ?: InstitutionKind.BANK,
                nickname = label,
                maskedAccountNumber = cleanMask,
                accountType = if (isWallet) AccountType.MOBILE_WALLET else AccountType.SAVINGS,
                currency = currency.trim().uppercase(Locale.US).ifEmpty { "ETB" },
                currentBalance = null,
                balanceSource = BalanceSource.UNKNOWN,
                lastSyncedAt = 0L,
                includeInTotal = true,
                accountStatus = AccountStatus.ACTIVE,
                isPrimary = db.accountDao().getAllOnce().isEmpty()
            )
        )
    }

    suspend fun setTransactionInternalTransfer(txId: Long, isInternal: Boolean) = withContext(Dispatchers.IO) {
        val tx = db.transactionDao().getById(txId) ?: return@withContext
        val linked = tx.linkedTransferId
        db.transactionDao().setInternalTransferLink(txId, isInternal, if (isInternal) linked else null)
        if (!isInternal && linked != null) {
            db.transactionDao().setInternalTransferLink(linked, false, null)
        }
    }

    // ---- Transactions & Duplicate Protection ----

    suspend fun recordTransaction(
        type: String,
        amount: Double,
        counterpartyName: String,
        timestampMillis: Long,
        referenceNumber: String = "",
        accountBalanceAfter: Double? = null,
        categoryId: Long? = null,
        subcategoryId: Long? = null,
        reasonText: String = "",
        notes: String = "",
        source: String = TransactionSource.MANUAL,
        smsSender: String = "",
        smsHash: String = "",
        status: String = TransactionStatus.CONFIRMED,
        explicitEthYear: Int? = null,
        explicitEthMonth: Int? = null,
        explicitEthDay: Int? = null,
        isRentalRelated: Boolean = false,
        updateReasonMemory: Boolean = true,
        baseAmount: Double = amount,
        totalAmount: Double = amount,
        serviceCharge: Double = 0.0,
        vatAmount: Double = 0.0,
        disasterRecoveryCharge: Double = 0.0,
        sourceAccount: String = "",
        destinationAccount: String = "",
        bankName: String = "CBE",
        debugSmsRedacted: String = "",
        transactionSubtype: String = TransactionSubtype.TRANSFER,
        accountId: Long? = null,
        institutionId: String = "",
        currency: String = "ETB",
        isInternalTransfer: Boolean = false,
        linkedTransferId: Long? = null
    ): SaveTransactionResult = withContext(Dispatchers.IO) {
        if (status == TransactionStatus.FAILED) {
            return@withContext SaveTransactionResult.IgnoredFailed("Failed transactions are never registered as completed.")
        }
        val effectiveAmount = if (type == TransactionType.EXPENSE && totalAmount > 0.0) totalAmount else amount
        if (effectiveAmount <= 0.0) {
            return@withContext SaveTransactionResult.IgnoredFailed("Amount must be positive.")
        }

        val resolvedInstitutionId = institutionId.trim().lowercase(Locale.US).ifEmpty {
            EthiopianInstitutionDirectory.inferInstitutionId(bankName)
        }
        val resolvedBankName = bankName.trim().ifEmpty {
            EthiopianInstitutionDirectory.findById(resolvedInstitutionId)?.shortName ?: "CBE"
        }
        val resolvedCurrency = currency.trim().uppercase(Locale.US).ifEmpty { "ETB" }
        val isSms = TransactionSource.isSmsSource(source)

        val cleanRef = referenceNumber.trim()
        val rawCounterparty = counterpartyName.trim()
        // Never invent a recipient, sender, or institution name when absent
        val cleanCounterparty = if (rawCounterparty.isNotEmpty() && !com.example.domain.InternalTransferEngine.isUnidentifiedInstitutionName(rawCounterparty)) {
            rawCounterparty
        } else {
            ""
        }
        val normalizedKey = normalizeKey(cleanCounterparty)

        // Duplicate Check 1: Reference number (allow opposite-direction leg from a DIFFERENT institution
        // so cross-bank internal transfers sharing one reference number can both be recorded and linked)
        if (cleanRef.isNotEmpty()) {
            val existingByRef = db.transactionDao().findAllByReference(cleanRef)
                .firstOrNull { ex ->
                    ex.institutionId.equals(resolvedInstitutionId, ignoreCase = true) &&
                        ex.type == type
                }
            if (existingByRef != null) {
                return@withContext SaveTransactionResult.Duplicate(
                    existingByRef.id,
                    "Duplicate reference number: $cleanRef"
                )
            }
        }

        // Duplicate Check 2: SMS content SHA-256 hash
        if (smsHash.isNotEmpty()) {
            val existingByHash = db.transactionDao().findBySmsHash(smsHash)
            if (existingByHash != null) {
                return@withContext SaveTransactionResult.Duplicate(
                    existingByHash.id,
                    "Duplicate SMS message detected."
                )
            }
        }

        // Duplicate Check 3: Near-duplicate window for SMS/Import
        if (isSms || source == TransactionSource.EXCEL_IMPORT) {
            val window = if (source == TransactionSource.EXCEL_IMPORT) 86_400_000L else 120_000L
            val nearDup = db.transactionDao().findNearDuplicate(
                type = type,
                amount = effectiveAmount,
                counterpartyKey = normalizedKey,
                timestampMillis = timestampMillis,
                windowMillis = window
            )
            if (nearDup != null &&
                nearDup.institutionId == resolvedInstitutionId &&
                (cleanRef.isEmpty() || nearDup.referenceNumber == cleanRef)
            ) {
                return@withContext SaveTransactionResult.Duplicate(
                    nearDup.id,
                    "Duplicate transaction for $cleanCounterparty ($effectiveAmount $resolvedCurrency)"
                )
            }
        }

        val ethDate = if (explicitEthYear != null && explicitEthMonth != null && explicitEthDay != null &&
            explicitEthYear > 0 && explicitEthMonth in 1..13 && explicitEthDay in 1..30
        ) {
            Triple(explicitEthYear, explicitEthMonth, explicitEthDay)
        } else {
            val computed = EthiopianCalendar.fromEpochMillis(timestampMillis)
            Triple(computed.year, computed.month, computed.day)
        }

        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val dt = Date(timestampMillis)

        // Resolve category & subcategory snapshots
        var resolvedCategoryId = categoryId
        var resolvedCategoryName = ""
        var resolvedSubcategoryName = ""

        if (type == TransactionType.EXPENSE && resolvedCategoryId != null) {
            val cat = db.expenseCategoryDao().getById(resolvedCategoryId)
            if (cat != null) {
                resolvedCategoryName = DefaultFinanceCatalog.normalizeExpenseCategoryName(cat.name)
            }
            if (subcategoryId != null) {
                resolvedSubcategoryName = db.expenseSubcategoryDao().getById(subcategoryId)?.name ?: ""
            }
        } else if (type == TransactionType.INCOME) {
            if (resolvedCategoryId == null && isRentalRelated) {
                resolvedCategoryId = db.incomeCategoryDao().findByName(DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY)?.id
            }
            if (resolvedCategoryId != null) {
                resolvedCategoryName = db.incomeCategoryDao().getById(resolvedCategoryId)?.name ?: ""
            }
        }

        // Auto-link SMS transaction to its matching institution/account record
        val resolvedAccountId = accountId ?: if (isSms) {
            val ownMask = if (type == TransactionType.INCOME) {
                destinationAccount.trim().ifEmpty { sourceAccount.trim() }
            } else {
                sourceAccount.trim().ifEmpty { destinationAccount.trim() }
            }
            findOrCreateAccountForSms(
                institutionId = resolvedInstitutionId,
                bankName = resolvedBankName,
                maskedAccountNumber = ownMask,
                currency = resolvedCurrency
            )
        } else null

        val entity = TransactionEntity(
            referenceNumber = cleanRef,
            type = type,
            transactionSubtype = transactionSubtype,
            amount = effectiveAmount,
            baseAmount = baseAmount,
            totalAmount = effectiveAmount,
            serviceCharge = serviceCharge,
            vatAmount = vatAmount,
            disasterRecoveryCharge = disasterRecoveryCharge,
            sourceAccount = sourceAccount.trim(),
            destinationAccount = destinationAccount.trim(),
            bankName = resolvedBankName,
            accountId = resolvedAccountId,
            institutionId = resolvedInstitutionId,
            currency = resolvedCurrency,
            isInternalTransfer = isInternalTransfer,
            linkedTransferId = linkedTransferId,
            counterpartyName = cleanCounterparty,
            counterpartyKey = normalizedKey,
            timestampEpochMillis = timestampMillis,
            dateString = dateFmt.format(dt),
            timeString = timeFmt.format(dt),
            ethiopianYear = ethDate.first,
            ethiopianMonth = ethDate.second,
            ethiopianDay = ethDate.third,
            accountBalanceAfter = accountBalanceAfter,
            categoryId = resolvedCategoryId,
            categoryNameSnapshot = resolvedCategoryName,
            subcategoryId = subcategoryId,
            subcategoryNameSnapshot = resolvedSubcategoryName,
            reasonText = reasonText.trim(),
            notes = notes.trim(),
            source = source,
            smsSender = smsSender,
            smsHash = smsHash,
            debugSmsRedacted = debugSmsRedacted,
            status = status,
            isRentalRelated = isRentalRelated || resolvedCategoryName == DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY
        )

        val insertedId = db.transactionDao().insert(entity)
        var saved = entity.copy(id = insertedId)

        // Synchronize per-account authoritative balance ONLY from valid bank/wallet SMS with explicit balance
        if (isSms && status != TransactionStatus.FAILED) {
            if (accountBalanceAfter != null) {
                if (resolvedAccountId != null) {
                    updateAccountAuthoritativeBalanceIfNewer(
                        accountId = resolvedAccountId,
                        reportedBalance = accountBalanceAfter,
                        smsTimestampMillis = timestampMillis,
                        balanceSource = BalanceSource.BANK_REPORTED
                    )
                }
                if (resolvedInstitutionId == "cbe") {
                    updateAuthoritativeCbeBalanceIfNewer(
                        reportedBalance = accountBalanceAfter,
                        smsTimestampMillis = timestampMillis
                    )
                }
            } else if (resolvedAccountId != null) {
                // Record discovery/sync time without ever inventing a fake or zero balance
                val acct = db.accountDao().getById(resolvedAccountId)
                if (acct != null && acct.currentBalance == null && timestampMillis > acct.lastSyncedAt) {
                    db.accountDao().update(acct.copy(lastSyncedAt = timestampMillis))
                }
            }
        }

        // Detect and link internal own-account transfers (e.g., CBE -> Telebirr) to prevent double-counting
        if (!saved.isInternalTransfer && saved.status != TransactionStatus.FAILED) {
            saved = detectAndLinkInternalTransfer(saved)
        }

        // Update counterparty directory (skip internal transfers so own accounts don't pollute recipients)
        if (!saved.isInternalTransfer) {
            if (type == TransactionType.EXPENSE) {
                upsertRecipientStats(cleanCounterparty, effectiveAmount, timestampMillis)
                if (updateReasonMemory && status == TransactionStatus.CONFIRMED && resolvedCategoryId != null) {
                    recordReasonMemory(
                        recipientDisplayName = cleanCounterparty,
                        categoryId = resolvedCategoryId,
                        categoryName = resolvedCategoryName,
                        subcategoryId = subcategoryId,
                        subcategoryName = resolvedSubcategoryName,
                        reasonText = reasonText.trim().ifEmpty {
                            resolvedSubcategoryName.ifEmpty { resolvedCategoryName }
                        }
                    )
                }
            } else {
                upsertSenderStats(cleanCounterparty, effectiveAmount, timestampMillis, resolvedCategoryId)
            }
        }

        SaveTransactionResult.Inserted(saved)
    }

    private suspend fun detectAndLinkInternalTransfer(saved: TransactionEntity): TransactionEntity {
        val oppositeType = if (saved.type == TransactionType.EXPENSE) {
            TransactionType.INCOME
        } else {
            TransactionType.EXPENSE
        }

        // Gather both same-reference candidates (up to 24h) and time-window candidates (15 min)
        val candidateMap = LinkedHashMap<Long, TransactionEntity>()
        if (saved.referenceNumber.isNotBlank()) {
            db.transactionDao().findAllByReference(saved.referenceNumber.trim()).forEach { c ->
                candidateMap[c.id] = c
            }
        }
        db.transactionDao().findPotentialTransferCounterparts(
            excludeId = saved.id,
            oppositeType = oppositeType,
            currency = saved.currency,
            timestampMillis = saved.timestampEpochMillis,
            windowMillis = InternalTransferEngine.AMOUNT_TIME_WINDOW_MS
        ).forEach { c ->
            candidateMap[c.id] = c
        }

        val match = InternalTransferEngine.findUnambiguousMatch(
            saved = saved,
            candidates = candidateMap.values.toList()
        ) ?: return saved

        db.transactionDao().setInternalTransferLink(saved.id, true, match.id)
        db.transactionDao().setInternalTransferLink(match.id, true, saved.id)
        return saved.copy(
            isInternalTransfer = true,
            linkedTransferId = match.id,
            status = TransactionStatus.CONFIRMED,
            reasonSkippedAt = 0L
        )
    }

    /**
     * Manually links two opposite-direction transactions as a single confirmed internal transfer
     * between the user's own banks or wallets. Never deletes either SMS/ledger record.
     */
    suspend fun linkTransactionsAsTransfer(txIdA: Long, txIdB: Long): Boolean = withContext(Dispatchers.IO) {
        if (txIdA == txIdB) return@withContext false
        val a = db.transactionDao().getById(txIdA) ?: return@withContext false
        val b = db.transactionDao().getById(txIdB) ?: return@withContext false
        if (a.status == TransactionStatus.FAILED || b.status == TransactionStatus.FAILED) return@withContext false
        if (a.type == b.type) return@withContext false
        if (!a.currency.equals(b.currency, ignoreCase = true)) return@withContext false

        // Unlink any stale previous partner cleanly
        a.linkedTransferId?.takeIf { it != b.id }?.let { oldId ->
            db.transactionDao().setInternalTransferLink(oldId, false, null)
        }
        b.linkedTransferId?.takeIf { it != a.id }?.let { oldId ->
            db.transactionDao().setInternalTransferLink(oldId, false, null)
        }

        db.transactionDao().setInternalTransferLink(a.id, true, b.id)
        db.transactionDao().setInternalTransferLink(b.id, true, a.id)
        recomputeCounterpartyTotals()
        true
    }

    suspend fun unlinkInternalTransfer(txId: Long) = withContext(Dispatchers.IO) {
        val tx = db.transactionDao().getById(txId) ?: return@withContext
        val linkedId = tx.linkedTransferId
        db.transactionDao().setInternalTransferLink(txId, false, null)
        if (linkedId != null) {
            db.transactionDao().setInternalTransferLink(linkedId, false, null)
        }
        recomputeCounterpartyTotals()
    }

    /**
     * Returns opposite-direction unlinked transactions sorted by transfer match likelihood
     * so users can manually link two records as one internal transfer.
     */
    suspend fun findManualTransferLinkCandidates(txId: Long): List<TransactionEntity> =
        withContext(Dispatchers.IO) {
            val tx = db.transactionDao().getById(txId) ?: return@withContext emptyList()
            val all = db.transactionDao().getAllOnce()
            all.filter { candidate ->
                candidate.id != tx.id &&
                    candidate.status != TransactionStatus.FAILED &&
                    !candidate.isInternalTransfer &&
                    candidate.type != tx.type &&
                    candidate.currency.equals(tx.currency, ignoreCase = true)
            }.sortedWith(
                compareByDescending<TransactionEntity> {
                    tx.referenceNumber.isNotBlank() && it.referenceNumber.equals(tx.referenceNumber, ignoreCase = true)
                }.thenByDescending {
                    InternalTransferEngine.amountsCompatible(tx, it)
                }.thenByDescending {
                    InternalTransferEngine.isDifferentOwnAccount(tx, it)
                }.thenBy {
                    abs(it.timestampEpochMillis - tx.timestampEpochMillis)
                }
            ).take(25)
        }

    suspend fun getPendingReasonsOnce(): List<TransactionEntity> = withContext(Dispatchers.IO) {
        db.transactionDao().getPendingReasonsOnce()
    }

    suspend fun getSkippedReasonsOnce(): List<TransactionEntity> = withContext(Dispatchers.IO) {
        db.transactionDao().getSkippedReasonsOnce()
    }

    /**
     * Generates intelligent category/reason suggestions for any incoming or outgoing transaction
     * based on Smart Reason Memory, registered tenants, and transaction descriptions.
     * NEVER mutates or saves unconfirmed suggestions to the transaction record.
     */
    suspend fun getReasonSuggestionsForTransaction(
        transaction: TransactionEntity
    ): List<TransactionReasonSuggestion> = withContext(Dispatchers.IO) {
        val lookupKey = transaction.counterpartyName.ifBlank { transaction.displayCounterpartyName }
        val learnedExpense = if (transaction.type == TransactionType.EXPENSE) {
            getSuggestedReasonsForRecipient(lookupKey)
        } else {
            emptyList()
        }
        ReasonSuggestionEngine.suggestForTransaction(
            transaction = transaction,
            learnedExpenseSuggestions = learnedExpense,
            expenseCategories = db.expenseCategoryDao().getAllOnce(),
            incomeCategories = db.incomeCategoryDao().getAllOnce(),
            senders = db.senderDao().getAllOnce(),
            tenants = db.tenantDao().getAllOnce(),
            priorConfirmedTransactions = db.transactionDao().getAllOnce()
                .filter { it.status == TransactionStatus.CONFIRMED }
        )
    }

    /**
     * Confirms or edits the user-provided reason/category for either an INCOMING or OUTGOING
     * transaction. Supports selecting a category, entering a custom reason text alone, or both.
     * Preserves transaction amount, balances, accounts, and timestamps intact.
     */
    suspend fun confirmTransactionReason(
        transactionId: Long,
        categoryId: Long?,
        subcategoryId: Long?,
        reasonText: String,
        notes: String? = null,
        manualCounterparty: String? = null
    ): TransactionEntity? = withContext(Dispatchers.IO) {
        val existing = db.transactionDao().getById(transactionId) ?: return@withContext null
        val trimmedReason = reasonText.trim()

        var resolvedCategoryId: Long? = null
        var resolvedCategoryName = ""
        var resolvedSubcategoryId: Long? = null
        var resolvedSubcategoryName = ""
        var isRental = existing.isRentalRelated

        if (existing.type == TransactionType.EXPENSE) {
            if (categoryId != null) {
                val category = db.expenseCategoryDao().getById(categoryId) ?: return@withContext null
                val sub = subcategoryId?.let { db.expenseSubcategoryDao().getById(it) }
                resolvedCategoryId = category.id
                resolvedCategoryName = DefaultFinanceCatalog.normalizeExpenseCategoryName(category.name)
                resolvedSubcategoryId = sub?.id
                resolvedSubcategoryName = sub?.name ?: ""
            }
        } else {
            if (categoryId != null) {
                val category = db.incomeCategoryDao().getById(categoryId) ?: return@withContext null
                resolvedCategoryId = category.id
                resolvedCategoryName = category.name
                isRental = isRental || category.name == DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY
            }
        }

        // Require at least a chosen category OR a custom reason text before confirming
        if (resolvedCategoryId == null && trimmedReason.isEmpty()) {
            return@withContext null
        }

        val cleanReason = trimmedReason.ifEmpty {
            resolvedSubcategoryName.ifEmpty { resolvedCategoryName }
        }
        val updatedCounterparty = when {
            manualCounterparty != null && manualCounterparty.trim().isNotEmpty() -> manualCounterparty.trim()
            else -> existing.counterpartyName
        }

        val updated = existing.copy(
            counterpartyName = updatedCounterparty,
            counterpartyKey = normalizeKey(updatedCounterparty),
            categoryId = resolvedCategoryId,
            categoryNameSnapshot = resolvedCategoryName,
            subcategoryId = resolvedSubcategoryId,
            subcategoryNameSnapshot = resolvedSubcategoryName,
            reasonText = cleanReason,
            notes = notes ?: existing.notes,
            status = TransactionStatus.CONFIRMED,
            isRentalRelated = isRental,
            reasonSkippedAt = 0L
        )
        db.transactionDao().update(updated)

        if (updatedCounterparty.isNotBlank() && updatedCounterparty != existing.counterpartyName) {
            recomputeCounterpartyTotals()
        }

        if (updated.type == TransactionType.EXPENSE && resolvedCategoryId != null) {
            val memoryRecipientKey = updated.counterpartyName.ifBlank { updated.displayCounterpartyName }
            recordReasonMemory(
                recipientDisplayName = memoryRecipientKey,
                categoryId = resolvedCategoryId,
                categoryName = resolvedCategoryName,
                subcategoryId = resolvedSubcategoryId,
                subcategoryName = resolvedSubcategoryName,
                reasonText = cleanReason
            )
        } else if (updated.type == TransactionType.INCOME && resolvedCategoryId != null && updated.counterpartyKey.isNotBlank()) {
            val sender = db.senderDao().findByKey(updated.counterpartyKey)
            if (sender != null) {
                db.senderDao().update(sender.copy(preferredIncomeCategoryId = resolvedCategoryId))
            }
        }
        updated
    }

    /**
     * Categorizes multiple selected pending transactions together in one operation.
     * Skips any transaction whose type does not match the chosen category (when a category is given)
     * so incoming and outgoing transactions remain strictly distinguishable.
     */
    suspend fun batchConfirmTransactionReasons(
        transactionIds: List<Long>,
        expectedType: String,
        categoryId: Long?,
        subcategoryId: Long?,
        reasonText: String,
        notes: String? = null
    ): Int = withContext(Dispatchers.IO) {
        var count = 0
        transactionIds.distinct().forEach { txId ->
            val tx = db.transactionDao().getById(txId) ?: return@forEach
            if (tx.type != expectedType) return@forEach
            val res = confirmTransactionReason(
                transactionId = txId,
                categoryId = categoryId,
                subcategoryId = subcategoryId,
                reasonText = reasonText,
                notes = notes
            )
            if (res != null) count++
        }
        count
    }

    /**
     * Marks a pending transaction as skipped/passed so it is removed from the active
     * pending-reasons queue while keeping the real financial transaction in the ledger.
     * Users can still answer skipped transactions later. Never deletes data or alters balances.
     */
    suspend fun skipTransactionReason(transactionId: Long) = withContext(Dispatchers.IO) {
        val existing = db.transactionDao().getById(transactionId) ?: return@withContext
        if (existing.status == TransactionStatus.PENDING_REASON && !existing.isInternalTransfer) {
            db.transactionDao().markReasonSkipped(transactionId, System.currentTimeMillis())
        }
    }

    /**
     * Dismisses all currently active pending reason requests from the queue (marks as skipped).
     * Never deletes transactions, modifies balances/dates/amounts, or touches categorized items.
     */
    suspend fun passAllPendingReasons(): Int = withContext(Dispatchers.IO) {
        db.transactionDao().passAllPendingReasons(System.currentTimeMillis())
    }

    /**
     * Restores a skipped transaction back to the active pending-reasons queue.
     */
    suspend fun unskipTransactionReason(transactionId: Long) = withContext(Dispatchers.IO) {
        val existing = db.transactionDao().getById(transactionId) ?: return@withContext
        if (existing.status == TransactionStatus.PENDING_REASON && existing.reasonSkippedAt > 0L) {
            db.transactionDao().markReasonSkipped(transactionId, 0L)
        }
    }

    suspend fun confirmExpenseReason(
        transactionId: Long,
        categoryId: Long,
        subcategoryId: Long?,
        reasonText: String,
        notes: String? = null,
        manualRecipient: String? = null
    ): TransactionEntity? = confirmTransactionReason(
        transactionId = transactionId,
        categoryId = categoryId,
        subcategoryId = subcategoryId,
        reasonText = reasonText,
        notes = notes,
        manualCounterparty = manualRecipient
    )

    suspend fun updateTransaction(entity: TransactionEntity) = withContext(Dispatchers.IO) {
        val existing = db.transactionDao().getById(entity.id)
        val normalized = entity.copy(
            counterpartyKey = normalizeKey(entity.counterpartyName),
            categoryNameSnapshot = if (entity.type == TransactionType.EXPENSE && entity.categoryNameSnapshot.isNotEmpty()) {
                DefaultFinanceCatalog.normalizeExpenseCategoryName(entity.categoryNameSnapshot)
            } else {
                entity.categoryNameSnapshot
            }
        )
        db.transactionDao().update(normalized)
        if (normalized.type == TransactionType.EXPENSE &&
            normalized.status == TransactionStatus.CONFIRMED &&
            normalized.categoryId != null
        ) {
            recordReasonMemory(
                recipientDisplayName = normalized.counterpartyName,
                categoryId = normalized.categoryId,
                categoryName = normalized.categoryNameSnapshot,
                subcategoryId = normalized.subcategoryId,
                subcategoryName = normalized.subcategoryNameSnapshot,
                reasonText = normalized.reasonText.ifEmpty {
                    normalized.subcategoryNameSnapshot.ifEmpty { normalized.categoryNameSnapshot }
                }
            )
        }
        if (existing != null) {
            recomputeCounterpartyTotals()
        }
    }

    suspend fun deleteTransaction(id: Long) = withContext(Dispatchers.IO) {
        val existing = db.transactionDao().getById(id)
        db.additionalRecordDao().unlinkTransaction(id)
        db.transactionDao().deleteById(id)
        if (existing?.linkedTransferId != null) {
            db.transactionDao().setInternalTransferLink(existing.linkedTransferId, false, null)
        }
        recomputeCounterpartyTotals()
        syncAuthoritativeCbeBalanceFromDatabase(clearIfNone = true)
        if (existing?.accountId != null) {
            syncAccountBalanceFromDatabase(existing.accountId)
        }
    }

    suspend fun getTransactionById(id: Long): TransactionEntity? = withContext(Dispatchers.IO) {
        db.transactionDao().getById(id)
    }

    // ---- Smart Reason Memory ----

    /**
     * Ranks previously confirmed reasons for a recipient by combining frequency and recency.
     * Supports multiple distinct reasons per recipient.
     */
    suspend fun getSuggestedReasonsForRecipient(recipientName: String): List<SuggestedReason> =
        withContext(Dispatchers.IO) {
            val key = normalizeKey(recipientName)
            if (key.isEmpty()) return@withContext emptyList()
            val records = db.reasonHistoryDao().getForRecipient(key)
            val now = System.currentTimeMillis()
            records.map { item ->
                val ageDays = ((now - item.lastUsedAt).coerceAtLeast(0L)) / 86_400_000.0
                val recencyBonus = 1.0 / (1.0 + ageDays / 14.0)
                val frequencyScore = ln(item.usageCount.toDouble() + 1.0) * 1.6
                SuggestedReason(
                    historyId = item.id,
                    categoryId = item.categoryId,
                    categoryName = item.categoryName,
                    subcategoryId = item.subcategoryId,
                    subcategoryName = item.subcategoryName,
                    reasonText = item.reasonText,
                    usageCount = item.usageCount,
                    lastUsedAt = item.lastUsedAt,
                    score = frequencyScore + recencyBonus * 2.0
                )
            }.sortedByDescending { it.score }
        }

    suspend fun recordReasonMemory(
        recipientDisplayName: String,
        categoryId: Long,
        categoryName: String,
        subcategoryId: Long?,
        subcategoryName: String,
        reasonText: String
    ) = withContext(Dispatchers.IO) {
        val key = normalizeKey(recipientDisplayName)
        if (key.isEmpty()) return@withContext
        val normalizedCatName = DefaultFinanceCatalog.normalizeExpenseCategoryName(categoryName)
        val cleanReason = reasonText.trim().ifEmpty { subcategoryName.ifEmpty { normalizedCatName } }
        val existing = db.reasonHistoryDao().findExact(key, categoryId, subcategoryId, cleanReason)
        if (existing != null) {
            db.reasonHistoryDao().update(
                existing.copy(
                    recipientDisplayName = recipientDisplayName.trim(),
                    categoryName = normalizedCatName,
                    subcategoryName = subcategoryName,
                    usageCount = existing.usageCount + 1,
                    lastUsedAt = System.currentTimeMillis()
                )
            )
        } else {
            db.reasonHistoryDao().upsert(
                ReasonHistoryEntity(
                    recipientKey = key,
                    recipientDisplayName = recipientDisplayName.trim(),
                    categoryId = categoryId,
                    categoryName = normalizedCatName,
                    subcategoryId = subcategoryId,
                    subcategoryName = subcategoryName,
                    reasonText = cleanReason,
                    usageCount = 1,
                    lastUsedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun updateReasonHistory(entity: ReasonHistoryEntity) = withContext(Dispatchers.IO) {
        db.reasonHistoryDao().update(entity)
    }

    suspend fun deleteReasonHistory(id: Long) = withContext(Dispatchers.IO) {
        db.reasonHistoryDao().deleteById(id)
    }

    // ---- Categories & Subcategories ----

    suspend fun addExpenseCategory(name: String): Long? = withContext(Dispatchers.IO) {
        val normalized = DefaultFinanceCatalog.normalizeExpenseCategoryName(name)
        if (normalized.isBlank()) return@withContext null
        val existing = db.expenseCategoryDao().findByName(normalized)
        if (existing != null) return@withContext existing.id
        val nextOrder = db.expenseCategoryDao().getAllOnce().size
        db.expenseCategoryDao().insert(ExpenseCategoryEntity(name = normalized, isDefault = false, sortOrder = nextOrder))
    }

    suspend fun updateExpenseCategory(entity: ExpenseCategoryEntity, newName: String): Boolean =
        withContext(Dispatchers.IO) {
            val normalized = DefaultFinanceCatalog.normalizeExpenseCategoryName(newName)
            if (normalized.isBlank() || DefaultFinanceCatalog.isLegacyMergedFoodCategory(newName)) return@withContext false
            db.expenseCategoryDao().update(entity.copy(name = normalized))
            true
        }

    suspend fun deleteExpenseCategory(entity: ExpenseCategoryEntity) = withContext(Dispatchers.IO) {
        db.expenseCategoryDao().delete(entity)
    }

    suspend fun addExpenseSubcategory(categoryId: Long, name: String): Long? = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext null
        val existing = db.expenseSubcategoryDao().findByName(categoryId, trimmed)
        if (existing != null) return@withContext existing.id
        db.expenseSubcategoryDao().insert(ExpenseSubcategoryEntity(categoryId = categoryId, name = trimmed, isDefault = false))
    }

    suspend fun updateExpenseSubcategory(entity: ExpenseSubcategoryEntity, newName: String) =
        withContext(Dispatchers.IO) {
            val trimmed = newName.trim()
            if (trimmed.isNotEmpty()) {
                db.expenseSubcategoryDao().update(entity.copy(name = trimmed))
            }
        }

    suspend fun deleteExpenseSubcategory(entity: ExpenseSubcategoryEntity) = withContext(Dispatchers.IO) {
        db.expenseSubcategoryDao().delete(entity)
    }

    suspend fun addIncomeCategory(name: String): Long? = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext null
        val existing = db.incomeCategoryDao().findByName(trimmed)
        if (existing != null) return@withContext existing.id
        val nextOrder = db.incomeCategoryDao().getAllOnce().size
        db.incomeCategoryDao().insert(IncomeCategoryEntity(name = trimmed, isDefault = false, sortOrder = nextOrder))
    }

    suspend fun updateIncomeCategory(entity: IncomeCategoryEntity, newName: String) = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            db.incomeCategoryDao().update(entity.copy(name = trimmed))
        }
    }

    suspend fun deleteIncomeCategory(entity: IncomeCategoryEntity) = withContext(Dispatchers.IO) {
        db.incomeCategoryDao().delete(entity)
    }

    suspend fun getAllExpenseCategoriesOnce(): List<ExpenseCategoryEntity> =
        withContext(Dispatchers.IO) { db.expenseCategoryDao().getAllOnce() }

    suspend fun getAllExpenseSubcategoriesOnce(): List<ExpenseSubcategoryEntity> =
        withContext(Dispatchers.IO) { db.expenseSubcategoryDao().getAllOnce() }

    suspend fun getAllIncomeCategoriesOnce(): List<IncomeCategoryEntity> =
        withContext(Dispatchers.IO) { db.incomeCategoryDao().getAllOnce() }

    // ---- Counterparties ----

    private suspend fun upsertRecipientStats(name: String, amount: Double, timestampMillis: Long) {
        val key = normalizeKey(name)
        if (key.isEmpty()) return
        val existing = db.recipientDao().findByKey(key)
        if (existing != null) {
            db.recipientDao().update(
                existing.copy(
                    displayName = name.trim(),
                    totalSent = existing.totalSent + amount,
                    transactionCount = existing.transactionCount + 1,
                    lastTransactionAt = maxOf(existing.lastTransactionAt, timestampMillis)
                )
            )
        } else {
            db.recipientDao().upsert(
                RecipientEntity(
                    normalizedName = key,
                    displayName = name.trim(),
                    totalSent = amount,
                    transactionCount = 1,
                    lastTransactionAt = timestampMillis
                )
            )
        }
    }

    private suspend fun upsertSenderStats(name: String, amount: Double, timestampMillis: Long, categoryId: Long?) {
        val key = normalizeKey(name)
        if (key.isEmpty()) return
        val existing = db.senderDao().findByKey(key)
        if (existing != null) {
            db.senderDao().update(
                existing.copy(
                    displayName = name.trim(),
                    totalReceived = existing.totalReceived + amount,
                    transactionCount = existing.transactionCount + 1,
                    lastTransactionAt = maxOf(existing.lastTransactionAt, timestampMillis),
                    preferredIncomeCategoryId = categoryId ?: existing.preferredIncomeCategoryId
                )
            )
        } else {
            db.senderDao().upsert(
                SenderEntity(
                    normalizedName = key,
                    displayName = name.trim(),
                    totalReceived = amount,
                    transactionCount = 1,
                    lastTransactionAt = timestampMillis,
                    preferredIncomeCategoryId = categoryId
                )
            )
        }
    }

    suspend fun updateRecipient(entity: RecipientEntity) = withContext(Dispatchers.IO) {
        db.recipientDao().update(entity)
    }

    suspend fun updateSender(entity: SenderEntity) = withContext(Dispatchers.IO) {
        db.senderDao().update(entity)
    }

    private suspend fun recomputeCounterpartyTotals() {
        val allTx = db.transactionDao().getAllOnce().filter { it.status != TransactionStatus.FAILED }
        val existingRecipients = db.recipientDao().getAllOnce().associateBy { it.normalizedName }
        val existingSenders = db.senderDao().getAllOnce().associateBy { it.normalizedName }

        val expGroups = allTx.filter { it.type == TransactionType.EXPENSE && it.counterpartyKey.isNotBlank() }
            .groupBy { it.counterpartyKey }
        expGroups.forEach { (key, list) ->
            val old = existingRecipients[key]
            val latest = list.maxByOrNull { it.timestampEpochMillis }
            db.recipientDao().upsert(
                RecipientEntity(
                    id = old?.id ?: 0L,
                    normalizedName = key,
                    displayName = latest?.counterpartyName ?: old?.displayName ?: key,
                    phoneNumber = old?.phoneNumber ?: "",
                    totalSent = list.sumOf { it.amount },
                    transactionCount = list.size,
                    lastTransactionAt = latest?.timestampEpochMillis ?: 0L,
                    notes = old?.notes ?: ""
                )
            )
        }

        val incGroups = allTx.filter { it.type == TransactionType.INCOME && it.counterpartyKey.isNotBlank() }
            .groupBy { it.counterpartyKey }
        incGroups.forEach { (key, list) ->
            val old = existingSenders[key]
            val latest = list.maxByOrNull { it.timestampEpochMillis }
            db.senderDao().upsert(
                SenderEntity(
                    id = old?.id ?: 0L,
                    normalizedName = key,
                    displayName = latest?.counterpartyName ?: old?.displayName ?: key,
                    phoneNumber = old?.phoneNumber ?: "",
                    totalReceived = list.sumOf { it.amount },
                    transactionCount = list.size,
                    lastTransactionAt = latest?.timestampEpochMillis ?: 0L,
                    preferredIncomeCategoryId = old?.preferredIncomeCategoryId,
                    notes = old?.notes ?: ""
                )
            )
        }
    }

    // ---- Rental Management ----

    suspend fun upsertTenant(tenant: TenantEntity): Long = withContext(Dispatchers.IO) {
        if (tenant.id == 0L) {
            val existing = db.tenantDao().findByName(tenant.name.trim())
            if (existing != null) {
                db.tenantDao().update(
                    existing.copy(
                        phoneNumber = tenant.phoneNumber.ifBlank { existing.phoneNumber },
                        unitLabel = tenant.unitLabel.ifBlank { existing.unitLabel },
                        expectedMonthlyRent = if (tenant.expectedMonthlyRent > 0) tenant.expectedMonthlyRent else existing.expectedMonthlyRent,
                        isActive = tenant.isActive,
                        notes = tenant.notes.ifBlank { existing.notes }
                    )
                )
                return@withContext existing.id
            }
        }
        db.tenantDao().insert(tenant.copy(name = tenant.name.trim()))
    }

    suspend fun deleteTenant(tenant: TenantEntity) = withContext(Dispatchers.IO) {
        db.tenantDao().delete(tenant)
    }

    suspend fun recordRentalPayment(
        tenantId: Long,
        ethiopianYear: Int,
        ethiopianMonth: Int,
        expectedAmount: Double,
        paidAmount: Double,
        paymentDateMillis: Long?,
        notes: String = "",
        source: String = TransactionSource.MANUAL,
        alsoRecordIncomeTransaction: Boolean = true
    ): RentalPaymentEntity = withContext(Dispatchers.IO) {
        val tenant = db.tenantDao().getById(tenantId)
        val existing = db.rentalPaymentDao().findForTenantMonth(tenantId, ethiopianYear, ethiopianMonth)
        val effectiveExpected = if (expectedAmount > 0) expectedAmount else (tenant?.expectedMonthlyRent ?: 0.0)
        val totalPaid = (existing?.paidAmount ?: 0.0) + paidAmount

        val todayEth = EthiopianCalendar.todayEthiopic()
        val isPastMonth = ethiopianYear < todayEth.year ||
            (ethiopianYear == todayEth.year && ethiopianMonth < todayEth.month)

        val status = when {
            totalPaid >= effectiveExpected && effectiveExpected > 0 -> RentalStatus.PAID
            totalPaid > 0.0 -> RentalStatus.PARTIAL
            isPastMonth -> RentalStatus.OVERDUE
            else -> RentalStatus.UNPAID
        }

        val payMillis = paymentDateMillis ?: System.currentTimeMillis()
        val payDateText = EthiopianCalendar.fromEpochMillis(payMillis).formatAmharic()

        var linkedTxId = existing?.transactionId
        if (alsoRecordIncomeTransaction && paidAmount > 0.0 && tenant != null) {
            val rentalCatId = db.incomeCategoryDao().findByName(DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY)?.id
            val saveRes = recordTransaction(
                type = TransactionType.INCOME,
                amount = paidAmount,
                counterpartyName = tenant.name,
                timestampMillis = payMillis,
                categoryId = rentalCatId,
                reasonText = "Rent ${EthiopianCalendar.monthNameAmharic(ethiopianMonth)} $ethiopianYear",
                notes = notes.ifBlank { "Tenant rent payment (${tenant.unitLabel.ifBlank { "Rental" }})" },
                source = source,
                status = TransactionStatus.CONFIRMED,
                explicitEthYear = ethiopianYear,
                explicitEthMonth = ethiopianMonth,
                explicitEthDay = EthiopianCalendar.fromEpochMillis(payMillis).day,
                isRentalRelated = true
            )
            if (saveRes is SaveTransactionResult.Inserted) {
                linkedTxId = saveRes.transaction.id
            }
        }

        val record = RentalPaymentEntity(
            id = existing?.id ?: 0L,
            tenantId = tenantId,
            ethiopianYear = ethiopianYear,
            ethiopianMonth = ethiopianMonth,
            expectedAmount = effectiveExpected,
            paidAmount = totalPaid,
            paymentDateMillis = if (totalPaid > 0) payMillis else existing?.paymentDateMillis,
            paymentDateText = if (totalPaid > 0) payDateText else (existing?.paymentDateText ?: ""),
            transactionId = linkedTxId,
            status = status,
            source = source,
            notes = notes.ifBlank { existing?.notes ?: "" }
        )
        val id = db.rentalPaymentDao().upsert(record)
        record.copy(id = id)
    }

    suspend fun deleteRentalPayment(id: Long) = withContext(Dispatchers.IO) {
        db.rentalPaymentDao().deleteById(id)
    }

    // ---- Reports ----

    suspend fun saveReportRecord(record: ReportRecordEntity): Long = withContext(Dispatchers.IO) {
        db.reportRecordDao().insert(record)
    }

    suspend fun deleteReportRecord(id: Long) = withContext(Dispatchers.IO) {
        db.reportRecordDao().deleteById(id)
    }

    suspend fun getAllTransactionsOnce(): List<TransactionEntity> =
        withContext(Dispatchers.IO) { db.transactionDao().getAllOnce() }

    suspend fun getAllTenantsOnce(): List<TenantEntity> =
        withContext(Dispatchers.IO) { db.tenantDao().getAllOnce() }

    suspend fun getAllRentalPaymentsOnce(): List<RentalPaymentEntity> =
        withContext(Dispatchers.IO) { db.rentalPaymentDao().getAllOnce() }

    // ---- Additional Structured Records ----

    suspend fun getAllAdditionalRecordsOnce(): List<AdditionalRecordEntity> =
        withContext(Dispatchers.IO) { db.additionalRecordDao().getAllOnce() }

    suspend fun saveAdditionalRecord(record: AdditionalRecordEntity): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalizedReasons = AdditionalRecordEntity.encodeReasons(record.reasonsList)
        val primaryCat = record.primaryCategory.trim().ifBlank {
            AdditionalRecordEntity.decodeReasons(normalizedReasons).firstOrNull().orEmpty()
        }
        val clean = record.copy(
            reasonsEncoded = normalizedReasons,
            primaryCategory = primaryCat,
            counterpartyName = record.counterpartyName.trim(),
            institutionId = record.institutionId.trim(),
            institutionName = record.institutionName.trim(),
            currency = record.currency.trim().uppercase(Locale.US).ifBlank { "ETB" },
            notes = record.notes.trim(),
            updatedAt = now,
            createdAt = if (record.id == 0L) now else record.createdAt
        )
        if (clean.id == 0L) {
            db.additionalRecordDao().insert(clean)
        } else {
            db.additionalRecordDao().update(clean)
            clean.id
        }
    }

    suspend fun deleteAdditionalRecord(id: Long) = withContext(Dispatchers.IO) {
        db.additionalRecordDao().deleteById(id)
    }

    // ---- Local JSON Backup & Restore ----

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val prefs = getPreferencesOnce()
        root.put("preferences", JSONObject().apply {
            put("themeMode", prefs.themeMode)
            put("calendarSystem", prefs.calendarSystem)
            put("language", prefs.language)
            put("currencyCode", prefs.currencyCode)
            put("openingTrackedBalance", prefs.openingTrackedBalance)
            put("smsAutoDetectEnabled", prefs.smsAutoDetectEnabled)
            put("notificationsEnabled", prefs.notificationsEnabled)
            if (prefs.latestCbeBalance != null) put("latestCbeBalance", prefs.latestCbeBalance)
            put("latestCbeBalanceTimestamp", prefs.latestCbeBalanceTimestamp)
            put("hasCompletedReasonOnboarding", prefs.hasCompletedReasonOnboarding)
            put("askTransactionReasonEnabled", prefs.askTransactionReasonEnabled)
        })

        root.put("incomeCategories", JSONArray().apply {
            db.incomeCategoryDao().getAllOnce().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("isDefault", c.isDefault)
                    put("sortOrder", c.sortOrder)
                })
            }
        })

        root.put("expenseCategories", JSONArray().apply {
            db.expenseCategoryDao().getAllOnce().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", DefaultFinanceCatalog.normalizeExpenseCategoryName(c.name))
                    put("isDefault", c.isDefault)
                    put("sortOrder", c.sortOrder)
                })
            }
        })

        root.put("expenseSubcategories", JSONArray().apply {
            val catNameById = db.expenseCategoryDao().getAllOnce().associate { it.id to it.name }
            db.expenseSubcategoryDao().getAllOnce().forEach { s ->
                put(JSONObject().apply {
                    put("categoryName", catNameById[s.categoryId] ?: DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY)
                    put("name", s.name)
                    put("isDefault", s.isDefault)
                })
            }
        })

        root.put("accounts", JSONArray().apply {
            db.accountDao().getAllOnce().forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("institutionId", a.institutionId)
                    put("institutionName", a.institutionName)
                    put("institutionKind", a.institutionKind)
                    put("nickname", a.nickname)
                    put("maskedAccountNumber", a.maskedAccountNumber)
                    put("accountType", a.accountType)
                    put("currency", a.currency)
                    if (a.currentBalance != null) put("currentBalance", a.currentBalance)
                    put("balanceSource", a.balanceSource)
                    put("lastSyncedAt", a.lastSyncedAt)
                    put("includeInTotal", a.includeInTotal)
                    put("accountStatus", a.accountStatus)
                    put("isPrimary", a.isPrimary)
                })
            }
        })

        root.put("transactions", JSONArray().apply {
            db.transactionDao().getAllOnce().forEach { t ->
                put(JSONObject().apply {
                    put("referenceNumber", t.referenceNumber)
                    put("type", t.type)
                    put("transactionSubtype", t.transactionSubtype)
                    put("amount", t.amount)
                    put("baseAmount", t.baseAmount)
                    put("totalAmount", t.totalAmount)
                    put("serviceCharge", t.serviceCharge)
                    put("vatAmount", t.vatAmount)
                    put("disasterRecoveryCharge", t.disasterRecoveryCharge)
                    put("sourceAccount", t.sourceAccount)
                    put("destinationAccount", t.destinationAccount)
                    put("bankName", t.bankName)
                    if (t.accountId != null) put("accountId", t.accountId)
                    put("institutionId", t.institutionId)
                    put("currency", t.currency)
                    put("isInternalTransfer", t.isInternalTransfer)
                    put("counterpartyName", t.counterpartyName)
                    put("timestampEpochMillis", t.timestampEpochMillis)
                    put("ethiopianYear", t.ethiopianYear)
                    put("ethiopianMonth", t.ethiopianMonth)
                    put("ethiopianDay", t.ethiopianDay)
                    if (t.accountBalanceAfter != null) put("accountBalanceAfter", t.accountBalanceAfter)
                    put("categoryNameSnapshot", t.categoryNameSnapshot)
                    put("subcategoryNameSnapshot", t.subcategoryNameSnapshot)
                    put("reasonText", t.reasonText)
                    put("notes", t.notes)
                    put("source", t.source)
                    put("smsSender", t.smsSender)
                    put("smsHash", t.smsHash)
                    put("status", t.status)
                    put("isRentalRelated", t.isRentalRelated)
                })
            }
        })

        root.put("reasonHistory", JSONArray().apply {
            db.reasonHistoryDao().getAllOnce().forEach { r ->
                put(JSONObject().apply {
                    put("recipientDisplayName", r.recipientDisplayName)
                    put("categoryName", r.categoryName)
                    put("subcategoryName", r.subcategoryName)
                    put("reasonText", r.reasonText)
                    put("usageCount", r.usageCount)
                    put("lastUsedAt", r.lastUsedAt)
                })
            }
        })

        root.put("tenants", JSONArray().apply {
            db.tenantDao().getAllOnce().forEach { t ->
                put(JSONObject().apply {
                    put("name", t.name)
                    put("phoneNumber", t.phoneNumber)
                    put("unitLabel", t.unitLabel)
                    put("expectedMonthlyRent", t.expectedMonthlyRent)
                    put("startEthYear", t.startEthYear)
                    put("startEthMonth", t.startEthMonth)
                    put("isActive", t.isActive)
                    put("notes", t.notes)
                })
            }
        })

        root.put("rentalPayments", JSONArray().apply {
            val tenantNameById = db.tenantDao().getAllOnce().associate { it.id to it.name }
            db.rentalPaymentDao().getAllOnce().forEach { p ->
                put(JSONObject().apply {
                    put("tenantName", tenantNameById[p.tenantId] ?: "")
                    put("ethiopianYear", p.ethiopianYear)
                    put("ethiopianMonth", p.ethiopianMonth)
                    put("expectedAmount", p.expectedAmount)
                    put("paidAmount", p.paidAmount)
                    if (p.paymentDateMillis != null) put("paymentDateMillis", p.paymentDateMillis)
                    put("paymentDateText", p.paymentDateText)
                    put("status", p.status)
                    put("source", p.source)
                    put("notes", p.notes)
                })
            }
        })

        root.put("additionalRecords", JSONArray().apply {
            db.additionalRecordDao().getAllOnce().forEach { r ->
                put(JSONObject().apply {
                    put("recordType", r.recordType)
                    put("reasonsEncoded", r.reasonsEncoded)
                    put("primaryCategory", r.primaryCategory)
                    put("counterpartyName", r.counterpartyName)
                    put("amount", r.amount)
                    put("currency", r.currency)
                    put("calendarSystem", r.calendarSystem)
                    put("periodYear", r.periodYear)
                    put("periodMonth", r.periodMonth)
                    put("transactionDateMillis", r.transactionDateMillis)
                    put("institutionId", r.institutionId)
                    put("institutionName", r.institutionName)
                    if (r.accountId != null) put("accountId", r.accountId)
                    if (r.linkedTransactionId != null) put("linkedTransactionId", r.linkedTransactionId)
                    put("notes", r.notes)
                    put("createdAt", r.createdAt)
                    put("updatedAt", r.updatedAt)
                })
            }
        })

        root.toString(2)
    }

    suspend fun restoreBackupJson(json: String, replaceExisting: Boolean = false): BackupRestoreSummary =
        withContext(Dispatchers.IO) {
            val root = JSONObject(json)
            if (replaceExisting) {
                db.additionalRecordDao().deleteAll()
                db.rentalPaymentDao().deleteAll()
                db.tenantDao().deleteAll()
                db.reasonHistoryDao().deleteAll()
                db.transactionDao().deleteAll()
                db.recipientDao().deleteAll()
                db.senderDao().deleteAll()
            }
            ensureDefaultsSeeded()

            var catCount = 0
            root.optJSONArray("incomeCategories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (addIncomeCategory(o.optString("name")) != null) catCount++
                }
            }
            root.optJSONArray("expenseCategories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (addExpenseCategory(o.optString("name")) != null) catCount++
                }
            }
            root.optJSONArray("expenseSubcategories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val catName = DefaultFinanceCatalog.normalizeExpenseCategoryName(o.optString("categoryName"))
                    val catId = db.expenseCategoryDao().findByName(catName)?.id ?: continue
                    addExpenseSubcategory(catId, o.optString("name"))
                }
            }

            root.optJSONObject("preferences")?.let { p ->
                updatePreferences { cur ->
                    cur.copy(
                        themeMode = p.optString("themeMode", cur.themeMode),
                        calendarSystem = p.optString("calendarSystem", cur.calendarSystem),
                        language = p.optString("language", cur.language),
                        currencyCode = p.optString("currencyCode", cur.currencyCode),
                        openingTrackedBalance = p.optDouble("openingTrackedBalance", cur.openingTrackedBalance),
                        smsAutoDetectEnabled = p.optBoolean("smsAutoDetectEnabled", cur.smsAutoDetectEnabled),
                        notificationsEnabled = p.optBoolean("notificationsEnabled", cur.notificationsEnabled),
                        latestCbeBalance = if (p.has("latestCbeBalance") && !p.isNull("latestCbeBalance")) {
                            p.optDouble("latestCbeBalance")
                        } else if (replaceExisting) {
                            null
                        } else {
                            cur.latestCbeBalance
                        },
                        latestCbeBalanceTimestamp = if (p.has("latestCbeBalanceTimestamp")) {
                            p.optLong("latestCbeBalanceTimestamp", cur.latestCbeBalanceTimestamp)
                        } else if (replaceExisting) {
                            0L
                        } else {
                            cur.latestCbeBalanceTimestamp
                        },
                        hasCompletedReasonOnboarding = p.optBoolean("hasCompletedReasonOnboarding", cur.hasCompletedReasonOnboarding),
                        askTransactionReasonEnabled = p.optBoolean("askTransactionReasonEnabled", cur.askTransactionReasonEnabled)
                    )
                }
            }

            if (replaceExisting) {
                db.accountDao().deleteAll()
            }
            val accountIdRemap = mutableMapOf<Long, Long>()
            root.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val oldId = o.optLong("id", 0L)
                    val newId = saveAccount(
                        AccountEntity(
                            institutionId = o.optString("institutionId", "cbe"),
                            institutionName = o.optString("institutionName", "Commercial Bank of Ethiopia"),
                            institutionKind = o.optString("institutionKind", InstitutionKind.BANK),
                            nickname = o.optString("nickname", o.optString("accountLabel", "Account")),
                            maskedAccountNumber = o.optString("maskedAccountNumber", ""),
                            accountType = o.optString("accountType", AccountType.SAVINGS),
                            currency = o.optString("currency", "ETB"),
                            currentBalance = if (o.has("currentBalance") && !o.isNull("currentBalance")) o.optDouble("currentBalance") else null,
                            balanceSource = o.optString("balanceSource", BalanceSource.UNKNOWN),
                            lastSyncedAt = o.optLong("lastSyncedAt", 0L),
                            includeInTotal = o.optBoolean("includeInTotal", true),
                            accountStatus = o.optString("accountStatus", o.optString("status", AccountStatus.ACTIVE)),
                            isPrimary = o.optBoolean("isPrimary", false)
                        )
                    )
                    if (oldId > 0L) accountIdRemap[oldId] = newId
                }
            }

            var txCount = 0
            root.optJSONArray("transactions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = o.optString("type", TransactionType.EXPENSE)
                    val catNameRaw = o.optString("categoryNameSnapshot")
                    val catId = if (catNameRaw.isNotBlank()) {
                        if (type == TransactionType.EXPENSE) {
                            addExpenseCategory(catNameRaw)
                        } else {
                            addIncomeCategory(catNameRaw)
                        }
                    } else null
                    val subName = o.optString("subcategoryNameSnapshot")
                    val subId = if (type == TransactionType.EXPENSE && catId != null && subName.isNotBlank()) {
                        addExpenseSubcategory(catId, subName)
                    } else null

                    val txAmount = o.optDouble("amount", 0.0)
                    val oldAccId = if (o.has("accountId") && !o.isNull("accountId")) o.optLong("accountId") else null
                    val mappedAccId = oldAccId?.let { accountIdRemap[it] }
                    val bankName = o.optString("bankName", "CBE")
                    val instId = o.optString("institutionId", "").ifBlank {
                        EthiopianInstitutionDirectory.inferInstitutionId(bankName)
                    }
                    val res = recordTransaction(
                        type = type,
                        amount = txAmount,
                        counterpartyName = o.optString("counterpartyName"),
                        timestampMillis = o.optLong("timestampEpochMillis", System.currentTimeMillis()),
                        referenceNumber = o.optString("referenceNumber"),
                        accountBalanceAfter = if (o.has("accountBalanceAfter") && !o.isNull("accountBalanceAfter")) o.optDouble("accountBalanceAfter") else null,
                        categoryId = catId,
                        subcategoryId = subId,
                        reasonText = o.optString("reasonText"),
                        notes = o.optString("notes"),
                        source = o.optString("source", TransactionSource.MANUAL),
                        smsSender = o.optString("smsSender"),
                        smsHash = o.optString("smsHash"),
                        status = o.optString("status", TransactionStatus.CONFIRMED),
                        explicitEthYear = o.optInt("ethiopianYear", 0).takeIf { it > 0 },
                        explicitEthMonth = o.optInt("ethiopianMonth", 0).takeIf { it in 1..13 },
                        explicitEthDay = o.optInt("ethiopianDay", 0).takeIf { it in 1..30 },
                        isRentalRelated = o.optBoolean("isRentalRelated", false),
                        updateReasonMemory = false,
                        baseAmount = o.optDouble("baseAmount", txAmount),
                        totalAmount = o.optDouble("totalAmount", txAmount),
                        serviceCharge = o.optDouble("serviceCharge", 0.0),
                        vatAmount = o.optDouble("vatAmount", 0.0),
                        disasterRecoveryCharge = o.optDouble("disasterRecoveryCharge", 0.0),
                        sourceAccount = o.optString("sourceAccount", ""),
                        destinationAccount = o.optString("destinationAccount", ""),
                        bankName = bankName,
                        transactionSubtype = o.optString("transactionSubtype", TransactionSubtype.TRANSFER),
                        accountId = mappedAccId,
                        institutionId = instId,
                        currency = o.optString("currency", "ETB"),
                        isInternalTransfer = o.optBoolean("isInternalTransfer", false)
                    )
                    if (res is SaveTransactionResult.Inserted) txCount++
                }
            }

            var rhCount = 0
            root.optJSONArray("reasonHistory")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val catName = DefaultFinanceCatalog.normalizeExpenseCategoryName(o.optString("categoryName"))
                    val catId = addExpenseCategory(catName) ?: continue
                    val subName = o.optString("subcategoryName")
                    val subId = if (subName.isNotBlank()) addExpenseSubcategory(catId, subName) else null
                    recordReasonMemory(
                        recipientDisplayName = o.optString("recipientDisplayName"),
                        categoryId = catId,
                        categoryName = catName,
                        subcategoryId = subId,
                        subcategoryName = subName,
                        reasonText = o.optString("reasonText")
                    )
                    rhCount++
                }
            }

            var tenantCount = 0
            val tenantIdByName = mutableMapOf<String, Long>()
            root.optJSONArray("tenants")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.optString("name").trim()
                    if (name.isEmpty()) continue
                    val id = upsertTenant(
                        TenantEntity(
                            name = name,
                            phoneNumber = o.optString("phoneNumber"),
                            unitLabel = o.optString("unitLabel"),
                            expectedMonthlyRent = o.optDouble("expectedMonthlyRent", 0.0),
                            startEthYear = o.optInt("startEthYear", 2019),
                            startEthMonth = o.optInt("startEthMonth", 1),
                            isActive = o.optBoolean("isActive", true),
                            notes = o.optString("notes")
                        )
                    )
                    tenantIdByName[name.lowercase(Locale.US)] = id
                    tenantCount++
                }
            }

            var rpCount = 0
            root.optJSONArray("rentalPayments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val tName = o.optString("tenantName").trim()
                    val tId = tenantIdByName[tName.lowercase(Locale.US)]
                        ?: db.tenantDao().findByName(tName)?.id
                        ?: continue
                    val existing = db.rentalPaymentDao().findForTenantMonth(
                        tId, o.optInt("ethiopianYear"), o.optInt("ethiopianMonth")
                    )
                    db.rentalPaymentDao().upsert(
                        RentalPaymentEntity(
                            id = existing?.id ?: 0L,
                            tenantId = tId,
                            ethiopianYear = o.optInt("ethiopianYear"),
                            ethiopianMonth = o.optInt("ethiopianMonth"),
                            expectedAmount = o.optDouble("expectedAmount", 0.0),
                            paidAmount = o.optDouble("paidAmount", 0.0),
                            paymentDateMillis = if (o.has("paymentDateMillis") && !o.isNull("paymentDateMillis")) o.optLong("paymentDateMillis") else null,
                            paymentDateText = o.optString("paymentDateText"),
                            status = o.optString("status", RentalStatus.UNPAID),
                            source = o.optString("source", TransactionSource.MANUAL),
                            notes = o.optString("notes")
                        )
                    )
                    rpCount++
                }
            }

            var addRecCount = 0
            root.optJSONArray("additionalRecords")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val amt = o.optDouble("amount", 0.0)
                    if (amt <= 0.0 || amt.isNaN() || amt.isInfinite()) continue
                    val oldAccId = if (o.has("accountId") && !o.isNull("accountId")) o.optLong("accountId") else null
                    val mappedAccId = oldAccId?.let { accountIdRemap[it] }
                    val rawLinkedTxId = if (o.has("linkedTransactionId") && !o.isNull("linkedTransactionId")) o.optLong("linkedTransactionId") else null
                    val validLinkedTxId = rawLinkedTxId?.takeIf { db.transactionDao().getById(it) != null }
                    saveAdditionalRecord(
                        AdditionalRecordEntity(
                            recordType = o.optString("recordType", TransactionType.INCOME),
                            reasonsEncoded = o.optString("reasonsEncoded", ""),
                            primaryCategory = o.optString("primaryCategory", ""),
                            counterpartyName = o.optString("counterpartyName", ""),
                            amount = amt,
                            currency = o.optString("currency", "ETB"),
                            calendarSystem = o.optString("calendarSystem", CalendarSystem.ETHIOPIAN),
                            periodYear = o.optInt("periodYear", 2019),
                            periodMonth = o.optInt("periodMonth", 1),
                            transactionDateMillis = o.optLong("transactionDateMillis", System.currentTimeMillis()),
                            institutionId = o.optString("institutionId", ""),
                            institutionName = o.optString("institutionName", ""),
                            accountId = mappedAccId,
                            linkedTransactionId = validLinkedTxId,
                            notes = o.optString("notes", ""),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                    addRecCount++
                }
            }

            syncAuthoritativeCbeBalanceFromDatabase(clearIfNone = replaceExisting)

            BackupRestoreSummary(
                transactionsRestored = txCount,
                tenantsRestored = tenantCount,
                rentalPaymentsRestored = rpCount,
                reasonHistoriesRestored = rhCount,
                categoriesRestored = catCount,
                additionalRecordsRestored = addRecCount
            )
        }

    companion object {
        fun normalizeKey(raw: String): String =
            raw.trim().lowercase(Locale.US).replace("\\s+".toRegex(), " ")

        fun extractLastFourDigits(accountMask: String): String? {
            val digits = accountMask.filter { it.isDigit() }
            return if (digits.length >= 4) digits.takeLast(4) else null
        }

        /**
         * Single authoritative source of truth for the current CBE account balance across all
         * screens (Dashboard, Transaction History, Analytics, and Excel Reports).
         * Never calculates account balance by summing historical income minus expenses.
         */
        fun resolveAuthoritativeCbeBalance(
            preferences: UserPreferenceEntity,
            transactions: List<TransactionEntity>
        ): Double? {
            val newestCbeTx = transactions
                .asSequence()
                .filter {
                    it.status != TransactionStatus.FAILED &&
                        (it.source == TransactionSource.CBE_SMS ||
                            (it.source == TransactionSource.BANK_SMS && it.institutionId == "cbe")) &&
                        it.accountBalanceAfter != null
                }
                .maxWithOrNull(compareBy<TransactionEntity> { it.timestampEpochMillis }.thenBy { it.id })

            return when {
                newestCbeTx != null && preferences.latestCbeBalance != null -> {
                    if (newestCbeTx.timestampEpochMillis >= preferences.latestCbeBalanceTimestamp) {
                        newestCbeTx.accountBalanceAfter
                    } else {
                        preferences.latestCbeBalance
                    }
                }
                newestCbeTx != null -> newestCbeTx.accountBalanceAfter
                else -> preferences.latestCbeBalance
            }
        }
    }
}
