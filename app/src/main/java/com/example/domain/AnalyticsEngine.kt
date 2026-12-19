package com.example.domain

import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class AnalyticsPeriod(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_3_DAYS("Last 3 Days"),
    LAST_7_DAYS("Last 7 Days"),
    LAST_30_DAYS("Last 30 Days"),
    THIS_WEEK("This Week"),
    PREVIOUS_WEEK("Previous Week"),
    THIS_MONTH("This Month"),
    PREVIOUS_MONTH("Previous Month"),
    LAST_3_MONTHS("Last 3 Months"),
    QUARTERLY("Quarterly"),
    THIS_YEAR("This Year"),
    PREVIOUS_YEAR("Previous Year"),
    ALL_TIME("All Time"),
    CUSTOM("Custom Range")
}

data class DateRangeMillis(
    val startMillis: Long,
    val endMillis: Long,
    val label: String
)

data class AnalyticsFilter(
    val period: AnalyticsPeriod = AnalyticsPeriod.THIS_MONTH,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val typeFilter: String? = null, // null = All, INCOME, EXPENSE
    val expenseCategoryName: String? = null,
    val incomeCategoryName: String? = null,
    val recipientQuery: String? = null,
    val senderQuery: String? = null,
    val rentalOnly: Boolean = false,
    val statusFilter: String? = null, // null = All non-failed, CONFIRMED, PENDING_REASON
    val accountIdFilter: Long? = null,
    val institutionIdFilter: String? = null,
    val excludeInternalTransfers: Boolean = true
)

data class CategoryBreakdown(
    val name: String,
    val amount: Double,
    val count: Int,
    val percentage: Double,
    val transactions: List<TransactionEntity> = emptyList()
)

data class CounterpartyBreakdown(
    val name: String,
    val amount: Double,
    val count: Int
)

data class TimeSeriesPoint(
    val label: String,
    val income: Double,
    val expense: Double,
    val net: Double,
    val transactions: List<TransactionEntity> = emptyList()
)

data class BalanceHistoryPoint(
    val timestampMillis: Long,
    val dateLabel: String,
    val timeLabel: String,
    val balance: Double,
    val institutionId: String,
    val institutionName: String,
    val currency: String,
    val transaction: TransactionEntity
)

data class AnalyticsResult(
    val range: DateRangeMillis,
    val filteredTransactions: List<TransactionEntity>,
    val totalIncome: Double,
    val totalExpenses: Double,
    val netCashFlow: Double,
    val transactionCount: Int,
    val incomeCount: Int,
    val expenseCount: Int,
    val averageExpense: Double,
    val averageIncome: Double,
    val highestExpense: TransactionEntity?,
    val highestIncome: TransactionEntity?,
    val mostFrequentExpenseCategory: CategoryBreakdown?,
    val mostFrequentRecipient: CounterpartyBreakdown?,
    val expenseByCategory: List<CategoryBreakdown>,
    val expenseBySubcategory: List<CategoryBreakdown>,
    val incomeByCategory: List<CategoryBreakdown>,
    val topRecipients: List<CounterpartyBreakdown>,
    val topSenders: List<CounterpartyBreakdown>,
    val dailySeries: List<TimeSeriesPoint>,
    val monthlySeries: List<TimeSeriesPoint>,
    val savingsTrend: List<Pair<String, Double>>,
    val balanceHistory: List<BalanceHistoryPoint> = emptyList(),
    val transferRouteBreakdown: List<CounterpartyBreakdown> = emptyList()
)

data class PeriodComparison(
    val primary: AnalyticsResult,
    val secondary: AnalyticsResult,
    val incomeDelta: Double,
    val incomeChangePercent: Double?,
    val expenseDelta: Double,
    val expenseChangePercent: Double?,
    val netCashFlowDelta: Double
)

object AnalyticsEngine {

