package com.example.excel

import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.RentalPaymentEntity
import com.example.data.db.ReportType
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.domain.InternalTransferRecord
import com.example.domain.StatementDirectionInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportTypeFilter(val label: String) {
    ALL("All"),
    INCOME("Income"),
    EXPENSES("Expenses"),
    TRANSFERS("Transfers")
}

data class AccountReportBreakdown(
    val accountId: Long?,
    val institutionName: String,
    val accountName: String,
    val institutionId: String? = null,
    val accountType: String,
    val maskedAccount: String,
    val currency: String,
    val currentBalance: Double?,
    val balanceSource: String,
    val lastSyncedAt: Long,
    val accountStatus: String,
    val includeInTotal: Boolean,
    val externalIncome: Double,
    val externalExpenses: Double,
    val transferCount: Int,
    val transactionCount: Int
)

data class RentalPreviewRow(
    val tenantName: String,
    val unitLabel: String,
    val periodLabel: String,
    val expectedAmount: Double,
    val paidAmount: Double,
    val status: String,
    val paymentDateText: String
)

data class ExcelPreviewRow(
    val transaction: TransactionEntity,
    val direction: StatementDirectionInfo,
    val formattedDate: String
)

/**
 * Single immutable source of truth shared identically by both the in-app Excel Export Preview
 * and the generated `.xlsx` workbook writer. Ensures preview numbers and rows match the
 * downloaded Excel file 100%.
 */
data class ExcelReportSnapshot(
    val title: String,
    val reportType: String,
    val periodLabel: String,
    val startMillis: Long,
    val endMillis: Long,
    val calendarSystem: String,
    val currencyCode: String,
    val bankFilterAccountId: Long?,
    val bankFilterLabel: String,
    val typeFilter: ExportTypeFilter,
    val allScopedTransactions: List<TransactionEntity>,
    val filteredTransactions: List<TransactionEntity>,
    val internalTransfers: List<InternalTransferRecord>,
    val accounts: List<AccountEntity>,
    val accountBreakdowns: List<AccountReportBreakdown>,
    val totalIncome: Double,
    val totalExpenses: Double,
    val netCashFlow: Double,
    val incomeCount: Int,
    val expenseCount: Int,
    val transferLegCount: Int,
    val latestCbeBalance: Double?,
    val directionByTxId: Map<Long, StatementDirectionInfo>,
    val additionalRecords: List<AdditionalRecordEntity> = emptyList(),
    val ledgerTotalIncome: Double = totalIncome,
    val ledgerTotalExpenses: Double = totalExpenses,
    val additionalIncomeTotal: Double = 0.0,
    val additionalExpenseTotal: Double = 0.0,
    val linkedAdditionalCount: Int = 0,
    val rentalPreviewRows: List<RentalPreviewRow> = emptyList(),
    val selectedCategoryLabels: List<String> = emptyList(),
    val includeAdditionalRecordsSheet: Boolean = false
)

object ExcelReportBuilder {

    fun buildSnapshot(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        reportType: String = ReportType.COMPLETE,
        period: AnalyticsPeriod = AnalyticsPeriod.ALL_TIME,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        calendarSystem: String = CalendarSystem.ETHIOPIAN,
        currencyCode: String = "ETB",
        bankFilterAccountId: Long? = null,
        typeFilter: ExportTypeFilter = ExportTypeFilter.ALL,
        latestCbeBalance: Double? = null,
        customTitle: String? = null,
        additionalRecords: List<AdditionalRecordEntity> = emptyList(),
        tenants: List<TenantEntity> = emptyList(),
        rentalPayments: List<RentalPaymentEntity> = emptyList(),
        includeAdditionalRecordsSheet: Boolean = false
    ): ExcelReportSnapshot {
        val range = AnalyticsEngine.resolveRange(
            period = period,
            calendarSystem = calendarSystem,
            customStartMillis = customStartMillis,
            customEndMillis = customEndMillis
        )
        val periodLabel = if (period == AnalyticsPeriod.CUSTOM && customStartMillis != null && customEndMillis != null) {
            val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
            "${fmt.format(Date(customStartMillis))} – ${fmt.format(Date(customEndMillis))}"
        } else {
            range.label
        }
        return buildSnapshotForRange(
            allTransactions = allTransactions,
            accounts = accounts,
            reportType = reportType,
            periodLabel = periodLabel,
            startMillis = range.startMillis,
            endMillis = range.endMillis,
            calendarSystem = calendarSystem,
            currencyCode = currencyCode,
            bankFilterAccountId = bankFilterAccountId,
            typeFilter = typeFilter,
            latestCbeBalance = latestCbeBalance,
            customTitle = customTitle,
            additionalRecords = additionalRecords,
            tenants = tenants,
            rentalPayments = rentalPayments,
            includeAdditionalRecordsSheet = includeAdditionalRecordsSheet
        )
    }

