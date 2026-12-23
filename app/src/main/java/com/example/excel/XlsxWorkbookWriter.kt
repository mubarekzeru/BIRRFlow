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
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.domain.InternalTransferRecord
import com.example.domain.StatementDirectionInfo
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, 100% Android-compatible offline OOXML (.xlsx) workbook generator.
 *
 * Produces standards-compliant Excel workbooks matching the exact in-app Excel Export Preview:
 * 1. Financial Summary
 * 2. All Transactions
 * 3. Income
 * 4. Expenses
 * 5. Internal Transfers
 * 6. Account Balances
 *
 * Features:
 * - Dark navy & electric-blue headers, subtle zebra rows, bold total rows
 * - ETB currency formatting (#,##0.00" ETB")
 * - Frozen top header rows and AutoFilter ranges
 * - Automatic column widths
 * - Live Excel formulas (SUM, subtraction)
 * - Conditional formatting rules (positive/negative highlights)
 * - Embedded native Excel OOXML bar/column charts
 * - Full UTF-8 Amharic (Ge'ez) & English support
 */
object XlsxWorkbookWriter {

    // Style index mapping matching buildStylesXml()
    private const val STYLE_DEFAULT = 0
    private const val STYLE_HEADER = 1
    private const val STYLE_CURRENCY = 2
    private const val STYLE_ZEBRA_TEXT = 3
    private const val STYLE_ZEBRA_CURRENCY = 4
    private const val STYLE_TOTAL_LABEL = 5
    private const val STYLE_TOTAL_CURRENCY = 6
    private const val STYLE_SECTION_TITLE = 7
    private const val STYLE_DATE = 8
    private const val STYLE_ZEBRA_DATE = 9
    private const val STYLE_INTEGER = 10
    private const val STYLE_PERCENT = 11

    private sealed class CellVal {
        data class Text(val value: String, val style: Int = STYLE_DEFAULT) : CellVal()
        data class Number(val value: Double, val style: Int = STYLE_CURRENCY) : CellVal()
        data class Formula(val formula: String, val cachedValue: Double, val style: Int = STYLE_CURRENCY) : CellVal()
    }

    private data class ChartSpec(
        val chartIndex: Int,
        val title: String,
        val sheetName: String,
        val categoryRange: String, // e.g. A2:A4
        val valueRanges: List<Pair<String, String>>, // Pair(seriesName, range)
        val anchorCol: Int,
        val anchorRow: Int
    )

    private data class ConditionalRuleSpec(
        val sqref: String,
        val operator: String, // "lessThan", "greaterThan"
        val formulaValue: String,
        val dxfId: Int
    )

    private data class SheetSpec(
        val name: String,
        val rows: List<List<CellVal>>,
        val freezeHeaderRow: Boolean = true,
        val autoFilterColCount: Int = 0,
        val conditionalRules: List<ConditionalRuleSpec> = emptyList(),
        val chart: ChartSpec? = null
    )

    data class ExportResult(
        val sheetCount: Int,
        val totalRowsWritten: Int
    )

    /**
     * Writes an Excel workbook directly from an immutable [ExcelReportSnapshot], guaranteeing
     * 100% parity with what the user reviewed in the in-app Excel Export Preview.
     */
    fun writeSnapshot(
        outputStream: OutputStream,
        snapshot: ExcelReportSnapshot,
        tenants: List<TenantEntity> = emptyList(),
        rentalPayments: List<RentalPaymentEntity> = emptyList()
    ): ExportResult {
        val useEth = snapshot.calendarSystem == CalendarSystem.ETHIOPIAN
        val txList = snapshot.filteredTransactions
        val dirMap = snapshot.directionByTxId
        val sheets = mutableListOf<SheetSpec>()

        fun addCompleteSixSheets() {
            sheets += buildFinancialSummarySheet(snapshot, chartIdx = 1)
            sheets += buildAllTransactionsSheet(txList, dirMap, snapshot.accounts, useEth)
            sheets += buildIncomeSheet(txList, dirMap, snapshot.accounts, useEth)
            sheets += buildExpensesSheet(txList, dirMap, snapshot.accounts, useEth)
            sheets += buildInternalTransfersSheet(snapshot.internalTransfers, useEth)
            sheets += buildAccountBalancesSheet(snapshot.accountBreakdowns)
        }

        when (snapshot.reportType) {
            ReportType.INCOME_ONLY -> {
                val analytics = AnalyticsEngine.analyze(
                    allTransactions = txList,
                    filter = AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME),
                    calendarSystem = snapshot.calendarSystem
                )
                sheets += buildIncomeSheet(txList, dirMap, snapshot.accounts, useEth)
                sheets += buildIncomeAnalyticsSheet(txList, analytics)
            }
            ReportType.EXPENSES_ONLY -> {
                val analytics = AnalyticsEngine.analyze(
                    allTransactions = txList,
                    filter = AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME),
                    calendarSystem = snapshot.calendarSystem
                )
                sheets += buildExpensesSheet(txList, dirMap, snapshot.accounts, useEth)
                sheets += buildExpenseAnalyticsSheet(txList, analytics, chartIdx = 1)
            }
            ReportType.RENTAL_ONLY -> {
                sheets += buildRentalManagementSheet(tenants, rentalPayments, useEth)
            }
            ReportType.ANALYTICS_ONLY -> {
                val analytics = AnalyticsEngine.analyze(
                    allTransactions = txList,
                    filter = AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME),
                    calendarSystem = snapshot.calendarSystem
                )
                sheets += buildFinancialSummarySheet(snapshot, chartIdx = 1)
                sheets += buildExpenseAnalyticsSheet(txList, analytics, chartIdx = 2)
                sheets += buildIncomeAnalyticsSheet(txList, analytics)
                sheets += buildAnnualSummarySheet(txList, useEth, chartIdx = 3)
            }
            else -> addCompleteSixSheets()
        }

        if (snapshot.additionalRecords.isNotEmpty() || snapshot.includeAdditionalRecordsSheet) {
            sheets += buildAdditionalRecordsSheet(snapshot.additionalRecords, useEth)
        }

        writeXlsxArchive(outputStream, sheets)
        return ExportResult(
            sheetCount = sheets.size,
            totalRowsWritten = sheets.sumOf { it.rows.size }
        )
    }

    fun writeReport(
        outputStream: OutputStream,
        reportType: String,
        calendarSystem: String,
        periodLabel: String,
        openingTrackedBalance: Double,
        transactions: List<TransactionEntity>,
        tenants: List<TenantEntity>,
        rentalPayments: List<RentalPaymentEntity>,
        latestCbeBalance: Double? = null,
        accounts: List<AccountEntity> = emptyList()
    ): ExportResult {
        val snapshot = ExcelReportBuilder.buildSnapshotForRange(
            allTransactions = transactions,
            accounts = accounts,
            reportType = reportType,
            periodLabel = periodLabel,
            startMillis = Long.MIN_VALUE / 2,
            endMillis = Long.MAX_VALUE / 2,
            calendarSystem = calendarSystem,
            latestCbeBalance = latestCbeBalance
        )
        return writeSnapshot(
            outputStream = outputStream,
            snapshot = snapshot,
            tenants = tenants,
            rentalPayments = rentalPayments
        )
    }

    // ---- Sheet 1: Financial Summary ----
    private fun buildFinancialSummarySheet(
        snapshot: ExcelReportSnapshot,
        chartIdx: Int
    ): SheetSpec {
        val rows = mutableListOf(
            headerRow("BirrFlow Financial Metric (${snapshot.periodLabel})", "Amount / Value", "Notes"),
            listOf(
                CellVal.Text("Total Income"),
                CellVal.Number(snapshot.totalIncome, STYLE_CURRENCY),
                CellVal.Text("External income (excludes internal own-account transfers)")
            ),
            listOf(
                CellVal.Text("Total Expenses", STYLE_ZEBRA_TEXT),
                CellVal.Number(snapshot.totalExpenses, STYLE_ZEBRA_CURRENCY),
                CellVal.Text("External expenses (excludes internal own-account transfers)", STYLE_ZEBRA_TEXT)
            ),
            listOf(
                CellVal.Text("Net Cash Flow", STYLE_TOTAL_LABEL),
                CellVal.Formula("B2-B3", snapshot.netCashFlow, STYLE_TOTAL_CURRENCY),
                CellVal.Text("Total Income minus Total Expenses (cash flow only)", STYLE_TOTAL_LABEL)
            ),
            listOf(
                CellVal.Text(
                    if (snapshot.accounts.isEmpty()) "Current CBE Account Balance" else "Current Primary / CBE Account Balance",
                    STYLE_TOTAL_LABEL
                ),
                if (snapshot.latestCbeBalance != null) {
                    CellVal.Number(snapshot.latestCbeBalance, STYLE_TOTAL_CURRENCY)
                } else {
                    CellVal.Text("Not available", STYLE_TOTAL_LABEL)
                },
                CellVal.Text("Authoritative balance reported by newest bank SMS", STYLE_TOTAL_LABEL)
            ),
            listOf(
                CellVal.Text("Report Title"),
                CellVal.Text(snapshot.title),
                CellVal.Text("Scope: ${snapshot.bankFilterLabel} • Filter: ${snapshot.typeFilter.label}")
            ),
            listOf(
                CellVal.Text("Total Transactions", STYLE_ZEBRA_TEXT),
                CellVal.Number(snapshot.filteredTransactions.size.toDouble(), STYLE_INTEGER),
                CellVal.Text("${snapshot.incomeCount} income • ${snapshot.expenseCount} expenses • ${snapshot.internalTransfers.size} transfer(s)", STYLE_ZEBRA_TEXT)
            ),
            listOf(
                CellVal.Text("Incoming Transaction Count"),
                CellVal.Number(snapshot.incomeCount.toDouble(), STYLE_INTEGER),
                CellVal.Text("Completed external credit transactions")
            ),
            listOf(
                CellVal.Text("Outgoing Transaction Count", STYLE_ZEBRA_TEXT),
                CellVal.Number(snapshot.expenseCount.toDouble(), STYLE_INTEGER),
                CellVal.Text("Completed external debit transactions", STYLE_ZEBRA_TEXT)
            ),
            listOf(
                CellVal.Text("Internal Transfers Count"),
                CellVal.Number(snapshot.internalTransfers.size.toDouble(), STYLE_INTEGER),
                CellVal.Text("Own-account transfers excluded from Income/Expenses")
            )
        )

        if (snapshot.additionalRecords.isNotEmpty()) {
            rows += listOf(CellVal.Text("", STYLE_DEFAULT), CellVal.Text("", STYLE_DEFAULT), CellVal.Text("", STYLE_DEFAULT))
            rows += listOf(
                CellVal.Text("Ledger vs. Additional Records Breakdown", STYLE_SECTION_TITLE),
                CellVal.Text("Amount (ETB)", STYLE_SECTION_TITLE),
                CellVal.Text("Anti-Double-Count Note", STYLE_SECTION_TITLE)
            )
            rows += listOf(
                CellVal.Text("Ledger External Income"),
                CellVal.Number(snapshot.ledgerTotalIncome, STYLE_CURRENCY),
                CellVal.Text("${snapshot.incomeCount} ledger income transaction(s)")
            )
            rows += listOf(
                CellVal.Text("Additional Income (Unlinked)", STYLE_ZEBRA_TEXT),
                CellVal.Number(snapshot.additionalIncomeTotal, STYLE_ZEBRA_CURRENCY),
                CellVal.Text("Added to Total Income (excludes linked records)", STYLE_ZEBRA_TEXT)
            )
            rows += listOf(
                CellVal.Text("Ledger External Expenses"),
                CellVal.Number(snapshot.ledgerTotalExpenses, STYLE_CURRENCY),
                CellVal.Text("${snapshot.expenseCount} ledger expense transaction(s)")
            )
            rows += listOf(
                CellVal.Text("Additional Expenses (Unlinked)", STYLE_ZEBRA_TEXT),
                CellVal.Number(snapshot.additionalExpenseTotal, STYLE_ZEBRA_CURRENCY),
                CellVal.Text("Added to Total Expenses (excludes linked records)", STYLE_ZEBRA_TEXT)
            )
            rows += listOf(
                CellVal.Text("Additional Records Logged"),
                CellVal.Number(snapshot.additionalRecords.size.toDouble(), STYLE_INTEGER),
                CellVal.Text("${snapshot.linkedAdditionalCount} linked to existing tx (never double-counted)")
            )
        }

        if (snapshot.accountBreakdowns.isNotEmpty()) {
            rows += listOf(CellVal.Text("", STYLE_DEFAULT), CellVal.Text("", STYLE_DEFAULT), CellVal.Text("", STYLE_DEFAULT))
            rows += listOf(
                CellVal.Text("Accounts & Digital Wallets Snapshot", STYLE_SECTION_TITLE),
                CellVal.Text("Balance", STYLE_SECTION_TITLE),
                CellVal.Text("Source & Activity", STYLE_SECTION_TITLE)
            )
            snapshot.accountBreakdowns.forEachIndexed { idx, acct ->
                val z = idx % 2 == 1
                val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
                val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                rows += listOf(
                    CellVal.Text("${acct.institutionName} — ${acct.accountName} (${acct.currency})", txtS),
                    if (acct.currentBalance != null) CellVal.Number(acct.currentBalance, curS) else CellVal.Text("Not synced", txtS),
                    CellVal.Text(
                        "${acct.balanceSource} • ${acct.transactionCount} tx • ${if (acct.includeInTotal) "Included in Total" else "Excluded"}",
                        txtS
                    )
                )
            }
        }

        return SheetSpec(
            name = "Financial Summary",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 3,
            conditionalRules = listOf(
                ConditionalRuleSpec("B4:B4", "lessThan", "0", dxfId = 0),
                ConditionalRuleSpec("B4:B4", "greaterThan", "0", dxfId = 1)
            ),
            chart = ChartSpec(
                chartIndex = chartIdx,
                title = "Income vs Expenses & Net Cash Flow (ETB)",
                sheetName = "Financial Summary",
                categoryRange = "A2:A4",
                valueRanges = listOf("ETB" to "B2:B4"),
                anchorCol = 4,
                anchorRow = 1
            )
        )
    }

    // ---- Sheet 2: All Transactions ----
    private fun buildAllTransactionsSheet(
        txList: List<TransactionEntity>,
        dirMap: Map<Long, StatementDirectionInfo>,
        accounts: List<AccountEntity>,
        useEth: Boolean
    ): SheetSpec {
        val txById = txList.associateBy { it.id }
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Date", "Description", "Transaction Type",
            "Sending Bank / Wallet", "Receiving Bank / Wallet",
            "Amount", "Reason / Category", "Transaction Reference", "Status"
        )
        txList.forEachIndexed { idx, tx ->
            val dir = dirMap[tx.id] ?: InternalTransferEngine.resolveDirection(tx, accounts, txById)
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val dtS = if (z) STYLE_ZEBRA_DATE else STYLE_DATE
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            rows += listOf(
                CellVal.Text(formatDateWithTime(tx, useEth), dtS),
                CellVal.Text(dir.description, txtS),
                CellVal.Text(dir.transactionTypeLabel, txtS),
                CellVal.Text(dir.sendingInstitution, txtS),
                CellVal.Text(dir.receivingInstitution, txtS),
                CellVal.Number(tx.amount, curS),
                CellVal.Text(dir.reasonOrCategory, txtS),
                CellVal.Text(dir.reference, txtS),
                CellVal.Text(
                    when {
                        tx.isInternalTransfer -> "INTERNAL_TRANSFER"
                        tx.isSkippedReason -> "SKIPPED_REASON"
                        else -> tx.status
                    },
                    txtS
                )
            )
        }
        val lastDataRow = rows.size
        val sumVal = txList.sumOf { it.amount }
        rows += listOf(
            CellVal.Text("TOTAL (${txList.size} records)", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(F2:F$lastDataRow)", sumVal, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL)
        )
        return SheetSpec(
            name = "All Transactions",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 9
        )
    }

    // ---- Sheet 3: Income ----
    private fun buildIncomeSheet(
        txList: List<TransactionEntity>,
        dirMap: Map<Long, StatementDirectionInfo>,
        accounts: List<AccountEntity>,
        useEth: Boolean
    ): SheetSpec {
        val txById = txList.associateBy { it.id }
        val incomes = txList.filter { !it.isInternalTransfer && it.type == TransactionType.INCOME }
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Date", "Description", "Sending Bank / Wallet", "Receiving Bank / Wallet",
            "Amount", "Reason / Category", "Transaction Reference", "Notes"
        )
        incomes.forEachIndexed { idx, tx ->
            val dir = dirMap[tx.id] ?: InternalTransferEngine.resolveDirection(tx, accounts, txById)
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val dtS = if (z) STYLE_ZEBRA_DATE else STYLE_DATE
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            rows += listOf(
                CellVal.Text(formatDateWithTime(tx, useEth), dtS),
                CellVal.Text(dir.description, txtS),
                CellVal.Text(dir.sendingInstitution, txtS),
                CellVal.Text(dir.receivingInstitution, txtS),
                CellVal.Number(tx.amount, curS),
                CellVal.Text(dir.reasonOrCategory, txtS),
                CellVal.Text(dir.reference, txtS),
                CellVal.Text(tx.notes.ifBlank { "-" }, txtS)
            )
        }
        val lastDataRow = rows.size
        val total = incomes.sumOf { it.amount }
        rows += listOf(
            CellVal.Text("TOTAL INCOME", STYLE_TOTAL_LABEL),
            CellVal.Text("${incomes.size} entries", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(E2:E$lastDataRow)", total, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL)
        )
        return SheetSpec(name = "Income", rows = rows, freezeHeaderRow = true, autoFilterColCount = 8)
    }

    // ---- Sheet 4: Expenses ----
    private fun buildExpensesSheet(
        txList: List<TransactionEntity>,
        dirMap: Map<Long, StatementDirectionInfo>,
        accounts: List<AccountEntity>,
        useEth: Boolean
    ): SheetSpec {
        val txById = txList.associateBy { it.id }
        val expenses = txList.filter { !it.isInternalTransfer && it.type == TransactionType.EXPENSE }
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Date", "Description", "Sending Bank / Wallet", "Receiving Bank / Wallet",
            "Amount", "Category / Subcategory", "Reason", "Transaction Reference"
        )
        expenses.forEachIndexed { idx, tx ->
            val dir = dirMap[tx.id] ?: InternalTransferEngine.resolveDirection(tx, accounts, txById)
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val dtS = if (z) STYLE_ZEBRA_DATE else STYLE_DATE
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            val cat = DefaultFinanceCatalog.normalizeExpenseCategoryName(tx.categoryNameSnapshot)
                .ifBlank { if (tx.isSkippedReason) "Skipped" else "Pending Reason" }
            val catSub = if (tx.subcategoryNameSnapshot.isNotBlank()) "$cat / ${tx.subcategoryNameSnapshot}" else cat
            rows += listOf(
                CellVal.Text(formatDateWithTime(tx, useEth), dtS),
                CellVal.Text(dir.description, txtS),
                CellVal.Text(dir.sendingInstitution, txtS),
                CellVal.Text(dir.receivingInstitution, txtS),
                CellVal.Number(tx.amount, curS),
                CellVal.Text(catSub, txtS),
                CellVal.Text(tx.reasonText.ifBlank { "-" }, txtS),
                CellVal.Text(dir.reference, txtS)
            )
        }
        val lastDataRow = rows.size
        val total = expenses.sumOf { it.amount }
        rows += listOf(
            CellVal.Text("TOTAL EXPENSES", STYLE_TOTAL_LABEL),
            CellVal.Text("${expenses.size} entries", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(E2:E$lastDataRow)", total, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL)
        )
        return SheetSpec(name = "Expenses", rows = rows, freezeHeaderRow = true, autoFilterColCount = 8)
    }

    // ---- Sheet 5: Internal Transfers ----
    private fun buildInternalTransfersSheet(
        transfers: List<InternalTransferRecord>,
        useEth: Boolean
    ): SheetSpec {
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Date", "From Institution", "From Account",
            "To Institution", "To Account", "Amount",
            "Reference", "Status"
        )
        transfers.forEachIndexed { idx, t ->
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val dtS = if (z) STYLE_ZEBRA_DATE else STYLE_DATE
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            val anchor = t.outgoingTx ?: t.incomingTx
            val dateText = if (anchor != null) {
                formatDateWithTime(anchor, useEth)
            } else {
                EthiopianCalendar.formatDateForSystem(t.timestampMillis, useEthiopian = useEth, preferAmharic = true)
            }
            rows += listOf(
                CellVal.Text(dateText, dtS),
                CellVal.Text(t.fromInstitution, txtS),
                CellVal.Text(t.fromAccount, txtS),
                CellVal.Text(t.toInstitution, txtS),
                CellVal.Text(t.toAccount, txtS),
                CellVal.Number(t.amount, curS),
                CellVal.Text(t.referenceNumber, txtS),
                CellVal.Text(t.status, txtS)
            )
        }
        val lastDataRow = rows.size
        val sumTransfers = transfers.sumOf { it.amount }
        rows += listOf(
            CellVal.Text("TOTAL TRANSFERS (${transfers.size})", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(F2:F$lastDataRow)", sumTransfers, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("Excluded from net cash flow", STYLE_TOTAL_LABEL)
        )
        return SheetSpec(
            name = "Internal Transfers",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 8
        )
    }

    // ---- Sheet 6: Account Balances ----
    private fun buildAccountBalancesSheet(
        breakdowns: List<AccountReportBreakdown>
    ): SheetSpec {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Institution", "Account Name", "Type", "Masked Account",
            "Currency", "Balance", "External Income", "External Expenses",
            "Transfers", "Source", "Last Synced", "Status", "Included in Total"
        )
        breakdowns.forEachIndexed { idx, b ->
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            rows += listOf(
                CellVal.Text(b.institutionName, txtS),
                CellVal.Text(b.accountName, txtS),
                CellVal.Text(b.accountType, txtS),
                CellVal.Text(b.maskedAccount, txtS),
                CellVal.Text(b.currency, txtS),
                if (b.currentBalance != null) CellVal.Number(b.currentBalance, curS) else CellVal.Text("Not available", txtS),
                CellVal.Number(b.externalIncome, curS),
                CellVal.Number(b.externalExpenses, curS),
                CellVal.Number(b.transferCount.toDouble(), STYLE_INTEGER),
                CellVal.Text(b.balanceSource, txtS),
                CellVal.Text(if (b.lastSyncedAt > 0L) dateFmt.format(Date(b.lastSyncedAt)) else "-", txtS),
                CellVal.Text(b.accountStatus, txtS),
                CellVal.Text(if (b.includeInTotal) "Yes" else "No", txtS)
            )
        }
        val lastDataRow = rows.size
        val totalBal = breakdowns.filter { it.includeInTotal && it.currentBalance != null }.sumOf { it.currentBalance ?: 0.0 }
        rows += listOf(
            CellVal.Text("TRACKED ACCOUNTS (${breakdowns.size})", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Number(totalBal, STYLE_TOTAL_CURRENCY),
            if (lastDataRow >= 2) CellVal.Formula("SUM(G2:G$lastDataRow)", breakdowns.sumOf { it.externalIncome }, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            if (lastDataRow >= 2) CellVal.Formula("SUM(H2:H$lastDataRow)", breakdowns.sumOf { it.externalExpenses }, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            if (lastDataRow >= 2) CellVal.Formula("SUM(I2:I$lastDataRow)", breakdowns.sumOf { it.transferCount }.toDouble(), STYLE_INTEGER)
            else CellVal.Number(0.0, STYLE_INTEGER),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL)
        )
        return SheetSpec(
            name = "Account Balances",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 13
        )
    }

    // ---- Sheet 7: Additional Records (exact 10 columns matching preview) ----
    private fun buildAdditionalRecordsSheet(
        records: List<AdditionalRecordEntity>,
        useEth: Boolean
    ): SheetSpec {
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Record ID",
            "Transaction Type",
            "Category / Reason",
            "Payer / Recipient",
            "Month",
            "Year",
            "Transaction Date",
            "Amount",
            "Bank / Wallet",
            "Notes"
        )
        val sorted = records.sortedByDescending { it.transactionDateMillis }
        sorted.forEachIndexed { idx, rec ->
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val dtS = if (z) STYLE_ZEBRA_DATE else STYLE_DATE
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            val typeLabel = if (rec.recordType == TransactionType.INCOME) "Income" else "Expense"
            val monthLabel = formatAdditionalRecordMonth(rec, useEth)
            val yearVal = if (rec.periodYear > 0) rec.periodYear.toString() else {
                if (useEth) EthiopianCalendar.fromEpochMillis(rec.transactionDateMillis).year.toString()
                else EthiopianCalendar.gregorianFromEpochMillis(rec.transactionDateMillis).year.toString()
            }
            val dateText = EthiopianCalendar.formatDateForSystem(
                epochMillis = rec.transactionDateMillis,
                useEthiopian = useEth,
                ethYear = if (rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodYear > 0) rec.periodYear else null,
                ethMonth = if (rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodMonth in 1..13) rec.periodMonth else null,
                preferAmharic = true
            )
            val linkedTag = if (rec.isLinkedToTransaction) {
                "[Linked to Tx #${rec.linkedTransactionId}]"
            } else ""
            val notesDisplay = listOf(rec.notes.trim(), linkedTag)
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .ifBlank { "-" }

            rows += listOf(
                CellVal.Text(if (rec.id > 0L) "AR-${rec.id}" else "AR-${idx + 1}", txtS),
                CellVal.Text(typeLabel, txtS),
                CellVal.Text(rec.displayReasons, txtS),
                CellVal.Text(rec.counterpartyName.ifBlank { "-" }, txtS),
                CellVal.Text(monthLabel, txtS),
                CellVal.Text(yearVal, dtS),
                CellVal.Text(dateText, dtS),
                CellVal.Number(rec.amount, curS),
                CellVal.Text(rec.displayBankOrWallet, txtS),
                CellVal.Text(notesDisplay, txtS)
            )
        }

        val lastDataRow = rows.size
        val unlinkedIncome = sorted.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.INCOME }.sumOf { it.amount }
        val unlinkedExpense = sorted.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.EXPENSE }.sumOf { it.amount }
        val linkedCount = sorted.count { it.isLinkedToTransaction }
        val allSum = sorted.sumOf { it.amount }

        val incSummaryRow = lastDataRow + 1
        rows += listOf(
            CellVal.Text("ADDITIONAL INCOME (Unlinked)", STYLE_TOTAL_LABEL),
            CellVal.Text("Income", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula(
                """SUMIFS(H2:H$lastDataRow,B2:B$lastDataRow,"Income",J2:J$lastDataRow,"<>*[Linked to Tx #*")""",
                unlinkedIncome,
                STYLE_TOTAL_CURRENCY
            ) else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("Included in Total Income", STYLE_TOTAL_LABEL)
        )
        val expSummaryRow = lastDataRow + 2
        rows += listOf(
            CellVal.Text("ADDITIONAL EXPENSES (Unlinked)", STYLE_TOTAL_LABEL),
            CellVal.Text("Expense", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula(
                """SUMIFS(H2:H$lastDataRow,B2:B$lastDataRow,"Expense",J2:J$lastDataRow,"<>*[Linked to Tx #*")""",
                unlinkedExpense,
                STYLE_TOTAL_CURRENCY
            ) else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("Included in Total Expenses", STYLE_TOTAL_LABEL)
        )
        rows += listOf(
            CellVal.Text("NET ADDITIONAL IMPACT", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Formula("H$incSummaryRow-H$expSummaryRow", unlinkedIncome - unlinkedExpense, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            CellVal.Text("$linkedCount linked record(s) excluded from totals", STYLE_TOTAL_LABEL)
        )
        rows += listOf(
            CellVal.Text("SHEET TOTAL (${sorted.size} records)", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("", STYLE_DEFAULT),
            if (lastDataRow >= 2) CellVal.Formula("SUM(H2:H$lastDataRow)", allSum, STYLE_CURRENCY) else CellVal.Number(0.0, STYLE_CURRENCY),
            CellVal.Text("", STYLE_DEFAULT),
            CellVal.Text("Audit total (includes linked records)", STYLE_DEFAULT)
        )

        return SheetSpec(
            name = "Additional Records",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 10
        )
    }

    private fun formatAdditionalRecordMonth(rec: AdditionalRecordEntity, preferEthDisplay: Boolean): String {
        val gregMonths = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        return when {
            rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodMonth in 1..13 -> {
                if (preferEthDisplay) EthiopianCalendar.monthLabelBilingual(rec.periodMonth)
                else EthiopianCalendar.monthNameEnglish(rec.periodMonth)
            }
            rec.calendarSystem == CalendarSystem.GREGORIAN && rec.periodMonth in 1..12 -> {
                gregMonths[rec.periodMonth - 1]
            }
            preferEthDisplay -> {
                val em = EthiopianCalendar.fromEpochMillis(rec.transactionDateMillis).month
                EthiopianCalendar.monthLabelBilingual(em)
            }
            else -> {
                val gm = EthiopianCalendar.gregorianFromEpochMillis(rec.transactionDateMillis).month
                gregMonths[(gm - 1).coerceIn(0, 11)]
            }
        }
    }

    private fun formatDateWithTime(tx: TransactionEntity, useEth: Boolean): String {
        val d = formatDate(tx, useEth)
        return if (tx.timeString.isNotBlank()) "$d ${tx.timeString}" else d
    }

    // ---- Sheet 5: Expense Analytics ----
    private fun buildExpenseAnalyticsSheet(
        txList: List<TransactionEntity>,
        analytics: com.example.domain.AnalyticsResult,
        chartIdx: Int
    ): SheetSpec {
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow("Expense Category", "Total Amount (ETB)", "Transactions", "Share (%)")
        val catStartRow = 2
        if (analytics.expenseByCategory.isEmpty()) {
            rows += listOf(CellVal.Text("No expenses recorded"), CellVal.Number(0.0), CellVal.Number(0.0, STYLE_INTEGER), CellVal.Number(0.0, STYLE_PERCENT))
        } else {
            analytics.expenseByCategory.forEachIndexed { i, c ->
                val z = i % 2 == 1
                rows += listOf(
                    CellVal.Text(c.name, if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT),
                    CellVal.Number(c.amount, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                    CellVal.Number(c.count.toDouble(), STYLE_INTEGER),
                    CellVal.Number(c.percentage / 100.0, STYLE_PERCENT)
                )
            }
        }
        val catEndRow = rows.size
        rows += listOf(
            CellVal.Text("Total Expense Categories", STYLE_TOTAL_LABEL),
            CellVal.Formula("SUM(B$catStartRow:B$catEndRow)", analytics.totalExpenses, STYLE_TOTAL_CURRENCY),
            CellVal.Formula("SUM(C$catStartRow:C$catEndRow)", analytics.expenseCount.toDouble(), STYLE_INTEGER),
            CellVal.Number(if (analytics.totalExpenses > 0) 1.0 else 0.0, STYLE_PERCENT)
        )

        // Subcategories section
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Expenses by Subcategory (አንዳንድ ወጪዎች & Custom)", STYLE_SECTION_TITLE))
        rows += headerRow("Subcategory", "Total Amount (ETB)", "Transactions", "Share (%)")
        analytics.expenseBySubcategory.forEachIndexed { i, s ->
            val z = i % 2 == 1
            rows += listOf(
                CellVal.Text(s.name, if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT),
                CellVal.Number(s.amount, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                CellVal.Number(s.count.toDouble(), STYLE_INTEGER),
                CellVal.Number(s.percentage / 100.0, STYLE_PERCENT)
            )
        }

        // Recipients section
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Expenses by Recipient", STYLE_SECTION_TITLE))
        rows += headerRow("Recipient", "Total Sent (ETB)", "Transfers", "Average (ETB)")
        analytics.topRecipients.forEachIndexed { i, r ->
            val z = i % 2 == 1
            val avg = if (r.count > 0) r.amount / r.count else 0.0
            rows += listOf(
                CellVal.Text(r.name, if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT),
                CellVal.Number(r.amount, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                CellVal.Number(r.count.toDouble(), STYLE_INTEGER),
                CellVal.Number(avg, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY)
            )
        }

        // Daily spending
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Daily Spending", STYLE_SECTION_TITLE))
        rows += headerRow("Day", "Daily Expense (ETB)", "Daily Income (ETB)", "Daily Net (ETB)")
        analytics.dailySeries.forEach { d ->
            rows += listOf(
                CellVal.Text(d.label),
                CellVal.Number(d.expense),
                CellVal.Number(d.income),
                CellVal.Number(d.net)
            )
        }

        // Monthly spending
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Monthly Spending", STYLE_SECTION_TITLE))
        rows += headerRow("Month", "Monthly Expense (ETB)", "Monthly Income (ETB)", "Monthly Net (ETB)")
        analytics.monthlySeries.forEach { m ->
            rows += listOf(
                CellVal.Text(m.label),
                CellVal.Number(m.expense),
                CellVal.Number(m.income),
                CellVal.Number(m.net)
            )
        }

        // Highest expenses
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Highest Individual Expenses", STYLE_SECTION_TITLE))
        rows += headerRow("Recipient", "Amount (ETB)", "Category", "Reason")
        txList.filter { it.type == TransactionType.EXPENSE }
            .sortedByDescending { it.amount }
            .take(10)
            .forEach { tx ->
                rows += listOf(
                    CellVal.Text(tx.displayCounterpartyName),
                    CellVal.Number(tx.amount),
                    CellVal.Text(DefaultFinanceCatalog.normalizeExpenseCategoryName(tx.categoryNameSnapshot).ifBlank { "Uncategorized" }),
                    CellVal.Text(tx.reasonText.ifBlank { "-" })
                )
            }

        return SheetSpec(
            name = "Expense Analytics",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 4,
            chart = ChartSpec(
                chartIndex = chartIdx,
                title = "Spending by Expense Category (ETB)",
                sheetName = "Expense Analytics",
                categoryRange = "A$catStartRow:A$catEndRow",
                valueRanges = listOf("Expenses (ETB)" to "B$catStartRow:B$catEndRow"),
                anchorCol = 5,
                anchorRow = 1
            )
        )
    }

    // ---- Sheet 6: Income Analytics ----
    private fun buildIncomeAnalyticsSheet(
        txList: List<TransactionEntity>,
        analytics: com.example.domain.AnalyticsResult
    ): SheetSpec {
        val incomes = txList.filter { it.type == TransactionType.INCOME }
        val rentalTotal = incomes.filter {
            it.isRentalRelated || it.categoryNameSnapshot == DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY
        }.sumOf { it.amount }
        val salaryTotal = incomes.filter {
            it.categoryNameSnapshot == DefaultFinanceCatalog.SALARY_INCOME_CATEGORY
        }.sumOf { it.amount }
        val otherTotal = (analytics.totalIncome - rentalTotal - salaryTotal).coerceAtLeast(0.0)

        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow("Income Category", "Total Amount (ETB)", "Transactions", "Share (%)")
        val catStart = 2
        analytics.incomeByCategory.forEachIndexed { i, c ->
            val z = i % 2 == 1
            rows += listOf(
                CellVal.Text(c.name, if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT),
                CellVal.Number(c.amount, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                CellVal.Number(c.count.toDouble(), STYLE_INTEGER),
                CellVal.Number(c.percentage / 100.0, STYLE_PERCENT)
            )
        }
        val catEnd = max(catStart, rows.size)
        rows += listOf(
            CellVal.Text("Total Income", STYLE_TOTAL_LABEL),
            if (analytics.incomeByCategory.isNotEmpty()) CellVal.Formula("SUM(B$catStart:B$catEnd)", analytics.totalIncome, STYLE_TOTAL_CURRENCY)
            else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Number(analytics.incomeCount.toDouble(), STYLE_INTEGER),
            CellVal.Number(if (analytics.totalIncome > 0) 1.0 else 0.0, STYLE_PERCENT)
        )

        rows.add(emptyList())
        rows += listOf(CellVal.Text("Income Source Summary", STYLE_SECTION_TITLE))
        rows += headerRow("Stream", "Total (ETB)", "Share (%)", "Notes")
        rows += listOf(CellVal.Text("Rental Income (የቤት ኪራይ)"), CellVal.Number(rentalTotal), CellVal.Number(if (analytics.totalIncome > 0) rentalTotal / analytics.totalIncome else 0.0, STYLE_PERCENT), CellVal.Text("Tenant rent collections"))
        rows += listOf(CellVal.Text("Salary Income (ደመወዝ)", STYLE_ZEBRA_TEXT), CellVal.Number(salaryTotal, STYLE_ZEBRA_CURRENCY), CellVal.Number(if (analytics.totalIncome > 0) salaryTotal / analytics.totalIncome else 0.0, STYLE_PERCENT), CellVal.Text("Payroll deposits", STYLE_ZEBRA_TEXT))
        rows += listOf(CellVal.Text("Other Income Sources"), CellVal.Number(otherTotal), CellVal.Number(if (analytics.totalIncome > 0) otherTotal / analytics.totalIncome else 0.0, STYLE_PERCENT), CellVal.Text("የደሴው ቤት & other credits"))

        rows.add(emptyList())
        rows += listOf(CellVal.Text("Income by Sender", STYLE_SECTION_TITLE))
        rows += headerRow("Sender", "Total Received (ETB)", "Transfers", "Average (ETB)")
        analytics.topSenders.forEach { s ->
            rows += listOf(
                CellVal.Text(s.name),
                CellVal.Number(s.amount),
                CellVal.Number(s.count.toDouble(), STYLE_INTEGER),
                CellVal.Number(if (s.count > 0) s.amount / s.count else 0.0)
            )
        }

        rows.add(emptyList())
        rows += listOf(CellVal.Text("Monthly Income Breakdown", STYLE_SECTION_TITLE))
        rows += headerRow("Month", "Monthly Income (ETB)", "Monthly Expenses (ETB)", "Net Cash Flow (ETB)")
        analytics.monthlySeries.forEach { m ->
            rows += listOf(
                CellVal.Text(m.label),
                CellVal.Number(m.income),
                CellVal.Number(m.expense),
                CellVal.Number(m.net)
            )
        }

        return SheetSpec(name = "Income Analytics", rows = rows, freezeHeaderRow = true, autoFilterColCount = 4)
    }

    // ---- Sheet 7: Rental Management ----
    private fun buildRentalManagementSheet(
        tenants: List<TenantEntity>,
        payments: List<RentalPaymentEntity>,
        useEth: Boolean
    ): SheetSpec {
        val tenantById = tenants.associateBy { it.id }
        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow(
            "Tenant Name", "Phone / Unit", "Period (Month/Year)",
            "Expected Rent", "Actual Payment", "Payment Date",
            "Outstanding Rent", "Status"
        )
        payments.forEachIndexed { idx, p ->
            val t = tenantById[p.tenantId]
            val z = idx % 2 == 1
            val txtS = if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT
            val curS = if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
            val rowNum = idx + 2
            val outstanding = (p.expectedAmount - p.paidAmount).coerceAtLeast(0.0)
            val periodText = if (useEth) {
                "${EthiopianCalendar.monthNameAmharic(p.ethiopianMonth)} ${p.ethiopianYear}"
            } else {
                val g = EthiopianCalendar.ethiopicToGregorian(p.ethiopianYear, p.ethiopianMonth, 1)
                "${g.year}-${String.format(Locale.US, "%02d", g.month)} (${EthiopianCalendar.monthNameEnglish(p.ethiopianMonth)})"
            }
            rows += listOf(
                CellVal.Text(t?.name ?: "Tenant #${p.tenantId}", txtS),
                CellVal.Text(listOfNotNull(t?.phoneNumber?.takeIf { it.isNotBlank() }, t?.unitLabel?.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "-" }, txtS),
                CellVal.Text(periodText, txtS),
                CellVal.Number(p.expectedAmount, curS),
                CellVal.Number(p.paidAmount, curS),
                CellVal.Text(p.paymentDateText.ifBlank { "-" }, txtS),
                CellVal.Formula("MAX(0,D$rowNum-E$rowNum)", outstanding, curS),
                CellVal.Text(p.status, txtS)
            )
        }
        val lastDataRow = rows.size
        val sumExpected = payments.sumOf { it.expectedAmount }
        val sumPaid = payments.sumOf { it.paidAmount }
        val sumOutstanding = payments.sumOf { (it.expectedAmount - it.paidAmount).coerceAtLeast(0.0) }
        rows += listOf(
            CellVal.Text("RENTAL TOTALS", STYLE_TOTAL_LABEL),
            CellVal.Text("${tenants.size} tenants", STYLE_TOTAL_LABEL),
            CellVal.Text("${payments.size} records", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(D2:D$lastDataRow)", sumExpected, STYLE_TOTAL_CURRENCY) else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            if (lastDataRow >= 2) CellVal.Formula("SUM(E2:E$lastDataRow)", sumPaid, STYLE_TOTAL_CURRENCY) else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL),
            if (lastDataRow >= 2) CellVal.Formula("SUM(G2:G$lastDataRow)", sumOutstanding, STYLE_TOTAL_CURRENCY) else CellVal.Number(0.0, STYLE_TOTAL_CURRENCY),
            CellVal.Text("", STYLE_TOTAL_LABEL)
        )

        val condRules = if (lastDataRow >= 2) {
            listOf(ConditionalRuleSpec("G2:G$lastDataRow", "greaterThan", "0", dxfId = 0))
        } else emptyList()

        return SheetSpec(
            name = "Rental Management",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 8,
            conditionalRules = condRules
        )
    }

    // ---- Sheet 8: Annual Summary ----
    private fun buildAnnualSummarySheet(
        txList: List<TransactionEntity>,
        useEth: Boolean,
        chartIdx: Int
    ): SheetSpec {
        val byYear = txList.groupBy { tx ->
            if (useEth) {
                if (tx.ethiopianYear > 0) tx.ethiopianYear else EthiopianCalendar.fromEpochMillis(tx.timestampEpochMillis).year
            } else {
                EthiopianCalendar.gregorianFromEpochMillis(tx.timestampEpochMillis).year
            }
        }.toSortedMap()

        val rows = mutableListOf<List<CellVal>>()
        rows += headerRow("Year", "Annual Income (ETB)", "Annual Expenses (ETB)", "Annual Net Cash Flow (ETB)", "Transactions")
        val yearStart = 2
        if (byYear.isEmpty()) {
            val curYear = if (useEth) EthiopianCalendar.todayEthiopic().year else EthiopianCalendar.todayGregorian().year
            rows += listOf(CellVal.Text(curYear.toString()), CellVal.Number(0.0), CellVal.Number(0.0), CellVal.Formula("B2-C2", 0.0), CellVal.Number(0.0, STYLE_INTEGER))
        } else {
            byYear.entries.forEachIndexed { idx, (yr, list) ->
                val inc = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                val exp = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                val rowNum = idx + 2
                val z = idx % 2 == 1
                rows += listOf(
                    CellVal.Text(if (useEth) "$yr ዓ.ም" else yr.toString(), if (z) STYLE_ZEBRA_TEXT else STYLE_DEFAULT),
                    CellVal.Number(inc, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                    CellVal.Number(exp, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                    CellVal.Formula("B$rowNum-C$rowNum", inc - exp, if (z) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY),
                    CellVal.Number(list.size.toDouble(), STYLE_INTEGER)
                )
            }
        }
        val yearEnd = rows.size
        rows += listOf(
            CellVal.Text("ALL YEARS TOTAL", STYLE_TOTAL_LABEL),
            CellVal.Formula("SUM(B$yearStart:B$yearEnd)", txList.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }, STYLE_TOTAL_CURRENCY),
            CellVal.Formula("SUM(C$yearStart:C$yearEnd)", txList.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }, STYLE_TOTAL_CURRENCY),
            CellVal.Formula("SUM(D$yearStart:D$yearEnd)", txList.filter { it.type == TransactionType.INCOME }.sumOf { it.amount } - txList.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }, STYLE_TOTAL_CURRENCY),
            CellVal.Formula("SUM(E$yearStart:E$yearEnd)", txList.size.toDouble(), STYLE_INTEGER)
        )

        // Monthly Income & Expense Breakdown across latest year
        val latestYear = byYear.keys.lastOrNull()
            ?: if (useEth) EthiopianCalendar.todayEthiopic().year else EthiopianCalendar.todayGregorian().year
        rows.add(emptyList())
        rows += listOf(CellVal.Text("Monthly Breakdown ($latestYear)", STYLE_SECTION_TITLE))
        rows += headerRow("Month", "Monthly Income (ETB)", "Monthly Expenses (ETB)", "Monthly Net (ETB)", "Tx Count")
        val maxMonth = if (useEth) 13 else 12
        val latestTx = byYear[latestYear].orEmpty()
        for (m in 1..maxMonth) {
            val monthTx = latestTx.filter { tx ->
                if (useEth) {
                    val em = if (tx.ethiopianMonth in 1..13) tx.ethiopianMonth else EthiopianCalendar.fromEpochMillis(tx.timestampEpochMillis).month
                    em == m
                } else {
                    EthiopianCalendar.gregorianFromEpochMillis(tx.timestampEpochMillis).month == m
                }
            }
            val inc = monthTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
            val exp = monthTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
            val rowNum = rows.size + 1
            val label = if (useEth) EthiopianCalendar.monthLabelBilingual(m) else listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December"
            )[m - 1]
            rows += listOf(
                CellVal.Text(label),
                CellVal.Number(inc),
                CellVal.Number(exp),
                CellVal.Formula("B$rowNum-C$rowNum", inc - exp),
                CellVal.Number(monthTx.size.toDouble(), STYLE_INTEGER)
            )
        }

        return SheetSpec(
            name = "Annual Summary",
            rows = rows,
            freezeHeaderRow = true,
            autoFilterColCount = 5,
            chart = ChartSpec(
                chartIndex = chartIdx,
                title = "Annual Financial Comparison (ETB)",
                sheetName = "Annual Summary",
                categoryRange = "A$yearStart:A$yearEnd",
                valueRanges = listOf(
                    "Income" to "B$yearStart:B$yearEnd",
                    "Expenses" to "C$yearStart:C$yearEnd"
                ),
                anchorCol = 6,
                anchorRow = 1
            )
        )
    }

    private fun headerRow(vararg titles: String): List<CellVal> =
        titles.map { CellVal.Text(it, STYLE_HEADER) }

    private fun formatDate(tx: TransactionEntity, useEth: Boolean): String {
        return EthiopianCalendar.formatDateForSystem(
            epochMillis = tx.timestampEpochMillis,
            useEthiopian = useEth,
            ethYear = tx.ethiopianYear.takeIf { it > 0 },
            ethMonth = tx.ethiopianMonth.takeIf { it in 1..13 },
            ethDay = tx.ethiopianDay.takeIf { it in 1..30 },
            preferAmharic = true
        )
    }

    // ---- Low-Level OOXML ZIP Serialization ----

    private fun writeXlsxArchive(outputStream: OutputStream, sheets: List<SheetSpec>) {
        val charts = sheets.mapNotNull { it.chart }
        ZipOutputStream(outputStream).use { zip ->
            writeZipText(zip, "[Content_Types].xml", buildContentTypesXml(sheets, charts))
            writeZipText(zip, "_rels/.rels", buildRootRelsXml())
            writeZipText(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
            writeZipText(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets))
            writeZipText(zip, "xl/styles.xml", buildStylesXml())

            sheets.forEachIndexed { idx, sheet ->
                val sheetNum = idx + 1
                writeZipText(zip, "xl/worksheets/sheet$sheetNum.xml", buildSheetXml(sheet))
                val chart = sheet.chart
                if (chart != null) {
                    writeZipText(
                        zip,
                        "xl/worksheets/_rels/sheet$sheetNum.xml.rels",
                        buildSheetDrawingRelXml(chart.chartIndex)
                    )
                    writeZipText(
                        zip,
                        "xl/drawings/drawing${chart.chartIndex}.xml",
                        buildDrawingXml(chart)
                    )
                    writeZipText(
                        zip,
                        "xl/drawings/_rels/drawing${chart.chartIndex}.xml.rels",
                        buildDrawingChartRelXml(chart.chartIndex)
                    )
                    writeZipText(
                        zip,
                        "xl/charts/chart${chart.chartIndex}.xml",
                        buildChartXml(chart)
                    )
                }
            }
        }
    }

    private fun writeZipText(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(sheets: List<SheetSpec>, charts: List<ChartSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        sheets.indices.forEach { i ->
            append("""<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        charts.forEach { c ->
            append("""<Override PartName="/xl/drawings/drawing${c.chartIndex}.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
            append("""<Override PartName="/xl/charts/chart${c.chartIndex}.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>""")
        }
        append("</Types>")
    }

    private fun buildRootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { i, sheet ->
            val safeName = xmlEscape(sheet.name.take(31))
            append("""<sheet name="$safeName" sheetId="${i + 1}" r:id="rId${i + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun buildWorkbookRelsXml(sheets: List<SheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sheets.indices.forEach { i ->
            append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>""")
        }
        append("""<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="3">
    <numFmt numFmtId="164" formatCode="#,##0.00&quot; ETB&quot;"/>
    <numFmt numFmtId="165" formatCode="#,##0"/>
    <numFmt numFmtId="166" formatCode="0.0%"/>
  </numFmts>
  <fonts count="4">
    <font><sz val="11"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF0B1C36"/><name val="Calibri"/></font>
    <font><b/><sz val="12"/><color rgb="FF1D4ED8"/><name val="Calibri"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F294D"/><bgColor indexed="64"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/><bgColor indexed="64"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFDBEAFE"/><bgColor indexed="64"/></patternFill></fill>
  </fills>
  <borders count="3">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFE2E8F0"/></left>
      <right style="thin"><color rgb="FFE2E8F0"/></right>
      <top style="thin"><color rgb="FFE2E8F0"/></top>
      <bottom style="thin"><color rgb="FFE2E8F0"/></bottom>
    </border>
    <border>
      <top style="medium"><color rgb="FF1D4ED8"/></top>
      <bottom style="double"><color rgb="FF0F294D"/></bottom>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="12">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFill="1" applyBorder="1"/>
    <xf numFmtId="164" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="0" fontId="2" fillId="4" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="164" fontId="2" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right"/></xf>
  </cellXfs>
  <dxfs count="2">
    <dxf><font><b/><color rgb="FFB91C1C"/></font><fill><patternFill patternType="solid"><bgColor rgb="FFFEE2E2"/></patternFill></fill></dxf>
    <dxf><font><b/><color rgb="FF047857"/></font><fill><patternFill patternType="solid"><bgColor rgb="FFD1FAE5"/></patternFill></fill></dxf>
  </dxfs>
</styleSheet>"""

    private fun buildSheetXml(sheet: SheetSpec): String = buildString {
        val maxCols = sheet.rows.maxOfOrNull { it.size } ?: 1
        val colWidths = DoubleArray(maxCols) { 12.0 }
        sheet.rows.forEach { row ->
            row.forEachIndexed { colIdx, cell ->
                val len = when (cell) {
                    is CellVal.Text -> cell.value.length + 4
                    is CellVal.Number -> 18
                    is CellVal.Formula -> 20
                }
                colWidths[colIdx] = min(44.0, max(colWidths[colIdx], len.toDouble()))
            }
        }

        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")

        // Frozen header row
        append("<sheetViews><sheetView workbookViewId=\"0\">")
        if (sheet.freezeHeaderRow) {
            append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
        }
        append("</sheetView></sheetViews>")

        // Auto column widths
        append("<cols>")
        for (c in 0 until maxCols) {
            val w = String.format(Locale.US, "%.1f", colWidths[c])
            append("""<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"/>""")
        }
        append("</cols>")

        // Sheet data
        append("<sheetData>")
        sheet.rows.forEachIndexed { rowIdx, row ->
            val rNum = rowIdx + 1
            if (row.isEmpty()) {
                append("""<row r="$rNum"/>""")
            } else {
                val heightAttr = if (rowIdx == 0) """ ht="24" customHeight="1"""" else ""
                append("""<row r="$rNum"$heightAttr>""")
                row.forEachIndexed { colIdx, cell ->
                    val ref = "${colLetter(colIdx)}$rNum"
                    when (cell) {
                        is CellVal.Text -> {
                            append("""<c r="$ref" s="${cell.style}" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(cell.value)}</t></is></c>""")
                        }
                        is CellVal.Number -> {
                            append("""<c r="$ref" s="${cell.style}"><v>${formatNum(cell.value)}</v></c>""")
                        }
                        is CellVal.Formula -> {
                            append("""<c r="$ref" s="${cell.style}"><f>${xmlEscape(cell.formula)}</f><v>${formatNum(cell.cachedValue)}</v></c>""")
                        }
                    }
                }
                append("</row>")
            }
        }
        append("</sheetData>")

        // AutoFilter
        if (sheet.autoFilterColCount > 0 && sheet.rows.size >= 2) {
            val lastCol = colLetter(sheet.autoFilterColCount - 1)
            append("""<autoFilter ref="A1:$lastCol${sheet.rows.size}"/>""")
        }

        // Conditional Formatting
        sheet.conditionalRules.forEachIndexed { idx, rule ->
            append("""<conditionalFormatting sqref="${rule.sqref}">""")
            append("""<cfRule type="cellIs" dxfId="${rule.dxfId}" priority="${idx + 1}" operator="${rule.operator}"><formula>${rule.formulaValue}</formula></cfRule>""")
            append("</conditionalFormatting>")
        }

        // Drawing reference for embedded Excel Chart
        if (sheet.chart != null) {
            append("""<drawing r:id="rId1"/>""")
        }

        append("</worksheet>")
    }

    private fun buildSheetDrawingRelXml(chartIndex: Int): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing$chartIndex.xml"/>
</Relationships>"""

    private fun buildDrawingChartRelXml(chartIndex: Int): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart$chartIndex.xml"/>
</Relationships>"""

    private fun buildDrawingXml(chart: ChartSpec): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
          xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <xdr:twoCellAnchor>
    <xdr:from><xdr:col>${chart.anchorCol}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${chart.anchorRow}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>
    <xdr:to><xdr:col>${chart.anchorCol + 7}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${chart.anchorRow + 15}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
    <xdr:graphicFrame macro="">
      <xdr:nvGraphicFramePr>
        <xdr:cNvPr id="${chart.chartIndex + 1}" name="Chart ${chart.chartIndex}"/>
        <xdr:cNvGraphicFramePr/>
      </xdr:nvGraphicFramePr>
      <xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm>
      <a:graphic>
        <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart">
          <c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId1"/>
        </a:graphicData>
      </a:graphic>
    </xdr:graphicFrame>
    <xdr:clientData/>
  </xdr:twoCellAnchor>
</xdr:wsDr>"""

    private fun buildChartXml(chart: ChartSpec): String = buildString {
        val escapedSheet = "'${xmlEscape(chart.sheetName)}'"
        val palette = listOf("2563EB", "0EA5E9", "10B981", "F59E0B")
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">""")
        append("<c:chart>")
        append("""<c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="1200" b="1"/><a:t>${xmlEscape(chart.title)}</a:t></a:r></a:p></c:rich></c:tx><c:overlay val="0"/></c:title>""")
        append("<c:plotArea><c:layout/><c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/>")
        chart.valueRanges.forEachIndexed { idx, (seriesLabel, range) ->
            val colorHex = palette[idx % palette.size]
            append("<c:ser>")
            append("""<c:idx val="$idx"/><c:order val="$idx"/>""")
            append("""<c:tx><c:v>${xmlEscape(seriesLabel)}</c:v></c:tx>""")
            append("""<c:spPr><a:solidFill><a:srgbClr val="$colorHex"/></a:solidFill></c:spPr>""")
            append("""<c:cat><c:strRef><c:f>$escapedSheet!${chart.categoryRange}</c:f></c:strRef></c:cat>""")
            append("""<c:val><c:numRef><c:f>$escapedSheet!$range</c:f></c:numRef></c:val>""")
            append("</c:ser>")
        }
        append("""<c:axId val="100"/><c:axId val="200"/></c:barChart>""")
        append("""<c:catAx><c:axId val="100"/><c:scaling><c:orientation val="minMax"/></c:scaling><c:delete val="0"/><c:axPos val="b"/><c:crossAx val="200"/></c:catAx>""")
        append("""<c:valAx><c:axId val="200"/><c:scaling><c:orientation val="minMax"/></c:scaling><c:delete val="0"/><c:axPos val="l"/><c:majorGridlines/><c:crossAx val="100"/></c:valAx>""")
        append("</c:plotArea><c:legend><c:legendPos val=\"b\"/></c:legend></c:chart></c:chartSpace>")
    }

    private fun colLetter(colIndexZeroBased: Int): String {
        var n = colIndexZeroBased + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun formatNum(value: Double): String =
        if (value.isNaN() || value.isInfinite()) "0" else String.format(Locale.US, "%.2f", value)

    private fun xmlEscape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') append(ch)
            }
        }
    }
}