    fun resolveRange(
        period: AnalyticsPeriod,
        calendarSystem: String = CalendarSystem.ETHIOPIAN,
        nowMillis: Long = System.currentTimeMillis(),
        customStartMillis: Long? = null,
        customEndMillis: Long? = null
    ): DateRangeMillis {
        if (period == AnalyticsPeriod.ALL_TIME) {
            return DateRangeMillis(0L, Long.MAX_VALUE / 2, "All Time")
        }
        if (period == AnalyticsPeriod.CUSTOM && customStartMillis != null && customEndMillis != null) {
            val s = minOf(customStartMillis, customEndMillis)
            val e = maxOf(customStartMillis, customEndMillis)
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return DateRangeMillis(s, endOfDay(e), "${fmt.format(Date(s))} to ${fmt.format(Date(e))}")
        }

        val todayStart = startOfDay(nowMillis)
        val todayEnd = endOfDay(nowMillis)
        val dayMs = 86_400_000L

        return when (period) {
            AnalyticsPeriod.TODAY -> DateRangeMillis(todayStart, todayEnd, "Today")
            AnalyticsPeriod.YESTERDAY -> DateRangeMillis(todayStart - dayMs, todayStart - 1L, "Yesterday")
            AnalyticsPeriod.LAST_3_DAYS -> DateRangeMillis(todayStart - 2 * dayMs, todayEnd, "Last 3 Days")
            AnalyticsPeriod.LAST_7_DAYS -> DateRangeMillis(todayStart - 6 * dayMs, todayEnd, "Last 7 Days")
            AnalyticsPeriod.LAST_30_DAYS -> DateRangeMillis(todayStart - 29 * dayMs, todayEnd, "Last 30 Days")
            AnalyticsPeriod.THIS_WEEK -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = todayStart
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                }
                val start = if (cal.timeInMillis > todayStart) cal.timeInMillis - 7 * dayMs else cal.timeInMillis
                DateRangeMillis(startOfDay(start), todayEnd, "This Week")
            }
            AnalyticsPeriod.PREVIOUS_WEEK -> {
                val thisWeek = resolveRange(AnalyticsPeriod.THIS_WEEK, calendarSystem, nowMillis)
                DateRangeMillis(thisWeek.startMillis - 7 * dayMs, thisWeek.startMillis - 1L, "Previous Week")
            }
            AnalyticsPeriod.THIS_MONTH -> {
                if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    val eth = EthiopianCalendar.fromEpochMillis(nowMillis)
                    val s = EthiopianCalendar.ethiopicToEpochMillis(eth.year, eth.month, 1, 0, 0)
                    val days = EthiopianCalendar.daysInEthiopicMonth(eth.year, eth.month)
                    val e = endOfDay(EthiopianCalendar.ethiopicToEpochMillis(eth.year, eth.month, days, 12, 0))
                    DateRangeMillis(s, e, "${EthiopianCalendar.monthNameAmharic(eth.month)} ${eth.year}")
                } else {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    val start = startOfDay(cal.timeInMillis)
                    cal.add(Calendar.MONTH, 1)
                    DateRangeMillis(start, startOfDay(cal.timeInMillis) - 1L, "This Month")
                }
            }
            AnalyticsPeriod.PREVIOUS_MONTH -> {
                if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    val eth = EthiopianCalendar.fromEpochMillis(nowMillis)
                    val prevMonth = if (eth.month == 1) 12 else eth.month - 1
                    val prevYear = if (eth.month == 1) eth.year - 1 else eth.year
                    val s = EthiopianCalendar.ethiopicToEpochMillis(prevYear, prevMonth, 1, 0, 0)
                    val days = EthiopianCalendar.daysInEthiopicMonth(prevYear, prevMonth)
                    val e = endOfDay(EthiopianCalendar.ethiopicToEpochMillis(prevYear, prevMonth, days, 12, 0))
                    DateRangeMillis(s, e, "${EthiopianCalendar.monthNameAmharic(prevMonth)} $prevYear")
                } else {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        set(Calendar.DAY_OF_MONTH, 1)
                        add(Calendar.MONTH, -1)
                    }
                    val start = startOfDay(cal.timeInMillis)
                    cal.add(Calendar.MONTH, 1)
                    DateRangeMillis(start, startOfDay(cal.timeInMillis) - 1L, "Previous Month")
                }
            }
            AnalyticsPeriod.LAST_3_MONTHS -> DateRangeMillis(todayStart - 89 * dayMs, todayEnd, "Last 3 Months")
            AnalyticsPeriod.QUARTERLY -> {
                val cal = Calendar.getInstance().apply { timeInMillis = todayStart }
                val qStartMonth = (cal.get(Calendar.MONTH) / 3) * 3
                cal.set(Calendar.MONTH, qStartMonth)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                DateRangeMillis(startOfDay(cal.timeInMillis), todayEnd, "Q${qStartMonth / 3 + 1} ${cal.get(Calendar.YEAR)}")
            }
            AnalyticsPeriod.THIS_YEAR -> {
                if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    val eth = EthiopianCalendar.fromEpochMillis(nowMillis)
                    val s = EthiopianCalendar.ethiopicToEpochMillis(eth.year, 1, 1, 0, 0)
                    val pagumeDays = EthiopianCalendar.daysInEthiopicMonth(eth.year, 13)
                    val e = endOfDay(EthiopianCalendar.ethiopicToEpochMillis(eth.year, 13, pagumeDays, 12, 0))
                    DateRangeMillis(s, e, "${eth.year} ዓ.ም")
                } else {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        set(Calendar.MONTH, Calendar.JANUARY)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    val start = startOfDay(cal.timeInMillis)
                    cal.add(Calendar.YEAR, 1)
                    DateRangeMillis(start, startOfDay(cal.timeInMillis) - 1L, "${cal.get(Calendar.YEAR) - 1}")
                }
            }
            AnalyticsPeriod.PREVIOUS_YEAR -> {
                if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    val ethYear = EthiopianCalendar.fromEpochMillis(nowMillis).year - 1
                    val s = EthiopianCalendar.ethiopicToEpochMillis(ethYear, 1, 1, 0, 0)
                    val pagumeDays = EthiopianCalendar.daysInEthiopicMonth(ethYear, 13)
                    val e = endOfDay(EthiopianCalendar.ethiopicToEpochMillis(ethYear, 13, pagumeDays, 12, 0))
                    DateRangeMillis(s, e, "$ethYear ዓ.ም")
                } else {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        add(Calendar.YEAR, -1)
                        set(Calendar.MONTH, Calendar.JANUARY)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    val start = startOfDay(cal.timeInMillis)
                    val yr = cal.get(Calendar.YEAR)
                    cal.add(Calendar.YEAR, 1)
                    DateRangeMillis(start, startOfDay(cal.timeInMillis) - 1L, "$yr")
                }
            }
            AnalyticsPeriod.ALL_TIME, AnalyticsPeriod.CUSTOM ->
                DateRangeMillis(0L, Long.MAX_VALUE / 2, "All Time")
        }
    }

    fun analyze(
        allTransactions: List<TransactionEntity>,
        filter: AnalyticsFilter,
        calendarSystem: String = CalendarSystem.ETHIOPIAN,
        nowMillis: Long = System.currentTimeMillis(),
        accounts: List<AccountEntity> = emptyList()
    ): AnalyticsResult {
        val range = resolveRange(
            period = filter.period,
            calendarSystem = calendarSystem,
            nowMillis = nowMillis,
            customStartMillis = filter.customStartMillis,
            customEndMillis = filter.customEndMillis
        )

        val filtered = allTransactions.filter { tx ->
            if (tx.status == TransactionStatus.FAILED) return@filter false
            if (filter.excludeInternalTransfers && tx.isInternalTransfer) return@filter false
            if (tx.timestampEpochMillis < range.startMillis || tx.timestampEpochMillis > range.endMillis) {
                return@filter false
            }
            if (filter.accountIdFilter != null && tx.accountId != filter.accountIdFilter) return@filter false
            if (!filter.institutionIdFilter.isNullOrBlank() &&
                !tx.institutionId.equals(filter.institutionIdFilter, ignoreCase = true)
            ) {
                return@filter false
            }
            if (filter.typeFilter != null && tx.type != filter.typeFilter) return@filter false
            if (filter.statusFilter != null && tx.status != filter.statusFilter) return@filter false
            if (filter.rentalOnly && !tx.isRentalRelated && tx.categoryNameSnapshot != DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY) {
                return@filter false
            }
            if (!filter.expenseCategoryName.isNullOrBlank()) {
                val normalized = DefaultFinanceCatalog.normalizeExpenseCategoryName(tx.categoryNameSnapshot)
                if (tx.type != TransactionType.EXPENSE || normalized != filter.expenseCategoryName) {
                    return@filter false
                }
            }
            if (!filter.incomeCategoryName.isNullOrBlank()) {
                if (tx.type != TransactionType.INCOME || tx.categoryNameSnapshot != filter.incomeCategoryName) {
                    return@filter false
                }
            }
            if (!filter.recipientQuery.isNullOrBlank()) {
                if (tx.type != TransactionType.EXPENSE || !tx.counterpartyName.contains(filter.recipientQuery, ignoreCase = true)) {
                    return@filter false
                }
            }
            if (!filter.senderQuery.isNullOrBlank()) {
                if (tx.type != TransactionType.INCOME || !tx.counterpartyName.contains(filter.senderQuery, ignoreCase = true)) {
                    return@filter false
                }
            }
            true
        }

        val incomes = filtered.filter { it.type == TransactionType.INCOME }
        val expenses = filtered.filter { it.type == TransactionType.EXPENSE }

        val totalIncome = incomes.sumOf { it.amount }
        val totalExpenses = expenses.sumOf { it.amount }
        val netCashFlow = totalIncome - totalExpenses

        val avgExpense = if (expenses.isNotEmpty()) totalExpenses / expenses.size else 0.0
        val avgIncome = if (incomes.isNotEmpty()) totalIncome / incomes.size else 0.0

        val highestExpense = expenses.maxByOrNull { it.amount }
        val highestIncome = incomes.maxByOrNull { it.amount }

        val expenseByCategory = expenses
            .groupBy {
                val raw = it.categoryNameSnapshot.ifBlank { "Uncategorized" }
                DefaultFinanceCatalog.normalizeExpenseCategoryName(raw)
            }
            .map { (name, list) ->
                val sum = list.sumOf { it.amount }
                CategoryBreakdown(
                    name = name,
                    amount = sum,
                    count = list.size,
                    percentage = if (totalExpenses > 0.0) (sum / totalExpenses) * 100.0 else 0.0,
                    transactions = list
                )
            }
            .sortedByDescending { it.amount }

        val expenseBySubcategory = expenses
            .filter { it.subcategoryNameSnapshot.isNotBlank() }
            .groupBy { it.subcategoryNameSnapshot }
            .map { (name, list) ->
                val sum = list.sumOf { it.amount }
                CategoryBreakdown(
                    name = name,
                    amount = sum,
                    count = list.size,
                    percentage = if (totalExpenses > 0.0) (sum / totalExpenses) * 100.0 else 0.0,
                    transactions = list
                )
            }
            .sortedByDescending { it.amount }

        val incomeByCategory = incomes
            .groupBy { it.categoryNameSnapshot.ifBlank { "Other Income" } }
            .map { (name, list) ->
                val sum = list.sumOf { it.amount }
                CategoryBreakdown(
                    name = name,
                    amount = sum,
                    count = list.size,
                    percentage = if (totalIncome > 0.0) (sum / totalIncome) * 100.0 else 0.0,
                    transactions = list
                )
            }
            .sortedByDescending { it.amount }

        val topRecipients = expenses
            .groupBy { InternalTransferEngine.resolveCounterpartyLabel(it) }
            .map { (name, list) ->
                CounterpartyBreakdown(name = name, amount = list.sumOf { it.amount }, count = list.size)
            }
            .sortedByDescending { it.amount }

        val topSenders = incomes
            .groupBy { InternalTransferEngine.resolveCounterpartyLabel(it) }
            .map { (name, list) ->
                CounterpartyBreakdown(name = name, amount = list.sumOf { it.amount }, count = list.size)
            }
            .sortedByDescending { it.amount }

        val mostFrequentExpenseCategory = expenseByCategory.maxByOrNull { it.count }
        val mostFrequentRecipient = topRecipients.maxByOrNull { it.count }

        // Daily time series (last 14 active days)
        val dayFmt = SimpleDateFormat("MM/dd", Locale.US)
        val dailySeries = filtered
            .groupBy { startOfDay(it.timestampEpochMillis) }
            .entries
            .sortedBy { it.key }
            .takeLast(14)
            .map { (dayStart, list) ->
                val inc = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                val exp = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                val lbl = if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    val eth = EthiopianCalendar.fromEpochMillis(dayStart)
                    "${EthiopianCalendar.monthNameEnglish(eth.month).take(3)} ${eth.day}"
                } else {
                    dayFmt.format(Date(dayStart))
                }
                TimeSeriesPoint(label = lbl, income = inc, expense = exp, net = inc - exp, transactions = list)
            }

        // Monthly time series
        val monthlyGrouped = filtered.groupBy { tx ->
            if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                val y = if (tx.ethiopianYear > 0) tx.ethiopianYear else EthiopianCalendar.fromEpochMillis(tx.timestampEpochMillis).year
                val m = if (tx.ethiopianMonth in 1..13) tx.ethiopianMonth else EthiopianCalendar.fromEpochMillis(tx.timestampEpochMillis).month
                y * 100 + m
            } else {
                val g = EthiopianCalendar.gregorianFromEpochMillis(tx.timestampEpochMillis)
                g.year * 100 + g.month
            }
        }

        val monthlySeries = monthlyGrouped.entries
            .sortedBy { it.key }
            .takeLast(12)
            .map { (ymKey, list) ->
                val year = ymKey / 100
                val month = ymKey % 100
                val inc = list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                val exp = list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                val lbl = if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                    "${EthiopianCalendar.monthNameAmharic(month)} ${year % 100}"
                } else {
                    val shortM = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
                        .getOrElse(month - 1) { "M$month" }
                    "$shortM ${year % 100}"
                }
                TimeSeriesPoint(label = lbl, income = inc, expense = exp, net = inc - exp, transactions = list)
            }

        // Cumulative savings trend
        var runningSavings = 0.0
        val savingsTrend = monthlySeries.map { pt ->
            runningSavings += pt.net
            pt.label to runningSavings
        }

        // Bank/Wallet SMS reported balance history (real bank-reported balances only)
        val balanceHistory = allTransactions
            .asSequence()
            .filter { tx ->
                tx.status != TransactionStatus.FAILED &&
                    tx.accountBalanceAfter != null &&
                    tx.timestampEpochMillis in range.startMillis..range.endMillis &&
                    (filter.accountIdFilter == null || tx.accountId == filter.accountIdFilter) &&
                    (filter.institutionIdFilter.isNullOrBlank() || tx.institutionId.equals(filter.institutionIdFilter, ignoreCase = true))
            }
            .sortedBy { it.timestampEpochMillis }
            .toList()
            .takeLast(24)
            .map { tx ->
                val dateLbl = EthiopianCalendar.formatDateForSystem(
                    epochMillis = tx.timestampEpochMillis,
                    useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN,
                    ethYear = tx.ethiopianYear.takeIf { it > 0 },
                    ethMonth = tx.ethiopianMonth.takeIf { it in 1..13 },
                    ethDay = tx.ethiopianDay.takeIf { it in 1..30 }
                )
                BalanceHistoryPoint(
                    timestampMillis = tx.timestampEpochMillis,
                    dateLabel = dateLbl,
                    timeLabel = tx.timeString,
                    balance = tx.accountBalanceAfter!!,
                    institutionId = tx.institutionId,
                    institutionName = InternalTransferEngine.resolveInstitutionDisplayName(tx.institutionId, tx.bankName),
                    currency = tx.currency,
                    transaction = tx
                )
            }

        val scopedTransferIds = allTransactions.asSequence()
            .filter { tx ->
                tx.status != TransactionStatus.FAILED &&
                    tx.isInternalTransfer &&
                    tx.timestampEpochMillis in range.startMillis..range.endMillis &&
                    (filter.accountIdFilter == null || tx.accountId == filter.accountIdFilter) &&
                    (filter.institutionIdFilter.isNullOrBlank() || tx.institutionId.equals(filter.institutionIdFilter, ignoreCase = true))
            }
            .flatMap { tx -> sequenceOf(tx.id, tx.linkedTransferId) }
            .filterNotNull()
            .toSet()

        val transferRouteBreakdown = if (scopedTransferIds.isEmpty()) {
            emptyList()
        } else {
            InternalTransferEngine.buildInternalTransferRecords(
                transactions = allTransactions.filter { it.id in scopedTransferIds },
                accounts = accounts
            ).groupBy { it.directionLabel }
                .map { (route, records) ->
                    CounterpartyBreakdown(
                        name = route,
                        amount = records.sumOf { it.amount },
                        count = records.size
                    )
                }
                .sortedByDescending { it.amount }
        }

        return AnalyticsResult(
            range = range,
            filteredTransactions = filtered,
            totalIncome = totalIncome,
            totalExpenses = totalExpenses,
            netCashFlow = netCashFlow,
            transactionCount = filtered.size,
            incomeCount = incomes.size,
            expenseCount = expenses.size,
            averageExpense = avgExpense,
            averageIncome = avgIncome,
            highestExpense = highestExpense,
            highestIncome = highestIncome,
            mostFrequentExpenseCategory = mostFrequentExpenseCategory,
            mostFrequentRecipient = mostFrequentRecipient,
            expenseByCategory = expenseByCategory,
            expenseBySubcategory = expenseBySubcategory,
            incomeByCategory = incomeByCategory,
            topRecipients = topRecipients,
            topSenders = topSenders,
            dailySeries = dailySeries,
            monthlySeries = monthlySeries,
            savingsTrend = savingsTrend,
            balanceHistory = balanceHistory,
            transferRouteBreakdown = transferRouteBreakdown
        )
    }

    fun comparePeriods(
        allTransactions: List<TransactionEntity>,
        primaryPeriod: AnalyticsPeriod,
        secondaryPeriod: AnalyticsPeriod,
        calendarSystem: String = CalendarSystem.ETHIOPIAN,
        nowMillis: Long = System.currentTimeMillis()
    ): PeriodComparison {
        val primary = analyze(allTransactions, AnalyticsFilter(period = primaryPeriod), calendarSystem, nowMillis)
        val secondary = analyze(allTransactions, AnalyticsFilter(period = secondaryPeriod), calendarSystem, nowMillis)

        val incomeDelta = primary.totalIncome - secondary.totalIncome
        val expenseDelta = primary.totalExpenses - secondary.totalExpenses
        val netDelta = primary.netCashFlow - secondary.netCashFlow

        val incomePct = if (secondary.totalIncome > 0.0) (incomeDelta / secondary.totalIncome) * 100.0 else null
        val expensePct = if (secondary.totalExpenses > 0.0) (expenseDelta / secondary.totalExpenses) * 100.0 else null

        return PeriodComparison(
            primary = primary,
            secondary = secondary,
            incomeDelta = incomeDelta,
            incomeChangePercent = incomePct,
            expenseDelta = expenseDelta,
            expenseChangePercent = expensePct,
            netCashFlowDelta = netDelta
        )
    }

    fun startOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDay(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
}