    fun buildSnapshotForRange(
        allTransactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        reportType: String = ReportType.COMPLETE,
        periodLabel: String,
        startMillis: Long,
        endMillis: Long,
        calendarSystem: String = CalendarSystem.ETHIOPIAN,
        currencyCode: String = "ETB",
        bankFilterAccountId: Long? = null,
        typeFilter: ExportTypeFilter = ExportTypeFilter.ALL,
        latestCbeBalance: Double? = null,
        customTitle: String? = null,
        additionalRecords: List<AdditionalRecordEntity> = emptyList(),
        tenants: List<TenantEntity> = emptyList(),
        rentalPayments: List<RentalPaymentEntity> = emptyList(),
        includeAdditionalRecordsSheet: Boolean = false
    ): ExcelReportSnapshot {
        val validAll = allTransactions.filter { it.status != TransactionStatus.FAILED }
        val txByIdAll = validAll.associateBy { it.id }

        // Scope by date range
        val dateScoped = validAll
            .filter { it.timestampEpochMillis in startMillis..endMillis }
            .sortedByDescending { it.timestampEpochMillis }

        // Scope by bank / wallet account (include linked partner legs for complete transfer display)
        val selectedAccount = bankFilterAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
        val bankScoped = if (bankFilterAccountId == null) {
            dateScoped
        } else {
            dateScoped.filter { it.accountId == bankFilterAccountId }
        }
        val bankFilterLabel = when {
            selectedAccount != null -> "${selectedAccount.institutionName} (${selectedAccount.displayName})"
            else -> "All Banks & Wallets"
        }

        // Direction map uses FULL validAll map so cross-bank paired partner info is always resolved
        val directionByTxId = bankScoped.associate { tx ->
            tx.id to InternalTransferEngine.resolveDirection(tx, accounts, txByIdAll)
        }

        // Type filter applied to displayed / exported transaction rows
        val filteredTransactions = when (typeFilter) {
            ExportTypeFilter.ALL -> bankScoped
            ExportTypeFilter.INCOME -> bankScoped.filter { !it.isInternalTransfer && it.type == TransactionType.INCOME }
            ExportTypeFilter.EXPENSES -> bankScoped.filter { !it.isInternalTransfer && it.type == TransactionType.EXPENSE }
            ExportTypeFilter.TRANSFERS -> bankScoped.filter { it.isInternalTransfer }
        }

        // Scope additional records identically by period, bank/wallet filter, and type filter.
        // Deduplicate persisted records by positive id.
        val scopedAdditionalRecords = additionalRecords
            .let { raw ->
                val seen = mutableSetOf<Long>()
                raw.filter { rec ->
                    if (rec.id > 0L) seen.add(rec.id) else true
                }
            }
            .filter { it.transactionDateMillis in startMillis..endMillis }
            .filter { rec ->
                if (bankFilterAccountId == null) true
                else rec.accountId == bankFilterAccountId
            }
            .filter { rec ->
                when (typeFilter) {
                    ExportTypeFilter.ALL -> true
                    ExportTypeFilter.INCOME -> rec.recordType == TransactionType.INCOME
                    ExportTypeFilter.EXPENSES -> rec.recordType == TransactionType.EXPENSE
                    ExportTypeFilter.TRANSFERS -> false
                }
            }
            .sortedByDescending { it.transactionDateMillis }

        // Anti-double-count rule:
        // Ledger totals come from external (non-internal-transfer) transactions.
        // Additional record totals include ONLY unlinked records (!isLinkedToTransaction).
        val externalInScope = filteredTransactions.filter { !it.isInternalTransfer }
        val incomes = externalInScope.filter { it.type == TransactionType.INCOME }
        val expenses = externalInScope.filter { it.type == TransactionType.EXPENSE }
        val ledgerIncome = incomes.sumOf { it.amount }
        val ledgerExpenses = expenses.sumOf { it.amount }

        val unlinkedAdditional = scopedAdditionalRecords.filter { !it.isLinkedToTransaction }
        val additionalIncomeTotal = unlinkedAdditional
            .filter { it.recordType == TransactionType.INCOME }
            .sumOf { it.amount }
        val additionalExpenseTotal = unlinkedAdditional
            .filter { it.recordType == TransactionType.EXPENSE }
            .sumOf { it.amount }
        val linkedAdditionalCount = scopedAdditionalRecords.count { it.isLinkedToTransaction }

        val totalIncome = ledgerIncome + additionalIncomeTotal
        val totalExpenses = ledgerExpenses + additionalExpenseTotal
        val netCashFlow = totalIncome - totalExpenses

        // Internal transfer records preserve paired partner institution/account info from dateScoped
        val relevantTransferLegs = if (typeFilter == ExportTypeFilter.INCOME || typeFilter == ExportTypeFilter.EXPENSES) {
            emptyList()
        } else {
            val ids = bankScoped.filter { it.isInternalTransfer }.flatMap { tx ->
                listOfNotNull(tx.id, tx.linkedTransferId)
            }.toSet()
            dateScoped.filter { it.id in ids }
        }
        val internalTransfers = InternalTransferEngine.buildInternalTransferRecords(
            transactions = relevantTransferLegs,
            accounts = accounts
        )

        val scopedAccounts = if (selectedAccount != null) listOf(selectedAccount) else accounts
        val accountBreakdowns = buildAccountBreakdowns(scopedAccounts, filteredTransactions, bankFilterAccountId == null)

        val useEth = calendarSystem == CalendarSystem.ETHIOPIAN
        val tenantById = tenants.associateBy { it.id }
        val rentalPreviewRows = rentalPayments
            .filter { p ->
                val payMs = p.paymentDateMillis
                if (payMs != null) payMs in startMillis..endMillis else true
            }
            .map { p ->
                val t = tenantById[p.tenantId]
                val pLabel = if (useEth) {
                    "${EthiopianCalendar.monthNameAmharic(p.ethiopianMonth)} ${p.ethiopianYear}"
                } else {
                    val g = EthiopianCalendar.ethiopicToGregorian(p.ethiopianYear, p.ethiopianMonth, 1)
                    "${g.year}-${String.format(Locale.US, "%02d", g.month)} (${EthiopianCalendar.monthNameEnglish(p.ethiopianMonth)})"
                }
                RentalPreviewRow(
                    tenantName = t?.name ?: "Tenant #${p.tenantId}",
                    unitLabel = t?.unitLabel.orEmpty(),
                    periodLabel = pLabel,
                    expectedAmount = p.expectedAmount,
                    paidAmount = p.paidAmount,
                    status = p.status,
                    paymentDateText = p.paymentDateText.ifBlank { "-" }
                )
            }

        val selectedCategoryLabels = buildSet {
            externalInScope.forEach { tx ->
                val cat = if (tx.type == TransactionType.EXPENSE) {
                    DefaultFinanceCatalog.normalizeExpenseCategoryName(tx.categoryNameSnapshot)
                } else {
                    tx.categoryNameSnapshot.trim()
                }
                if (cat.isNotBlank()) add(cat)
            }
            scopedAdditionalRecords.forEach { rec ->
                val reasons = rec.reasonsList
                if (reasons.isNotEmpty()) addAll(reasons)
                else if (rec.primaryCategory.isNotBlank()) add(rec.primaryCategory.trim())
            }
        }.sorted()

        val resolvedCbeBalance = latestCbeBalance ?: validAll
            .filter {
                TransactionSource.isSmsSource(it.source) &&
                    it.institutionId == "cbe" &&
                    it.accountBalanceAfter != null
            }
            .maxWithOrNull(compareBy<TransactionEntity> { it.timestampEpochMillis }.thenBy { it.id })
            ?.accountBalanceAfter

        val title = customTitle?.takeIf { it.isNotBlank() } ?: buildString {
            append("BirrFlow Financial Statement")
            if (typeFilter != ExportTypeFilter.ALL) append(" — ${typeFilter.label}")
        }

        return ExcelReportSnapshot(
            title = title,
            reportType = reportType,
            periodLabel = periodLabel,
            startMillis = startMillis,
            endMillis = endMillis,
            calendarSystem = calendarSystem,
            currencyCode = currencyCode,
            bankFilterAccountId = bankFilterAccountId,
            bankFilterLabel = bankFilterLabel,
            typeFilter = typeFilter,
            allScopedTransactions = bankScoped,
            filteredTransactions = filteredTransactions,
            internalTransfers = internalTransfers,
            accounts = scopedAccounts,
            accountBreakdowns = accountBreakdowns,
            totalIncome = totalIncome,
            totalExpenses = totalExpenses,
            netCashFlow = netCashFlow,
            incomeCount = incomes.size,
            expenseCount = expenses.size,
            transferLegCount = filteredTransactions.count { it.isInternalTransfer },
            latestCbeBalance = resolvedCbeBalance,
            directionByTxId = directionByTxId,
            additionalRecords = scopedAdditionalRecords,
            ledgerTotalIncome = ledgerIncome,
            ledgerTotalExpenses = ledgerExpenses,
            additionalIncomeTotal = additionalIncomeTotal,
            additionalExpenseTotal = additionalExpenseTotal,
            linkedAdditionalCount = linkedAdditionalCount,
            rentalPreviewRows = rentalPreviewRows,
            selectedCategoryLabels = selectedCategoryLabels,
            includeAdditionalRecordsSheet = includeAdditionalRecordsSheet
        )
    }

