package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CbeMoneyTrackerApp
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
import com.example.excel.WorkbookImportPreview
import com.example.excel.XlsxWorkbookImporter
import com.example.excel.XlsxWorkbookWriter
import com.example.sms.SmsProcessingOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    val transactions: StateFlow<List<TransactionEntity>> = repository.transactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingExpenses: StateFlow<List<TransactionEntity>> = repository.pendingExpenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    val reports: StateFlow<List<ReportRecordEntity>> = repository.reports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<UserPreferenceEntity> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferenceEntity())

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _activeReasonTx = MutableStateFlow<TransactionEntity?>(null)
    val activeReasonTx: StateFlow<TransactionEntity?> = _activeReasonTx.asStateFlow()

    private val _activeReasonSuggestions = MutableStateFlow<List<SuggestedReason>>(emptyList())
    val activeReasonSuggestions: StateFlow<List<SuggestedReason>> = _activeReasonSuggestions.asStateFlow()

    private val _importPreview = MutableStateFlow<WorkbookImportPreview?>(null)
    val importPreview: StateFlow<WorkbookImportPreview?> = _importPreview.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showMessage(msg: String) {
        _statusBanner.value = msg
    }

    // ---- Smart Expense Reason Selection ----

    fun openReasonSelectionForTransactionId(txId: Long) {
        viewModelScope.launch {
            val tx = repository.getTransactionById(txId) ?: return@launch
            openReasonSelection(tx)
        }
    }

    fun openReasonSelection(tx: TransactionEntity) {
        viewModelScope.launch {
            val lookupKey = tx.counterpartyName.ifBlank { tx.displayCounterpartyName }
            val suggestions = repository.getSuggestedReasonsForRecipient(lookupKey)
            _activeReasonSuggestions.value = suggestions
            _activeReasonTx.value = tx
        }
    }

    fun dismissReasonSelection() {
        _activeReasonTx.value = null
        _activeReasonSuggestions.value = emptyList()
    }

    fun confirmExpenseReason(
        txId: Long,
        categoryId: Long,
        subcategoryId: Long?,
        reasonText: String,
        notes: String,
        manualRecipient: String? = null
    ) {
        viewModelScope.launch {
            val updated = repository.confirmExpenseReason(
                transactionId = txId,
                categoryId = categoryId,
                subcategoryId = subcategoryId,
                reasonText = reasonText,
                notes = notes,
                manualRecipient = manualRecipient
            )
            if (updated != null) {
                notificationManager.cancelTransactionNotification(txId)
                _statusBanner.value = "Saved reason for ${updated.displayCounterpartyName} (${updated.categoryNameSnapshot})"
            }
            dismissReasonSelection()
        }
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
        reference: String
    ) {
        viewModelScope.launch {
            val status = if (type == TransactionType.EXPENSE && categoryId == null) {
                TransactionStatus.PENDING_REASON
            } else {
                TransactionStatus.CONFIRMED
            }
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
                    status = status
                )
            ) {
                is SaveTransactionResult.Inserted -> _statusBanner.value = "Recorded ${res.transaction.counterpartyName}"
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
        reference: String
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
                    status = if (type == TransactionType.EXPENSE && categoryId == null) {
                        TransactionStatus.PENDING_REASON
                    } else {
                        TransactionStatus.CONFIRMED
                    }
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

    // ---- SMS Manual Import, Sample Testing & Inbox Scan ----

    fun processManualSms(sender: String, body: String, triggerNotification: Boolean = true) {
        viewModelScope.launch {
            when (
                val outcome = smsProcessor.processIncomingSms(
                    sender = sender.ifBlank { "CBE" },
                    body = body,
                    receivedTimestampMillis = System.currentTimeMillis(),
                    requireCbeSender = false,
                    showNotificationForOutgoing = triggerNotification
                )
            ) {
                is SmsProcessingOutcome.Recorded -> {
                    val tx = outcome.transaction
                    _statusBanner.value = when {
                        tx.type == TransactionType.EXPENSE && tx.counterpartyName.isBlank() ->
                            "Detected ${tx.displayCounterpartyName} (${tx.amount} ETB). Select reason!"
                        tx.type == TransactionType.EXPENSE ->
                            "Detected outgoing ${tx.amount} ETB to ${tx.counterpartyName}. Select reason!"
                        else ->
                            "Detected incoming ${tx.amount} ETB from ${tx.displayCounterpartyName}."
                    }
                    if (tx.type == TransactionType.EXPENSE) {
                        openReasonSelection(tx)
                    }
                }
                is SmsProcessingOutcome.DuplicateSkipped -> _statusBanner.value = "Skipped duplicate: ${outcome.reason}"
                is SmsProcessingOutcome.FailedIgnored -> _statusBanner.value = "Ignored failed transfer: ${outcome.reason}"
                is SmsProcessingOutcome.Unrecognized -> _statusBanner.value = "Unrecognized SMS: ${outcome.reason}"
            }
        }
    }

    fun scanDeviceSmsInbox() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val summary = smsProcessor.scanSmsInbox()
                _statusBanner.value = if (!summary.permissionGranted) {
                    "SMS permission not granted. You can grant READ_SMS or paste CBE SMS messages manually."
                } else {
                    "Scanned ${summary.scannedCount} CBE SMS: ${summary.importedCount} new, ${summary.duplicateCount} duplicates, ${summary.failedIgnoredCount} failed ignored."
                }
            } finally {
                _isBusy.value = false
            }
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

    // ---- Excel Export ----

    fun generateExcelReport(
        reportType: String,
        period: AnalyticsPeriod,
        calendarSystem: String,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        onGenerated: (File) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val allTx = repository.getAllTransactionsOnce()
                val range = AnalyticsEngine.resolveRange(period, calendarSystem, customStartMillis = customStartMillis, customEndMillis = customEndMillis)
                val scopedTx = allTx.filter {
                    it.timestampEpochMillis in range.startMillis..range.endMillis
                }
                val allTenants = repository.getAllTenantsOnce()
                val allRentals = repository.getAllRentalPaymentsOnce()
                val prefs = repository.getPreferencesOnce()
                val authoritativeCbeBalance = FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx)

                val reportsDir = File(app.filesDir, "reports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "CBE_Report_${reportType}_${stamp}.xlsx"
                val outFile = File(reportsDir, fileName)

                val exportRes = withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { fos ->
                        XlsxWorkbookWriter.writeReport(
                            outputStream = fos,
                            reportType = reportType,
                            calendarSystem = calendarSystem,
                            periodLabel = range.label,
                            openingTrackedBalance = prefs.openingTrackedBalance,
                            transactions = scopedTx,
                            tenants = allTenants,
                            rentalPayments = allRentals,
                            latestCbeBalance = authoritativeCbeBalance
                        )
                    }
                }

                repository.saveReportRecord(
                    ReportRecordEntity(
                        title = "${reportType.replace('_', ' ')} (${range.label})",
                        reportType = reportType,
                        calendarSystem = calendarSystem,
                        periodLabel = range.label,
                        startMillis = range.startMillis,
                        endMillis = range.endMillis,
                        filePath = outFile.absolutePath,
                        rowCount = exportRes.totalRowsWritten
                    )
                )
                _statusBanner.value = "Excel generated: ${exportRes.sheetCount} sheets (${exportRes.totalRowsWritten} rows)"
                onGenerated(outFile)
            } catch (e: Exception) {
                _statusBanner.value = "Excel export failed: ${e.message ?: "unknown error"}"
            } finally {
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
}
