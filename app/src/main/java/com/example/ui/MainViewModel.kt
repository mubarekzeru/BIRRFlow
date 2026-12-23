package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CbeMoneyTrackerApp
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.db.AccountEntity
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.ExpenseSubcategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.ReasonHistoryEntity
import com.example.data.db.RecipientEntity
import com.example.data.db.RentalPaymentEntity
import com.example.data.db.ReportRecordEntity
import com.example.data.db.SenderEntity
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.data.repository.FinanceRepository
import com.example.data.repository.SaveTransactionResult
import com.example.data.repository.SuggestedReason
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.domain.PortfolioCalculator
import com.example.domain.PortfolioSummary
import com.example.domain.ReasonQueueStats
import com.example.domain.TransactionReasonSuggestion
import com.example.excel.ExcelReportBuilder
import com.example.excel.ExcelReportSnapshot
import com.example.excel.ExportTypeFilter
import com.example.excel.WorkbookImportPreview
import com.example.excel.XlsxWorkbookImporter
import com.example.excel.XlsxWorkbookWriter
import com.example.sms.SmsInboxScanSummary
import com.example.sms.SmsProcessingOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CbeMoneyTrackerApp
    val repository = app.repository
    private val smsProcessor = app.smsProcessor
    private val notificationManager = app.notificationManager

    val accounts: StateFlow<List<AccountEntity>> = repository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = repository.transactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingExpenses: StateFlow<List<TransactionEntity>> = repository.pendingExpenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingReasons: StateFlow<List<TransactionEntity>> = repository.pendingReasons
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val skippedReasons: StateFlow<List<TransactionEntity>> = repository.skippedReasons
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reasonQueueStats: StateFlow<ReasonQueueStats> = repository.transactions
        .map { InternalTransferEngine.computeReasonStats(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReasonQueueStats())

    val incomeCategories: StateFlow<List<IncomeCategoryEntity>> = repository.incomeCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseCategories: StateFlow<List<ExpenseCategoryEntity>> = repository.expenseCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseSubcategories: StateFlow<List<ExpenseSubcategoryEntity>> = repository.expenseSubcategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recipients: StateFlow<List<RecipientEntity>> = repository.recipients
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val senders: StateFlow<List<SenderEntity>> = repository.senders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reasonHistory: StateFlow<List<ReasonHistoryEntity>> = repository.reasonHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tenants: StateFlow<List<TenantEntity>> = repository.tenants
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rentalPayments: StateFlow<List<RentalPaymentEntity>> = repository.rentalPayments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val additionalRecords: StateFlow<List<AdditionalRecordEntity>> = repository.additionalRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reports: StateFlow<List<ReportRecordEntity>> = repository.reports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<UserPreferenceEntity> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferenceEntity())

    val portfolioSummary: StateFlow<PortfolioSummary> = combine(
        repository.accounts,
        repository.transactions,
        repository.preferences
    ) { accts, txs, prefs ->
        PortfolioCalculator.calculate(accts, txs, prefs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PortfolioSummary())

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _activeReasonTx = MutableStateFlow<TransactionEntity?>(null)
    val activeReasonTx: StateFlow<TransactionEntity?> = _activeReasonTx.asStateFlow()

    private val _activeReasonSuggestions = MutableStateFlow<List<SuggestedReason>>(emptyList())
    val activeReasonSuggestions: StateFlow<List<SuggestedReason>> = _activeReasonSuggestions.asStateFlow()

    private val _activeSmartSuggestions = MutableStateFlow<List<TransactionReasonSuggestion>>(emptyList())
    val activeSmartSuggestions: StateFlow<List<TransactionReasonSuggestion>> = _activeSmartSuggestions.asStateFlow()

    private val _importPreview = MutableStateFlow<WorkbookImportPreview?>(null)
    val importPreview: StateFlow<WorkbookImportPreview?> = _importPreview.asStateFlow()

    private val _excelPreviewSnapshot = MutableStateFlow<ExcelReportSnapshot?>(null)
    val excelPreviewSnapshot: StateFlow<ExcelReportSnapshot?> = _excelPreviewSnapshot.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showMessage(msg: String) {
        _statusBanner.value = msg
    }

    // ---- Interactive Transaction Reason Selection (Incoming & Outgoing) ----

    fun openReasonSelectionForTransactionId(txId: Long) {
        viewModelScope.launch {
            val tx = repository.getTransactionById(txId) ?: return@launch
            openReasonSelection(tx)
        }
    }

    fun openReasonSelection(tx: TransactionEntity) {
        viewModelScope.launch {
            val lookupKey = tx.counterpartyName.ifBlank { tx.displayCounterpartyName }
            val suggestions = if (tx.type == TransactionType.EXPENSE) {
                repository.getSuggestedReasonsForRecipient(lookupKey)
            } else {
                emptyList()
            }
            val smart = repository.getReasonSuggestionsForTransaction(tx)
            _activeReasonSuggestions.value = suggestions
            _activeSmartSuggestions.value = smart
            _activeReasonTx.value = tx
        }
    }

    suspend fun loadSmartSuggestionsFor(tx: TransactionEntity): List<TransactionReasonSuggestion> {
        return repository.getReasonSuggestionsForTransaction(tx)
    }

    fun dismissReasonSelection() {
        _activeReasonTx.value = null
        _activeReasonSuggestions.value = emptyList()
        _activeSmartSuggestions.value = emptyList()
    }

    fun confirmTransactionReason(
        txId: Long,
        categoryId: Long?,
        subcategoryId: Long?,
        reasonText: String,
        notes: String,
        manualCounterparty: String? = null
    ) {
        viewModelScope.launch {
            val updated = repository.confirmTransactionReason(
                transactionId = txId,
                categoryId = categoryId,
                subcategoryId = subcategoryId,
                reasonText = reasonText,
                notes = notes,
                manualCounterparty = manualCounterparty
            )
            if (updated != null) {
                notificationManager.cancelTransactionNotification(txId)
                val label = updated.categoryNameSnapshot.ifBlank { updated.reasonText }
                _statusBanner.value = "Saved reason for ${updated.displayCounterpartyName} ($label)"
            }
            dismissReasonSelection()
        }
    }

    fun batchConfirmTransactionReasons(
        txIds: List<Long>,
        expectedType: String,
        categoryId: Long?,
        subcategoryId: Long?,
        reasonText: String,
        notes: String = ""
    ) {
        viewModelScope.launch {
            val count = repository.batchConfirmTransactionReasons(
                transactionIds = txIds,
                expectedType = expectedType,
                categoryId = categoryId,
                subcategoryId = subcategoryId,
                reasonText = reasonText,
                notes = notes.ifBlank { null }
            )
            txIds.forEach { notificationManager.cancelTransactionNotification(it) }
            if (count > 0) {
                _statusBanner.value = "Categorized $count transaction(s) together"
            }
        }
    }

    fun skipTransactionReason(txId: Long) {
        viewModelScope.launch {
            repository.skipTransactionReason(txId)
            notificationManager.cancelTransactionNotification(txId)
            if (_activeReasonTx.value?.id == txId) {
                dismissReasonSelection()
            }
            _statusBanner.value = "Skipped — transaction kept in ledger (answer anytime)"
        }
    }

    fun passAllPendingReasons() {
        viewModelScope.launch {
            val count = repository.passAllPendingReasons()
            dismissReasonSelection()
            if (count > 0) {
                notificationManager.cancelAllTransactionNotifications()
                _statusBanner.value = "Cleared $count pending reason request(s). All transactions & balances preserved."
            } else {
                _statusBanner.value = "No pending reason requests to clear."
            }
        }
    }

    fun unskipTransactionReason(txId: Long) {
        viewModelScope.launch {
            repository.unskipTransactionReason(txId)
            _statusBanner.value = "Returned transaction to pending reasons queue"
        }
    }

    fun linkTransactionsAsTransfer(txIdA: Long, txIdB: Long) {
        viewModelScope.launch {
            val ok = repository.linkTransactionsAsTransfer(txIdA, txIdB)
            _statusBanner.value = if (ok) {
                "Linked as confirmed internal transfer (excluded from income/expenses)"
            } else {
                "Could not link — choose opposite-direction transactions in the same currency."
            }
        }
    }

    fun unlinkInternalTransfer(txId: Long) {
        viewModelScope.launch {
            repository.unlinkInternalTransfer(txId)
            _statusBanner.value = "Unlinked internal transfer"
        }
    }

    suspend fun loadManualTransferLinkCandidates(txId: Long): List<TransactionEntity> {
        return repository.findManualTransferLinkCandidates(txId)
    }

    fun confirmExpenseReason(
        txId: Long,
        categoryId: Long,
        subcategoryId: Long?,
        reasonText: String,
        notes: String,
        manualRecipient: String? = null
    ) = confirmTransactionReason(
        txId = txId,
        categoryId = categoryId,
        subcategoryId = subcategoryId,
        reasonText = reasonText,
        notes = notes,
        manualCounterparty = manualRecipient
    )

    // ---- Multi-Bank & Wallet Account Management ----

    fun saveAccount(account: AccountEntity) = viewModelScope.launch {
        repository.saveAccount(account)
        _statusBanner.value = "Saved ${account.institutionName} (${account.displayName})"
    }

    fun updateManualAccountBalance(accountId: Long, newBalance: Double, currency: String) = viewModelScope.launch {
        if (repository.updateManualAccountBalance(accountId, newBalance, currency)) {
            _statusBanner.value = "Account balance updated manually"
        }
    }

    fun setAccountIncludedInTotal(accountId: Long, include: Boolean) = viewModelScope.launch {
        repository.setAccountIncludedInTotal(accountId, include)
    }

    fun setAccountStatus(accountId: Long, status: String) = viewModelScope.launch {
        repository.setAccountStatus(accountId, status)
    }

    fun setPrimaryAccount(accountId: Long) = viewModelScope.launch {
        repository.setPrimaryAccount(accountId)
        _statusBanner.value = "Primary account updated"
    }

    fun deleteAccountKeepingTransactions(accountId: Long) = viewModelScope.launch {
        repository.deleteAccountKeepingTransactions(accountId)
        _statusBanner.value = "Account removed (transaction history preserved)"
    }

    // ---- Transactions CRUD ----

    fun addManualTransaction(
        type: String,
        amount: Double,
        counterparty: String,
        categoryId: Long?,
        subcategoryId: Long?,
        reason: String,
        notes: String,
        reference: String,
        accountId: Long? = null,
        isInternalTransfer: Boolean = false
    ) {
        viewModelScope.launch {
            val hasReason = categoryId != null || reason.isNotBlank()
            val status = if (!hasReason && !isInternalTransfer) {
                TransactionStatus.PENDING_REASON
            } else {
                TransactionStatus.CONFIRMED
            }
            val acct = accountId?.let { id -> accounts.value.firstOrNull { it.id == id } }
            val instId = acct?.institutionId ?: "cbe"
            val bankName = acct?.let {
                EthiopianInstitutionDirectory.findById(it.institutionId)?.shortName ?: it.institutionName
            } ?: "Manual"
            val currency = acct?.currency ?: preferences.value.currencyCode

            when (
                val res = repository.recordTransaction(
                    type = type,
                    amount = amount,
                    counterpartyName = counterparty,
                    timestampMillis = System.currentTimeMillis(),
                    referenceNumber = reference,
                    categoryId = categoryId,
                    subcategoryId = subcategoryId,
                    reasonText = reason,
                    notes = notes,
                    source = TransactionSource.MANUAL,
                    status = status,
                    bankName = bankName,
                    accountId = accountId,
                    institutionId = instId,
                    currency = currency,
                    isInternalTransfer = isInternalTransfer
                )
            ) {
                is SaveTransactionResult.Inserted -> _statusBanner.value = "Recorded ${res.transaction.displayCounterpartyName}"
                is SaveTransactionResult.Duplicate -> _statusBanner.value = res.reason
                is SaveTransactionResult.IgnoredFailed -> _statusBanner.value = res.message
            }
        }
    }

    fun updateExistingTransaction(
        existing: TransactionEntity,
        type: String,
        amount: Double,
        counterparty: String,
        categoryId: Long?,
        subcategoryId: Long?,
        reason: String,
        notes: String,
        reference: String,
        accountId: Long? = existing.accountId,
        isInternalTransfer: Boolean = existing.isInternalTransfer
    ) {
        viewModelScope.launch {
            val catName = if (type == TransactionType.EXPENSE) {
                expenseCategories.value.firstOrNull { it.id == categoryId }?.name ?: ""
            } else {
                incomeCategories.value.firstOrNull { it.id == categoryId }?.name ?: ""
            }
            val subName = if (type == TransactionType.EXPENSE) {
                expenseSubcategories.value.firstOrNull { it.id == subcategoryId }?.name ?: ""
            } else ""
            val acct = accountId?.let { id -> accounts.value.firstOrNull { it.id == id } }

            repository.updateTransaction(
                existing.copy(
                    type = type,
                    amount = amount,
                    counterpartyName = counterparty,
                    categoryId = categoryId,
                    categoryNameSnapshot = catName,
                    subcategoryId = subcategoryId,
                    subcategoryNameSnapshot = subName,
                    reasonText = reason,
                    notes = notes,
                    referenceNumber = reference,
                    accountId = accountId,
                    institutionId = acct?.institutionId ?: existing.institutionId,
                    bankName = acct?.let {
                        EthiopianInstitutionDirectory.findById(it.institutionId)?.shortName ?: it.institutionName
                    } ?: existing.bankName,
                    currency = acct?.currency ?: existing.currency,
                    isInternalTransfer = isInternalTransfer,
                    status = if (categoryId == null && reason.isBlank() && !isInternalTransfer) {
                        TransactionStatus.PENDING_REASON
                    } else {
                        TransactionStatus.CONFIRMED
                    },
                    reasonSkippedAt = if (categoryId != null || reason.isNotBlank()) 0L else existing.reasonSkippedAt
                )
            )
            _statusBanner.value = "Updated transaction"
        }
    }

    fun deleteTransaction(id: Long) {
        viewModelScope.launch {
            repository.deleteTransaction(id)
            _statusBanner.value = "Transaction removed"
        }
    }

    // ---- SMS Manual Import & Multi-Bank Inbox Scan ----

    fun processManualSms(sender: String, body: String, triggerNotification: Boolean = true) {
        viewModelScope.launch {
            when (
                val outcome = smsProcessor.processIncomingSms(
                    sender = sender.trim(),
                    body = body,
                    receivedTimestampMillis = System.currentTimeMillis(),
                    requireCbeSender = false,
                    showNotificationForOutgoing = triggerNotification
                )
            ) {
                is SmsProcessingOutcome.Recorded -> {
                    val tx = outcome.transaction
                    _statusBanner.value = when {
                        tx.isInternalTransfer ->
                            "Detected internal transfer (${tx.amount} ${tx.currency}) across your accounts."
                        tx.type == TransactionType.EXPENSE && tx.counterpartyName.isBlank() ->
                            "Detected ${tx.displayCounterpartyName} (${tx.amount} ${tx.currency}). Select reason!"
                        tx.type == TransactionType.EXPENSE ->
                            "Detected ${tx.bankName} outgoing ${tx.amount} ${tx.currency} to ${tx.counterpartyName}."
                        else ->
                            "Detected ${tx.bankName} incoming ${tx.amount} ${tx.currency} from ${tx.displayCounterpartyName}."
                    }
                    if (tx.needsReason && preferences.value.askTransactionReasonEnabled) {
                        openReasonSelection(tx)
                    }
                }
                is SmsProcessingOutcome.DuplicateSkipped -> _statusBanner.value = "Skipped duplicate: ${outcome.reason}"
                is SmsProcessingOutcome.FailedIgnored -> _statusBanner.value = "Ignored failed transfer: ${outcome.reason}"
                is SmsProcessingOutcome.Unrecognized -> _statusBanner.value = "Unrecognized SMS: ${outcome.reason}"
            }
        }
    }

    private var hasRunStartupDiscovery = false

    fun runIncrementalAutoDiscoveryIfNeeded() {
        if (hasRunStartupDiscovery) return
        hasRunStartupDiscovery = true
        viewModelScope.launch {
            val prefs = repository.getPreferencesOnce()
            if (!prefs.smsAutoDetectEnabled) return@launch
            val summary = smsProcessor.scanSmsInbox(forceFullScan = false)
            if (summary.permissionGranted && (summary.discoveredInstitutions.isNotEmpty() || summary.importedCount > 0)) {
                _statusBanner.value = buildDiscoveryBanner(summary)
            }
        }
    }

    fun scanDeviceSmsInbox(forceFullScan: Boolean = true) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val summary = smsProcessor.scanSmsInbox(forceFullScan = forceFullScan)
                _statusBanner.value = if (!summary.permissionGranted) {
                    "SMS permission not granted. Grant READ_SMS to automatically discover your banks & wallets, or paste an SMS manually."
                } else {
                    buildDiscoveryBanner(summary)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun completeReasonOnboarding(importSmsNow: Boolean, enableAsking: Boolean = true) {
        viewModelScope.launch {
            repository.updatePreferences {
                it.copy(
                    hasCompletedReasonOnboarding = true,
                    askTransactionReasonEnabled = enableAsking
                )
            }
            if (importSmsNow) {
                _isBusy.value = true
                try {
                    val summary = smsProcessor.scanSmsInbox(forceFullScan = true)
                    _statusBanner.value = if (!summary.permissionGranted) {
                        "Setup saved. Grant SMS permission anytime to import existing transactions."
                    } else if (summary.pendingReasonCount > 0) {
                        "Imported ${summary.importedCount} transaction(s) — ${summary.pendingReasonCount} ready in your Pending Reasons queue."
                    } else {
                        buildDiscoveryBanner(summary)
                    }
                } finally {
                    _isBusy.value = false
                }
            } else {
                _statusBanner.value = "Setup complete. You can categorize transactions anytime."
            }
        }
    }

    private fun buildDiscoveryBanner(summary: SmsInboxScanSummary): String {
        val discoveredPart = if (summary.discoveredInstitutions.isNotEmpty()) {
            "Discovered ${summary.discoveredInstitutions.joinToString(", ")} • "
        } else ""
        val pendingPart = if (summary.pendingReasonCount > 0) {
            " (${summary.pendingReasonCount} queued for reason)"
        } else ""
        return when {
            summary.scannedCount == 0 && summary.discoveredInstitutions.isEmpty() ->
                if (summary.incremental) "Accounts up to date — no new bank/wallet SMS found."
                else "No Ethiopian bank or wallet transaction SMS found in your inbox."
            else ->
                "${discoveredPart}${summary.importedCount} new transaction(s)$pendingPart, ${summary.duplicateCount} already synced."
        }
    }

    // ---- Categories, Subcategories & Smart Reason Memory ----

    fun addExpenseCategory(name: String) = viewModelScope.launch {
        val id = repository.addExpenseCategory(name)
        _statusBanner.value = if (id != null) "Expense category saved" else "Enter a valid category name"
    }

    fun renameExpenseCategory(entity: ExpenseCategoryEntity, newName: String) = viewModelScope.launch {
        val ok = repository.updateExpenseCategory(entity, newName)
        _statusBanner.value = if (ok) "Category updated" else "Old food categories remain merged into የምግብ"
    }

    fun deleteExpenseCategory(entity: ExpenseCategoryEntity) = viewModelScope.launch {
        repository.deleteExpenseCategory(entity)
        _statusBanner.value = "Category removed"
    }

    fun addExpenseSubcategory(categoryId: Long, name: String) = viewModelScope.launch {
        if (repository.addExpenseSubcategory(categoryId, name) != null) {
            _statusBanner.value = "Subcategory added"
        }
    }

    fun renameExpenseSubcategory(entity: ExpenseSubcategoryEntity, newName: String) = viewModelScope.launch {
        repository.updateExpenseSubcategory(entity, newName)
        _statusBanner.value = "Subcategory renamed"
    }

    fun deleteExpenseSubcategory(entity: ExpenseSubcategoryEntity) = viewModelScope.launch {
        repository.deleteExpenseSubcategory(entity)
        _statusBanner.value = "Subcategory deleted"
    }

    fun addIncomeCategory(name: String) = viewModelScope.launch {
        if (repository.addIncomeCategory(name) != null) {
            _statusBanner.value = "Income category added"
        }
    }

    fun renameIncomeCategory(entity: IncomeCategoryEntity, newName: String) = viewModelScope.launch {
        repository.updateIncomeCategory(entity, newName)
        _statusBanner.value = "Income category updated"
    }

    fun deleteIncomeCategory(entity: IncomeCategoryEntity) = viewModelScope.launch {
        repository.deleteIncomeCategory(entity)
        _statusBanner.value = "Income category deleted"
    }

    fun updateReasonHistory(entity: ReasonHistoryEntity) = viewModelScope.launch {
        repository.updateReasonHistory(entity)
        _statusBanner.value = "Smart Reason Memory updated"
    }

    fun deleteReasonHistory(id: Long) = viewModelScope.launch {
        repository.deleteReasonHistory(id)
        _statusBanner.value = "Removed from Smart Reason Memory"
    }

    fun updateRecipientNotes(entity: RecipientEntity, phone: String, notes: String) = viewModelScope.launch {
        repository.updateRecipient(entity.copy(phoneNumber = phone.trim(), notes = notes.trim()))
        _statusBanner.value = "Updated ${entity.displayName}"
    }

    fun updateSenderNotes(entity: SenderEntity, phone: String, notes: String) = viewModelScope.launch {
        repository.updateSender(entity.copy(phoneNumber = phone.trim(), notes = notes.trim()))
        _statusBanner.value = "Updated ${entity.displayName}"
    }

    // ---- Rental Management ----

    fun saveTenant(tenant: TenantEntity) = viewModelScope.launch {
        repository.upsertTenant(tenant)
        _statusBanner.value = "Tenant ${tenant.name} saved"
    }

    fun deleteTenant(tenant: TenantEntity) = viewModelScope.launch {
        repository.deleteTenant(tenant)
        _statusBanner.value = "Tenant removed"
    }

    fun recordRentPayment(
        tenantId: Long,
        ethYear: Int,
        ethMonth: Int,
        expectedAmount: Double,
        paidAmount: Double,
        notes: String,
        alsoRecordIncome: Boolean
    ) = viewModelScope.launch {
        repository.recordRentalPayment(
            tenantId = tenantId,
            ethiopianYear = ethYear,
            ethiopianMonth = ethMonth,
            expectedAmount = expectedAmount,
            paidAmount = paidAmount,
            paymentDateMillis = System.currentTimeMillis(),
            notes = notes,
            alsoRecordIncomeTransaction = alsoRecordIncome
        )
        _statusBanner.value = "Rent payment recorded"
    }

    fun deleteRentPayment(id: Long) = viewModelScope.launch {
        repository.deleteRentalPayment(id)
        _statusBanner.value = "Rent payment deleted"
    }

    // ---- Additional Structured Records (Reports & Excel Export) ----

    fun saveAdditionalRecord(record: AdditionalRecordEntity) = viewModelScope.launch {
        if (record.amount <= 0.0 || record.amount.isNaN() || record.amount.isInfinite()) {
            _statusBanner.value = "Enter a valid positive amount"
            return@launch
        }
        val id = repository.saveAdditionalRecord(record)
        val verb = if (record.id == 0L) "Added" else "Updated"
        val linkNote = if (record.isLinkedToTransaction) " (linked — no double-count)" else ""
        _statusBanner.value = "$verb record #AR-$id$linkNote"
    }

    fun deleteAdditionalRecord(id: Long) = viewModelScope.launch {
        repository.deleteAdditionalRecord(id)
        _statusBanner.value = "Additional record deleted"
    }

    // ---- Excel Preview & Confirmed Export ----

    fun buildExcelPreview(
        reportType: String,
        period: AnalyticsPeriod,
        calendarSystem: String,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        bankFilterAccountId: Long? = null,
        typeFilter: ExportTypeFilter = ExportTypeFilter.ALL
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val allTx = repository.getAllTransactionsOnce()
                val allAccounts = repository.getAllAccountsOnce()
                val allAdditional = repository.getAllAdditionalRecordsOnce()
                val allTenants = repository.getAllTenantsOnce()
                val allRentals = repository.getAllRentalPaymentsOnce()
                val prefs = repository.getPreferencesOnce()
                val authoritativeCbeBalance = FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx)
                val snapshot = withContext(Dispatchers.Default) {
                    ExcelReportBuilder.buildSnapshot(
                        allTransactions = allTx,
                        accounts = allAccounts,
                        reportType = reportType,
                        period = period,
                        customStartMillis = customStartMillis,
                        customEndMillis = customEndMillis,
                        calendarSystem = calendarSystem,
                        currencyCode = prefs.currencyCode,
                        bankFilterAccountId = bankFilterAccountId,
                        typeFilter = typeFilter,
                        latestCbeBalance = authoritativeCbeBalance,
                        additionalRecords = allAdditional,
                        tenants = allTenants,
                        rentalPayments = allRentals
                    )
                }
                _excelPreviewSnapshot.value = snapshot
            } catch (e: Exception) {
                _statusBanner.value = "Could not prepare preview: ${e.message ?: "unknown error"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun dismissExcelPreview() {
        _excelPreviewSnapshot.value = null
    }

    fun exportConfirmedPreview(
        snapshot: ExcelReportSnapshot,
        onGenerated: (File) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val allTenants = repository.getAllTenantsOnce()
                val allRentals = repository.getAllRentalPaymentsOnce()

                val reportsDir = File(app.filesDir, "reports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "BirrFlow_Statement_${snapshot.reportType}_${stamp}.xlsx"
                val outFile = File(reportsDir, fileName)

                val exportRes = withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { fos ->
                        XlsxWorkbookWriter.writeSnapshot(
                            outputStream = fos,
                            snapshot = snapshot,
                            tenants = allTenants,
                            rentalPayments = allRentals
                        )
                    }
                }

                repository.saveReportRecord(
                    ReportRecordEntity(
                        title = "${snapshot.title} (${snapshot.periodLabel})",
                        reportType = snapshot.reportType,
                        calendarSystem = snapshot.calendarSystem,
                        periodLabel = snapshot.periodLabel,
                        startMillis = snapshot.startMillis,
                        endMillis = snapshot.endMillis,
                        filePath = outFile.absolutePath,
                        rowCount = exportRes.totalRowsWritten
                    )
                )
                _excelPreviewSnapshot.value = null
                _statusBanner.value = "Excel exported: ${exportRes.sheetCount} sheets (${exportRes.totalRowsWritten} rows)"
                onGenerated(outFile)
            } catch (e: Exception) {
                _statusBanner.value = "Excel export failed: ${e.message ?: "unknown error"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun generateExcelReport(
        reportType: String,
        period: AnalyticsPeriod,
        calendarSystem: String,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        bankFilterAccountId: Long? = null,
        typeFilter: ExportTypeFilter = ExportTypeFilter.ALL,
        onGenerated: (File) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val allTx = repository.getAllTransactionsOnce()
                val allAccounts = repository.getAllAccountsOnce()
                val allAdditional = repository.getAllAdditionalRecordsOnce()
                val allTenants = repository.getAllTenantsOnce()
                val allRentals = repository.getAllRentalPaymentsOnce()
                val prefs = repository.getPreferencesOnce()
                val authoritativeCbeBalance = FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx)
                val snapshot = ExcelReportBuilder.buildSnapshot(
                    allTransactions = allTx,
                    accounts = allAccounts,
                    reportType = reportType,
                    period = period,
                    customStartMillis = customStartMillis,
                    customEndMillis = customEndMillis,
                    calendarSystem = calendarSystem,
                    currencyCode = prefs.currencyCode,
                    bankFilterAccountId = bankFilterAccountId,
                    typeFilter = typeFilter,
                    latestCbeBalance = authoritativeCbeBalance,
                    additionalRecords = allAdditional,
                    tenants = allTenants,
                    rentalPayments = allRentals
                )
                exportConfirmedPreview(snapshot, onGenerated)
            } catch (e: Exception) {
                _statusBanner.value = "Excel export failed: ${e.message ?: "unknown error"}"
                _isBusy.value = false
            }
        }
    }

    fun copyFileToUri(sourceFile: File, targetUri: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(targetUri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                }
                _statusBanner.value = "Saved ${sourceFile.name} to selected location"
            } catch (e: Exception) {
                _statusBanner.value = "Could not save file: ${e.message}"
            }
        }
    }

    fun deleteReport(report: ReportRecordEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            runCatching { File(report.filePath).delete() }
        }
        repository.deleteReportRecord(report.id)
        _statusBanner.value = "Report removed"
    }

    // ---- Excel Workbook Import ----

    fun analyzeExcelWorkbookUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val preview = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        XlsxWorkbookImporter.analyzeWorkbook(stream)
                    }
                }
                if (preview != null) {
                    _importPreview.value = preview
                } else {
                    _statusBanner.value = "Could not read selected Excel workbook"
                }
            } catch (e: Exception) {
                _statusBanner.value = "Failed to inspect Excel workbook: ${e.message}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun dismissImportPreview() {
        _importPreview.value = null
    }

    fun confirmWorkbookImport() {
        val preview = _importPreview.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = XlsxWorkbookImporter.commitImport(preview, repository)
                _importPreview.value = null
                _statusBanner.value =
                    "Imported ${res.transactionsImported} records, ${res.tenantsImported} tenants, ${res.rentalPaymentsImported} rent entries (${res.duplicatesSkipped} duplicates skipped)."
            } catch (e: Exception) {
                _statusBanner.value = "Import error: ${e.message}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    // ---- Local JSON Backup & Restore ----

    fun exportJsonBackupToUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val json = repository.exportBackupJson()
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
                _statusBanner.value = "Encrypted-ready local JSON backup saved"
            } catch (e: Exception) {
                _statusBanner.value = "Backup failed: ${e.message}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun restoreJsonBackupFromUri(uri: Uri, replaceExisting: Boolean = false) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val json = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                }
                if (!json.isNullOrBlank()) {
                    val res = repository.restoreBackupJson(json, replaceExisting)
                    _statusBanner.value =
                        "Restored ${res.transactionsRestored} transactions, ${res.tenantsRestored} tenants, ${res.rentalPaymentsRestored} rent payments"
                }
            } catch (e: Exception) {
                _statusBanner.value = "Restore failed: ${e.message}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    // ---- Preferences ----

    fun setThemeMode(mode: String) = viewModelScope.launch {
        repository.updatePreferences { it.copy(themeMode = mode) }
    }

    fun setCalendarSystem(system: String) = viewModelScope.launch {
        repository.updatePreferences { it.copy(calendarSystem = system) }
    }

    fun setLanguage(lang: String) = viewModelScope.launch {
        repository.updatePreferences { it.copy(language = lang) }
    }

    fun setCurrencyCode(code: String) = viewModelScope.launch {
        repository.updatePreferences { it.copy(currencyCode = code.uppercase(Locale.US).take(5).ifBlank { "ETB" }) }
    }

    fun setOpeningBalance(amount: Double) = viewModelScope.launch {
        repository.updatePreferences { it.copy(openingTrackedBalance = amount) }
        _statusBanner.value = "Opening tracked balance updated"
    }

    fun setSmsAutoDetect(enabled: Boolean) = viewModelScope.launch {
        repository.updatePreferences { it.copy(smsAutoDetectEnabled = enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.updatePreferences { it.copy(notificationsEnabled = enabled) }
    }

    fun setAskTransactionReasonEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.updatePreferences { it.copy(askTransactionReasonEnabled = enabled) }
    }
}
