package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.CalendarSystem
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
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.HorizontalBreakdownBars
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.KpiTile
import com.example.ui.components.SavingsTrendLineChart
import com.example.ui.components.SectionCard
import com.example.ui.components.TransactionRowItem
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950

@Composable
fun DashboardScreen(
    transactions: List<TransactionEntity>,
    pendingExpenses: List<TransactionEntity>,
    preferences: UserPreferenceEntity,
    onAddTransaction: () -> Unit,
    onOpenSmsHub: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onToggleCalendar: () -> Unit,
    onConfirmReason: (TransactionEntity) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit
) {
    val validTx = remember(transactions) {
        transactions.filter { it.status != TransactionStatus.FAILED }
    }
    val allTimeAnalytics = remember(validTx, preferences.calendarSystem) {
        AnalyticsEngine.analyze(validTx, AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME), preferences.calendarSystem)
    }
    val monthlyAnalytics = remember(validTx, preferences.calendarSystem) {
        AnalyticsEngine.analyze(validTx, AnalyticsFilter(period = AnalyticsPeriod.THIS_MONTH), preferences.calendarSystem)
    }

    val authoritativeCbeBalance = remember(preferences, validTx) {
        FinanceRepository.resolveAuthoritativeCbeBalance(preferences, validTx)
    }

    val todayHeader = remember(preferences.calendarSystem) {
        if (preferences.calendarSystem == CalendarSystem.ETHIOPIAN) {
            EthiopianCalendar.todayEthiopic().formatAmharic()
        } else {
            EthiopianCalendar.todayGregorian().formatDisplay()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Brand & Calendar Pill Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CBE Money Tracker",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = todayHeader,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleCalendar)
                        .testTag("dashboard_calendar_toggle"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.CalendarMonth,
                            contentDescription = "Switch calendar system",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (preferences.calendarSystem == CalendarSystem.ETHIOPIAN) "E.C." else "Greg.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Premium Banking Hero Balance Card (Authoritative CBE SMS Balance as primary source of truth)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                shadowElevation = 4.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Navy950, Navy800, Color(0xFF153B75))
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CBE Account Balance",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF93C5FD)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = authoritativeCbeBalance?.let { formatCurrency(it, preferences.currencyCode) } ?: "—",
                                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("hero_cbe_balance")
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (authoritativeCbeBalance != null) {
                                        "Synced directly from latest CBE bank SMS"
                                    } else {
                                        "Waiting for a CBE SMS with reported balance"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ElectricBlue.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.AccountBalance,
                                    contentDescription = "CBE Account Balance",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // Separate Cash-Flow Analytics Strip (never treated as bank account balance)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Navy900.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, Color(0xFF284D85))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Rounded.AccountBalanceWallet,
                                        contentDescription = "Tracked Net Cash Flow",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Tracked Net Cash Flow",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFBFDBFE)
                                        )
                                        Text(
                                            text = "Recorded Income − Expenses (separate from bank balance)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatCurrency(allTimeAnalytics.netCashFlow, preferences.currencyCode),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Total Income / Total Expenses / Net Cash Flow Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroMiniStat(
                                label = "Total Income",
                                value = formatCurrency(allTimeAnalytics.totalIncome, preferences.currencyCode),
                                tint = EmeraldIncome,
                                modifier = Modifier.weight(1f)
                            )
                            HeroMiniStat(
                                label = "Total Expenses",
                                value = formatCurrency(allTimeAnalytics.totalExpenses, preferences.currencyCode),
                                tint = CoralExpense,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Pending Expense Confirmations Alert Card (Never lost even if notification dismissed!)
        if (pendingExpenses.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = AmberPending.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AmberPending.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = "Pending reasons",
                                tint = AmberPending,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${pendingExpenses.size} Pending Expense Confirmation(s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberPending,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        pendingExpenses.take(3).forEach { pendingTx ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pendingTx.counterpartyName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = formatCurrency(pendingTx.amount, preferences.currencyCode),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                            color = CoralExpense
                                        )
                                    }
                                    Button(
                                        onClick = { onConfirmReason(pendingTx) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AmberPending),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Select Reason", color = Color.Black, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAddTransaction,
                    modifier = Modifier.weight(1f).testTag("dashboard_add_tx_btn"),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Record", style = MaterialTheme.typography.labelLarge)
                }
                FilledTonalButton(
                    onClick = onOpenSmsHub,
                    modifier = Modifier.weight(1f).testTag("dashboard_sms_btn"),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("CBE SMS", style = MaterialTheme.typography.labelLarge)
                }
                FilledTonalButton(
                    onClick = onOpenReports,
                    modifier = Modifier.weight(1f).testTag("dashboard_excel_btn"),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Excel", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Monthly KPI Tiles
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiTile(
                        label = "Monthly Income",
                        value = formatCurrency(monthlyAnalytics.totalIncome, preferences.currencyCode),
                        accent = EmeraldIncome,
                        icon = Icons.Rounded.ArrowDownward,
                        subtitle = monthlyAnalytics.range.label,
                        modifier = Modifier.weight(1f)
                    )
                    KpiTile(
                        label = "Monthly Expenses",
                        value = formatCurrency(monthlyAnalytics.totalExpenses, preferences.currencyCode),
                        accent = CoralExpense,
                        icon = Icons.Rounded.ArrowUpward,
                        subtitle = "${monthlyAnalytics.expenseCount} outgoing",
                        modifier = Modifier.weight(1f)
                    )
                }
                KpiTile(
                    label = "Net Cash Flow (${monthlyAnalytics.range.label})",
                    value = formatCurrency(monthlyAnalytics.netCashFlow, preferences.currencyCode),
                    accent = if (monthlyAnalytics.netCashFlow >= 0) EmeraldIncome else CoralExpense,
                    icon = Icons.Rounded.TrendingUp,
                    subtitle = "All-time net: ${formatCurrency(allTimeAnalytics.netCashFlow, preferences.currencyCode)}",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Charts: Income vs Expenses & Monthly Spending
        item {
            SectionCard(
                title = "Income vs Expenses",
                subtitle = "Monthly comparison (${if (preferences.calendarSystem == CalendarSystem.ETHIOPIAN) "Ethiopian" else "Gregorian"} calendar)",
                trailing = {
                    TextButton(onClick = onOpenAnalytics) { Text("Full Analytics") }
                }
            ) {
                IncomeExpenseBarChart(points = allTimeAnalytics.monthlySeries)
            }
        }

        // Spending by Category Donut Chart
        item {
            SectionCard(
                title = "Expense Category Breakdown",
                subtitle = "Food categories unified under የምግብ"
            ) {
                CategoryDonutChart(
                    items = allTimeAnalytics.expenseByCategory,
                    currencyCode = preferences.currencyCode,
                    centerLabel = "Expenses"
                )
            }
        }

        // Daily Spending & Income Sources & Savings Trend
        item {
            SectionCard(
                title = "Daily Spending",
                subtitle = "Recent daily outflow activity"
            ) {
                DailySpendingBarChart(points = allTimeAnalytics.dailySeries)
            }
        }

        item {
            SectionCard(
                title = "Income Sources Breakdown",
                subtitle = "የቤት ኪራይ, ደመወዝ, የደሴው ቤት & custom sources"
            ) {
                HorizontalBreakdownBars(
                    items = allTimeAnalytics.incomeByCategory,
                    currencyCode = preferences.currencyCode,
                    accentColor = EmeraldIncome
                )
            }
        }

        item {
            SectionCard(
                title = "Cumulative Savings Trend",
                subtitle = "Running net balance over time"
            ) {
                SavingsTrendLineChart(points = allTimeAnalytics.savingsTrend)
            }
        }

        // Recent Transactions Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Transactions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onOpenTransactions) { Text("View All") }
            }
        }

        if (validTx.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "Ready to Track Your CBE Finances",
                    subtitle = "Enable automatic CBE SMS tracking, test anonymized CBE SMS samples, import your original Excel workbook, or record your first transaction.",
                    actionLabel = "Test or Import CBE SMS",
                    onAction = onOpenSmsHub
                )
            }
        } else {
            items(validTx.take(6), key = { it.id }) { tx ->
                TransactionRowItem(
                    transaction = tx,
                    calendarSystem = preferences.calendarSystem,
                    currencyCode = preferences.currencyCode,
                    onClick = { onEditTransaction(tx) },
                    onConfirmReasonClick = if (tx.status == TransactionStatus.PENDING_REASON && tx.type == TransactionType.EXPENSE) {
                        { onConfirmReason(tx) }
                    } else null
                )
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun HeroMiniStat(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.08f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(tint)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
