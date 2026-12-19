package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.domain.PortfolioSummary
import com.example.domain.ReasonQueueStats
import com.example.ui.components.BadgePill
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.ChartDrillDownDialog
import com.example.ui.components.DailySpendingBarChart
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.HorizontalBreakdownBars
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.KpiTile
import com.example.ui.components.SectionCard
import com.example.ui.components.TransactionRowItem
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    accounts: List<AccountEntity>,
    portfolio: PortfolioSummary,
    transactions: List<TransactionEntity>,
    pendingExpenses: List<TransactionEntity>,
    reasonStats: ReasonQueueStats = remember(transactions) { InternalTransferEngine.computeReasonStats(transactions) },
    preferences: UserPreferenceEntity,
    isBusy: Boolean = false,
    onAddTransaction: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSmsHub: () -> Unit,
    onOpenPendingReasons: () -> Unit = {},
    onOpenReports: () -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onToggleCalendar: () -> Unit,
    onCompleteReasonOnboarding: (importSmsNow: Boolean) -> Unit = {},
    onConfirmReason: (TransactionEntity) -> Unit,
    onSkipReason: (Long) -> Unit = {},
    onEditTransaction: (TransactionEntity) -> Unit
) {
    val context = LocalContext.current
    var drillDownState by remember { mutableStateOf<Pair<String, List<TransactionEntity>>?>(null) }

    val onboardingPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val hasRead = grants[Manifest.permission.READ_SMS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        onCompleteReasonOnboarding(hasRead)
    }

    val validTx = remember(transactions) {
        transactions.filter { it.status != TransactionStatus.FAILED }
    }
    val activeAccounts = remember(accounts) {
        accounts.filter { it.accountStatus == AccountStatus.ACTIVE }
    }
    val txByIdAll = remember(validTx) { validTx.associateBy { it.id } }
    val allTimeAnalytics = remember(validTx, accounts, preferences.calendarSystem) {
        AnalyticsEngine.analyze(validTx, AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME), preferences.calendarSystem, accounts = accounts)
    }
    val monthlyAnalytics = remember(validTx, accounts, preferences.calendarSystem) {
        AnalyticsEngine.analyze(validTx, AnalyticsFilter(period = AnalyticsPeriod.THIS_MONTH), preferences.calendarSystem, accounts = accounts)
    }

    val primaryTotal = portfolio.primaryCurrencyTotal(preferences.currencyCode)
    val secondaryTotals = remember(portfolio.currencyTotals, primaryTotal) {
        portfolio.currencyTotals.filter { it.currency != primaryTotal?.currency }
    }
    val lastSyncedLabel = remember(portfolio.newestSyncTimestamp) {
        if (portfolio.newestSyncTimestamp > 0L) {
            "Synced ${SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(portfolio.newestSyncTimestamp))}"
        } else null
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
        // Brand & Calendar Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BirrFlow",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Ethiopian Personal Finance • $todayHeader",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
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

        // First-Install Reason Categorization Setup Card (quiet, non-intrusive onboarding)
        if (!preferences.hasCompletedReasonOnboarding) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("first_install_reason_onboarding_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = ElectricBlue.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = "Transaction reason setup",
                                tint = ElectricBlue,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Know What Every Transaction Was For",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "BirrFlow can import your existing bank & wallet SMS and gently ask you to categorize incoming and outgoing transactions. Historical records are organized into a quiet queue — never interrupting you with dozens of popups during setup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val hasRead = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.READ_SMS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasRead) {
                                        onCompleteReasonOnboarding(true)
                                    } else {
                                        val perms = buildList {
                                            add(Manifest.permission.READ_SMS)
                                            add(Manifest.permission.RECEIVE_SMS)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                add(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }.toTypedArray()
                                        onboardingPermLauncher.launch(perms)
                                    }
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1.3f).testTag("onboarding_import_enable_btn")
                            ) {
                                Text("Import SMS & Enable")
                            }
                            OutlinedButton(
                                onClick = { onCompleteReasonOnboarding(false) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(0.9f).testTag("onboarding_skip_btn")
                            ) {
                                Text("Not Now")
                            }
                        }
                    }
                }
            }
        }

        // Consolidated Multi-Bank & Wallet Total Balance Hero Card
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
                                    text = "Total Balance",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF93C5FD)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = primaryTotal?.let { formatCurrency(it.totalBalance, it.currency) } ?: "—",
                                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("hero_total_balance")
                                )
                                if (secondaryTotals.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        secondaryTotals.forEach { sec ->
                                            Text(
                                                text = formatCurrency(sec.totalBalance, sec.currency),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                                color = CyanAccent
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        primaryTotal != null && portfolio.includedAccountCount > 0 ->
                                            buildString {
                                                append("Across ${portfolio.includedAccountCount} active account(s)")
                                                if (lastSyncedLabel != null) append(" • $lastSyncedLabel")
                                            }
                                        primaryTotal != null -> "Synced from latest bank SMS"
                                        else -> "Add a bank/wallet or enable SMS sync to track live balances"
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
                                    .background(ElectricBlue.copy(alpha = 0.28f))
                                    .clickable(onClick = onOpenAccounts),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.AccountBalance,
                                    contentDescription = "Manage Accounts",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // External Cash Flow Strip (internal own-account transfers excluded)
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
                                        contentDescription = "Net Cash Flow",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Consolidated Net Cash Flow",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFBFDBFE)
                                        )
                                        Text(
                                            text = if (portfolio.internalTransferCount > 0) {
                                                "${portfolio.internalTransferCount} internal transfer(s) excluded from totals"
                                            } else {
                                                "External Income − Expenses (separate from bank balances)"
                                            },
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

        // Banks & Digital Wallets Quick Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your Banks & Wallets",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onOpenAccounts) {
                        Text(if (activeAccounts.isEmpty()) "Discover" else "Manage (${activeAccounts.size})")
                    }
                }
                if (activeAccounts.isEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenAccounts),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.AccountBalance,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Discover Your Banks & Wallets",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Scan your local SMS inbox to show only the Ethiopian banks and wallets you actually use — 100% offline.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(activeAccounts, key = { it.id }) { acct ->
                            AccountMiniCard(account = acct, onClick = onOpenAccounts)
                        }
                    }
                }
            }
        }

        // Pending Transaction Reasons Queue Card (Incoming & Outgoing with completion indicator)
        if (pendingExpenses.isNotEmpty()) {
            item {
                val totalCategorizable = reasonStats.categorizableTotal
                val categorizedCount = reasonStats.categorizedTransactions
                val progress = reasonStats.completionFraction
                val outPending = pendingExpenses.count { it.type == TransactionType.EXPENSE }
                val inPending = pendingExpenses.count { it.type == TransactionType.INCOME }

                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_pending_reasons_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = AmberPending.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, AmberPending.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.NotificationsActive,
                                    contentDescription = "Pending transaction reasons",
                                    tint = AmberPending,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "${pendingExpenses.size} Pending Reason(s)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = AmberPending,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "$categorizedCount of $totalCategorizable categorized (${(progress * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onOpenPendingReasons,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dashboard_open_pending_queue_btn")
                            ) {
                                Text("Open Queue", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = ElectricBlue,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (outPending > 0) BadgePill("$outPending Outgoing", CoralExpense)
                            if (inPending > 0) BadgePill("$inPending Incoming", EmeraldIncome)
                            if (reasonStats.skippedTransactions > 0) {
                                BadgePill("${reasonStats.skippedTransactions} Skipped", AmberPending)
                            }
                        }

                        pendingExpenses.take(3).forEach { pendingTx ->
                            val isIncoming = pendingTx.type == TransactionType.INCOME
                            val txAccent = if (isIncoming) EmeraldIncome else CoralExpense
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isIncoming) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                                contentDescription = if (isIncoming) "Incoming" else "Outgoing",
                                                tint = txAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = pendingTx.displayCounterpartyName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "${pendingTx.bankName} • ${if (isIncoming) "+" else "-"}${formatCurrency(pendingTx.amount, pendingTx.currency)}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                            color = txAccent
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { onSkipReason(pendingTx.id) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("Later", style = MaterialTheme.typography.labelSmall)
                                        }
                                        Button(
                                            onClick = { onConfirmReason(pendingTx) },
                                            colors = ButtonDefaults.buttonColors(containerColor = AmberPending),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text("Answer", color = Color.Black, style = MaterialTheme.typography.labelMedium)
                                        }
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
                    Text("SMS Sync", style = MaterialTheme.typography.labelLarge)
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

        // Interactive Charts
        item {
            SectionCard(
                title = "Income vs Expenses",
                subtitle = "Tap any month to inspect & drill down",
                trailing = {
                    TextButton(onClick = onOpenAnalytics) { Text("Analytics") }
                }
            ) {
                IncomeExpenseBarChart(
                    points = allTimeAnalytics.monthlySeries,
                    currencyCode = preferences.currencyCode,
                    onDrillDown = { title, txs -> drillDownState = title to txs }
                )
            }
        }

        item {
            SectionCard(
                title = "Expense Category Breakdown",
                subtitle = "Tap any slice or category to inspect transactions"
            ) {
                CategoryDonutChart(
                    items = allTimeAnalytics.expenseByCategory,
                    currencyCode = preferences.currencyCode,
                    centerLabel = "Expenses",
                    onDrillDown = { title, txs -> drillDownState = title to txs }
                )
            }
        }

        item {
            SectionCard(
                title = "Daily Spending",
                subtitle = "Tap any day to view transactions"
            ) {
                DailySpendingBarChart(
                    points = allTimeAnalytics.dailySeries,
                    currencyCode = preferences.currencyCode,
                    onDrillDown = { title, txs -> drillDownState = title to txs }
                )
            }
        }

        if (allTimeAnalytics.incomeByCategory.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Income Sources Breakdown",
                    subtitle = "Tap any source to view matching records"
                ) {
                    HorizontalBreakdownBars(
                        items = allTimeAnalytics.incomeByCategory,
                        currencyCode = preferences.currencyCode,
                        accentColor = EmeraldIncome,
                        onDrillDown = { title, txs -> drillDownState = title to txs }
                    )
                }
            }
        }

        // Recent Transactions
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
                    title = "Welcome to BirrFlow",
                    subtitle = "Add your Ethiopian bank or digital wallet accounts, enable local SMS sync, import an existing Excel workbook, or record your first transaction.",
                    actionLabel = "Set Up Accounts",
                    onAction = onOpenAccounts
                )
            }
        } else {
            items(validTx.take(6), key = { it.id }) { tx ->
                val dir = remember(tx, accounts, txByIdAll) {
                    InternalTransferEngine.resolveDirection(tx, accounts, txByIdAll)
                }
                TransactionRowItem(
                    transaction = tx,
                    calendarSystem = preferences.calendarSystem,
                    currencyCode = preferences.currencyCode,
                    direction = dir,
                    onClick = { onEditTransaction(tx) },
                    onConfirmReasonClick = if (tx.needsReason || tx.isSkippedReason) {
                        { onConfirmReason(tx) }
                    } else null
                )
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    drillDownState?.let { (title, list) ->
        ChartDrillDownDialog(
            title = title,
            transactions = list,
            calendarSystem = preferences.calendarSystem,
            currencyCode = preferences.currencyCode,
            onDismiss = { drillDownState = null },
            onSelectTransaction = onEditTransaction
        )
    }
}

@Composable
private fun AccountMiniCard(
    account: AccountEntity,
    onClick: () -> Unit
) {
    val sourceColor = when (account.balanceSource) {
        BalanceSource.BANK_REPORTED, BalanceSource.API_SYNCED -> EmeraldIncome
        BalanceSource.MANUAL, BalanceSource.SMS_DERIVED -> ElectricBlue
        else -> AmberPending
    }
    Surface(
        modifier = Modifier
            .width(178.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InstitutionLogo(
                    institutionId = account.institutionId,
                    fallbackName = account.institutionName,
                    size = 32.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.institutionName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = account.maskedAccountNumber.ifBlank { account.displayName },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = account.currentBalance?.let { formatCurrency(it, account.currency) } ?: "Balance unavailable",
                style = if (account.currentBalance != null) {
                    MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily)
                } else {
                    MaterialTheme.typography.labelMedium
                },
                fontWeight = FontWeight.Bold,
                color = if (account.currentBalance != null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BadgePill(
                text = when {
                    account.currentBalance == null -> "Unavailable"
                    account.balanceSource == BalanceSource.BANK_REPORTED -> "Verified SMS"
                    account.balanceSource == BalanceSource.MANUAL -> "Manual"
                    account.balanceSource == BalanceSource.SMS_DERIVED -> "SMS Sync"
                    else -> "Unavailable"
                },
                color = sourceColor
            )
        }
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