    private fun buildAccountBreakdowns(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        includeUnlinkedGroup: Boolean
    ): List<AccountReportBreakdown> {
        val list = mutableListOf<AccountReportBreakdown>()
        accounts.forEach { acct ->
            val acctTx = transactions.filter { it.accountId == acct.id }
            val ext = acctTx.filter { !it.isInternalTransfer }
            list += AccountReportBreakdown(
                accountId = acct.id,
                institutionName = InternalTransferEngine.resolveInstitutionDisplayName(acct.institutionId, acct.institutionName, acct),
                accountName = acct.displayName,
                institutionId = acct.institutionId,
                accountType = acct.accountType,
                maskedAccount = acct.maskedAccountNumber.ifBlank { InternalTransferEngine.NOT_IDENTIFIED_LABEL },
                currency = acct.currency.ifBlank { "ETB" },
                currentBalance = acct.currentBalance,
                balanceSource = acct.balanceSource,
                lastSyncedAt = acct.lastSyncedAt,
                accountStatus = acct.accountStatus,
                includeInTotal = acct.includeInTotal,
                externalIncome = ext.filter { it.type == TransactionType.INCOME }.sumOf { it.amount },
                externalExpenses = ext.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount },
                transferCount = acctTx.count { it.isInternalTransfer },
                transactionCount = acctTx.size
            )
        }

