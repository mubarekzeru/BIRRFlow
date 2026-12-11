package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.DailySpendingBarChart
import com.example.ui.components.HorizontalBreakdownBars
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.KpiTile
import com.example.ui.components.SavingsTrendLineChart
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AnalyticsScreen(
    transactions: List<TransactionEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    preferences: UserPreferenceEntity
) {
    var selectedPeriod by remember { mutableStateOf(AnalyticsPeriod.THIS_MONTH) }
    var compareEnabled by remember { mutableStateOf(false) }
    var comparePeriod by remember { mutableStateOf(AnalyticsPeriod.PREVIOUS_MONTH) }

    var customStartText by remember { mutableStateOf("2026-01-01") }
    var customEndText by remember { mutableStateOf("2026-12-31") }

    var typeFilter by remember { mutableStateOf<String?>(null) }
    var rentalOnly by remember { mutableStateOf(false) }
    var selectedExpenseCat by remember { mutableStateOf<String?>(null) }
    var selectedIncomeCat by remember { mutableStateOf<String?>(null) }
    var statusFilter by remember { mutableStateOf<String?>(null) }
    var personQuery by remember { mutableStateOf("") }

    val parsedCustomStart = remember(customStartText) { parseIsoDate(customStartText) }
    val parsedCustomEnd = remember(customEndText) { parseIsoDate(customEndText) }

    val filter = remember(
        selectedPeriod, parsedCustomStart, parsedCustomEnd, typeFilter,
        selectedExpenseCat, selectedIncomeCat, personQuery, rentalOnly, statusFilter
    ) {
        AnalyticsFilter(
            period = selectedPeriod,
            customStartMillis = parsedCustomStart,
            customEndMillis = parsedCustomEnd,
            typeFilter = typeFilter,
            expenseCategoryName = selectedExpenseCat,
            incomeCategoryName = selectedIncomeCat,
            recipientQuery = if (typeFilter == TransactionType.EXPENSE && personQuery.isNotBlank()) personQuery else null,
            senderQuery = if (typeFilter == TransactionType.INCOME && personQuery.isNotBlank()) personQuery else null,
            rentalOnly = rentalOnly,
            statusFilter = statusFilter
        )
    }

    val result = remember(transactions, filter, preferences.calendarSystem) {
        AnalyticsEngine.analyze(transactions, filter, preferences.calendarSystem)
    }

    val comparison = remember(transactions, selectedPeriod, comparePeriod, compareEnabled, preferences.calendarSystem) {
        if (compareEnabled) {
            AnalyticsEngine.comparePeriods(transactions, selectedPeriod, comparePeriod, preferences.calendarSystem)
        } else null
    }
    val authoritativeCbeBalance = remember(preferences, transactions) {
        FinanceRepository.resolveAuthoritativeCbeBalance(preferences, transactions)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Financial Analytics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Active window: ${result.range.label} (${result.transactionCount} transactions)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // All 14+ Period Selector Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AnalyticsPeriod.entries) { period ->
                    FilterChip(
                        selected = selectedPeriod == period,
                        onClick = { selectedPeriod = period },
                        label = { Text(period.label) }
                    )
                }
            }
        }

        if (selectedPeriod == AnalyticsPeriod.CUSTOM) {
            item {
                SectionCard(title = "Custom Date Range (YYYY-MM-DD)") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customStartText,
                            onValueChange = { customStartText = it },
                            label = { Text("Start") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customEndText,
                            onValueChange = { customEndText = it },
                            label = { Text("End") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Granular Filters
        item {
            SectionCard(title = "Filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = typeFilter == null, onClick = { typeFilter = null }, label = { Text("All Types") })
                        }
                        item {
                            FilterChip(selected = typeFilter == TransactionType.INCOME, onClick = { typeFilter = TransactionType.INCOME; selectedExpenseCat = null }, label = { Text("Income") })
                        }
                        item {
                            FilterChip(selected = typeFilter == TransactionType.EXPENSE, onClick = { typeFilter = TransactionType.EXPENSE; selectedIncomeCat = null }, label = { Text("Expenses") })
                        }
                        item {
                            FilterChip(selected = rentalOnly, onClick = { rentalOnly = !rentalOnly }, label = { Text("Rental Only") })
                        }
                        item {
                            FilterChip(
                                selected = statusFilter == TransactionStatus.PENDING_REASON,
                                onClick = { statusFilter = if (statusFilter == TransactionStatus.PENDING_REASON) null else TransactionStatus.PENDING_REASON },
                                label = { Text("Pending Reason") }
                            )
                        }
                    }

                    if (typeFilter != TransactionType.INCOME && expenseCategories.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(selected = selectedExpenseCat == null, onClick = { selectedExpenseCat = null }, label = { Text("All Expense Cats") })
                            }
                            items(expenseCategories) { cat ->
                                FilterChip(
                                    selected = selectedExpenseCat == cat.name,
                                    onClick = { selectedExpenseCat = if (selectedExpenseCat == cat.name) null else cat.name },
                                    label = { Text(cat.name) }
                                )
                            }
                        }
                    }

                    if (typeFilter != TransactionType.EXPENSE && incomeCategories.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(selected = selectedIncomeCat == null, onClick = { selectedIncomeCat = null }, label = { Text("All Income Cats") })
                            }
                            items(incomeCategories) { cat ->
                                FilterChip(
                                    selected = selectedIncomeCat == cat.name,
                                    onClick = { selectedIncomeCat = if (selectedIncomeCat == cat.name) null else cat.name },
                                    label = { Text(cat.name) }
                                )
                            }
                        }
                    }

                    if (typeFilter != null) {
                        OutlinedTextField(
                            value = personQuery,
                            onValueChange = { personQuery = it },
                            label = { Text(if (typeFilter == TransactionType.INCOME) "Filter by Sender" else "Filter by Recipient") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Core KPIs
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiTile(
                    label = "CBE Account Balance",
                    value = authoritativeCbeBalance?.let { formatCurrency(it, preferences.currencyCode) } ?: "—",
                    accent = ElectricBlueBright,
                    icon = Icons.Rounded.AccountBalance,
                    subtitle = "Latest bank-reported balance from CBE SMS",
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiTile(
                        label = "Total Income",
                        value = formatCurrency(result.totalIncome, preferences.currencyCode),
                        accent = EmeraldIncome,
                        icon = Icons.Rounded.ArrowDownward,
                        subtitle = "Avg: ${formatCurrency(result.averageIncome, preferences.currencyCode)}",
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        label = "Total Expenses",
                        value = formatCurrency(result.totalExpenses, preferences.currencyCode),
                        accent = CoralExpense,
                        icon = Icons.Rounded.ArrowUpward,
                        subtitle = "Avg: ${formatCurrency(result.averageExpense, preferences.currencyCode)}",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiTile(
                        label = "Net Cash Flow",
                        value = formatCurrency(result.netCashFlow, preferences.currencyCode),
                        accent = if (result.netCashFlow >= 0) EmeraldIncome else CoralExpense,
                        icon = Icons.Rounded.TrendingUp,
                        subtitle = "${result.incomeCount} in • ${result.expenseCount} out",
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        label = "Transactions",
                        value = result.transactionCount.toString(),
                        accent = ElectricBlueBright,
                        icon = Icons.Rounded.Receipt,
                        subtitle = "Top cat: ${result.mostFrequentExpenseCategory?.name ?: "—"}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Key Highlights Card
        item {
            SectionCard(title = "Period Insights") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsightLine(
                        "Highest Expense",
                        result.highestExpense?.let { "${formatCurrency(it.amount, preferences.currencyCode)} (${it.counterpartyName})" } ?: "—"
                    )
                    InsightLine(
                        "Highest Income",
                        result.highestIncome?.let { "${formatCurrency(it.amount, preferences.currencyCode)} (${it.counterpartyName})" } ?: "—"
                    )
                    InsightLine(
                        "Most Used Expense Category",
                        result.mostFrequentExpenseCategory?.let { "${it.name} (${it.count}×)" } ?: "—"
                    )
                    InsightLine(
                        "Most Frequent Recipient",
                        result.mostFrequentRecipient?.let { "${it.name} (${it.count}× • ${formatCurrency(it.amount, preferences.currencyCode)})" } ?: "—"
                    )
                }
            }
        }

        // Period-over-Period Comparison Card
        item {
            SectionCard(
                title = "Compare Two Periods",
                subtitle = "Side-by-side delta analysis",
                trailing = {
                    Switch(checked = compareEnabled, onCheckedChange = { compareEnabled = it })
                }
            ) {
                if (!compareEnabled) {
                    Text(
                        "Enable to compare ${selectedPeriod.label} against another timeframe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AnalyticsPeriod.entries.filter { it != AnalyticsPeriod.CUSTOM }) { p ->
                                FilterChip(
                                    selected = comparePeriod == p,
                                    onClick = { comparePeriod = p },
                                    label = { Text("vs ${p.label}") }
                                )
                            }
                        }
                        comparison?.let { cmp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cmp.primary.range.label, style = MaterialTheme.typography.labelLarge, color = ElectricBlueBright)
                                Icon(Icons.Rounded.CompareArrows, contentDescription = null)
                                Text(cmp.secondary.range.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            InsightLine(
                                "Income Delta",
                                formatDelta(cmp.incomeDelta, cmp.incomeChangePercent, preferences.currencyCode)
                            )
                            InsightLine(
                                "Expense Delta",
                                formatDelta(cmp.expenseDelta, cmp.expenseChangePercent, preferences.currencyCode)
                            )
                            InsightLine(
                                "Net Cash Flow Delta",
                                formatDelta(cmp.netCashFlowDelta, null, preferences.currencyCode)
                            )
                        }
                    }
                }
            }
        }

        // Charts
        item {
            SectionCard(title = "Income vs Expenses") {
                IncomeExpenseBarChart(points = result.monthlySeries)
            }
        }

        item {
            SectionCard(title = "Expense Distribution") {
                CategoryDonutChart(
                    items = result.expenseByCategory,
                    currencyCode = preferences.currencyCode,
                    centerLabel = "Spent"
                )
            }
        }

        if (result.expenseBySubcategory.isNotEmpty()) {
            item {
                SectionCard(title = "Spending by Subcategory") {
                    HorizontalBreakdownBars(
                        items = result.expenseBySubcategory,
                        currencyCode = preferences.currencyCode
                    )
                }
            }
        }

        item {
            SectionCard(title = "Income Distribution") {
                HorizontalBreakdownBars(
                    items = result.incomeByCategory,
                    currencyCode = preferences.currencyCode,
                    accentColor = EmeraldIncome
                )
            }
        }

        item {
            SectionCard(title = "Daily Spending") {
                DailySpendingBarChart(points = result.dailySeries)
            }
        }

        item {
            SectionCard(title = "Savings Trend") {
                SavingsTrendLineChart(points = result.savingsTrend)
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun InsightLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily), fontWeight = FontWeight.SemiBold)
    }
}

private fun formatDelta(delta: Double, pct: Double?, currencyCode: String): String {
    val sign = if (delta >= 0) "+" else ""
    val base = "$sign${formatCurrency(delta, currencyCode)}"
    return if (pct != null) "$base (${sign}${String.format(Locale.US, "%.1f", pct)}%)" else base
}

private fun parseIsoDate(raw: String): Long? {
    return try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw.trim())?.time
    } catch (_: Exception) {
        null
    }
}