        if (includeUnlinkedGroup) {
            val unlinked = transactions.filter { it.accountId == null }
            if (unlinked.isNotEmpty()) {
                val groupedByBank = unlinked.groupBy {
                    InternalTransferEngine.resolveInstitutionDisplayName(it.institutionId, it.bankName)
                }
                groupedByBank.forEach { (bank, txs) ->
                    val ext = txs.filter { !it.isInternalTransfer }
                    list += AccountReportBreakdown(
                        accountId = null,
                        institutionName = bank,
                        accountName = "Unlinked Account",
                        institutionId = txs.firstOrNull()?.institutionId,
                        accountType = "UNLINKED",
                        maskedAccount = InternalTransferEngine.NOT_IDENTIFIED_LABEL,
                        currency = txs.firstOrNull()?.currency?.ifBlank { "ETB" } ?: "ETB",
                        currentBalance = null,
                        balanceSource = "UNKNOWN",
                        lastSyncedAt = 0L,
                        accountStatus = "ACTIVE",
                        includeInTotal = false,
                        externalIncome = ext.filter { it.type == TransactionType.INCOME }.sumOf { it.amount },
                        externalExpenses = ext.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount },
                        transferCount = txs.count { it.isInternalTransfer },
                        transactionCount = txs.size
                    )
                }
            }
        }
        return list
    }
}
