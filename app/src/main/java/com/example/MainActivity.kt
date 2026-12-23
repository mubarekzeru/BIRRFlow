package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.db.CalendarSystem
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.notification.ExpenseNotificationManager
import com.example.ui.MainViewModel
import com.example.ui.components.AddEditTransactionDialog
import com.example.ui.components.ConfirmExpenseReasonDialog
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExpenseCategoriesScreen
import com.example.ui.screens.IncomeCategoriesScreen
import com.example.ui.screens.ManualTransferLinkDialog
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.PendingReasonsScreen
import com.example.ui.screens.RecipientsAndMemoryScreen
import com.example.ui.screens.RentalManagementScreen
import com.example.ui.screens.ReportsAndExportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SmsHubScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.theme.BirrFlowTheme

object AppRoutes {
    const val DASHBOARD = "dashboard"
    const val ACCOUNTS = "accounts"
    const val TRANSACTIONS = "transactions"
    const val PENDING_REASONS = "pending_reasons"
    const val RENTALS = "rentals"
    const val ANALYTICS = "analytics"
    const val MORE = "more"
    const val INCOME = "income"
    const val EXPENSES = "expenses"
    const val RECIPIENTS = "recipients"
    const val EXPENSE_CATEGORIES = "expense_categories"
    const val INCOME_CATEGORIES = "income_categories"
    const val REPORTS = "reports"
    const val SETTINGS = "settings"
    const val SMS_HUB = "sms_hub"
}

private data class TopNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PrimaryTabs = listOf(
    TopNavItem(AppRoutes.DASHBOARD, "Home", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    TopNavItem(AppRoutes.ACCOUNTS, "Accounts", Icons.Rounded.AccountBalance, Icons.Outlined.AccountBalance),
    TopNavItem(AppRoutes.TRANSACTIONS, "Ledger", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    TopNavItem(AppRoutes.ANALYTICS, "Analytics", Icons.Rounded.Analytics, Icons.Outlined.Analytics),
    TopNavItem(AppRoutes.MORE, "Hub", Icons.Rounded.GridView, Icons.Outlined.GridView)
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingOpenTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            BirrFlowTheme(themeMode = prefs.themeMode) {
                BirrFlowRoot(
                    viewModel = viewModel,
                    requestedTab = pendingOpenTab.value,
                    onConsumeRequestedTab = { pendingOpenTab.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val pendingTxId = intent.getLongExtra(ExpenseNotificationManager.EXTRA_PENDING_TX_ID, -1L)
        if (pendingTxId > 0L) {
            viewModel.openReasonSelectionForTransactionId(pendingTxId)
        }
        val tab = intent.getStringExtra(ExpenseNotificationManager.EXTRA_OPEN_TAB)
        if (!tab.isNullOrBlank()) {
            pendingOpenTab.value = tab
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirrFlowRoot(
    viewModel: MainViewModel,
    requestedTab: String?,
    onConsumeRequestedTab: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.DASHBOARD

    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val portfolio by viewModel.portfolioSummary.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val pendingReasons by viewModel.pendingReasons.collectAsStateWithLifecycle()
    val skippedReasons by viewModel.skippedReasons.collectAsStateWithLifecycle()
    val reasonQueueStats by viewModel.reasonQueueStats.collectAsStateWithLifecycle()
    val incomeCategories by viewModel.incomeCategories.collectAsStateWithLifecycle()
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val expenseSubcategories by viewModel.expenseSubcategories.collectAsStateWithLifecycle()
    val recipients by viewModel.recipients.collectAsStateWithLifecycle()
    val senders by viewModel.senders.collectAsStateWithLifecycle()
    val reasonHistory by viewModel.reasonHistory.collectAsStateWithLifecycle()
    val tenants by viewModel.tenants.collectAsStateWithLifecycle()
    val rentalPayments by viewModel.rentalPayments.collectAsStateWithLifecycle()
    val additionalRecords by viewModel.additionalRecords.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val activeReasonTx by viewModel.activeReasonTx.collectAsStateWithLifecycle()
    val activeReasonSuggestions by viewModel.activeReasonSuggestions.collectAsStateWithLifecycle()
    val activeSmartSuggestions by viewModel.activeSmartSuggestions.collectAsStateWithLifecycle()
    val importPreview by viewModel.importPreview.collectAsStateWithLifecycle()
    val excelPreview by viewModel.excelPreviewSnapshot.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showAddTxDialog by remember { mutableStateOf(false) }
    var addTxDefaultType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var linkingTx by remember { mutableStateOf<TransactionEntity?>(null) }

    LaunchedEffect(Unit) {
        viewModel.runIncrementalAutoDiscoveryIfNeeded()
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(requestedTab) {
        if (!requestedTab.isNullOrBlank()) {
            navController.navigate(requestedTab) {
                launchSingleTop = true
            }
            onConsumeRequestedTab()
        }
    }

    val isTopLevel = PrimaryTabs.any { it.route == currentRoute }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail {
                    PrimaryTabs.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopTab(item.route) },
                            icon = {
                                BadgedBox(badge = {
                                    if (item.route == AppRoutes.DASHBOARD && pendingReasons.isNotEmpty()) {
                                        Badge { Text(pendingReasons.size.toString()) }
                                    }
                                }) {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                }
                            },
                            label = { Text(item.label) }
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (!isTopLevel) {
                        TopAppBar(
                            title = {
                                Text(
                                    text = when (currentRoute) {
                                        AppRoutes.PENDING_REASONS -> "Pending Transaction Reasons"
                                        AppRoutes.RENTALS -> "Rental Management"
                                        AppRoutes.INCOME -> "Income Management"
                                        AppRoutes.EXPENSES -> "Expenses Management"
                                        AppRoutes.RECIPIENTS -> "Recipients & Smart Memory"
                                        AppRoutes.EXPENSE_CATEGORIES -> "Expense Categories"
                                        AppRoutes.INCOME_CATEGORIES -> "Income Categories"
                                        AppRoutes.REPORTS -> "Reports & Excel Export"
                                        AppRoutes.SETTINGS -> "Settings"
                                        AppRoutes.SMS_HUB -> "Bank & Wallet SMS Sync"
                                        else -> "BirrFlow"
                                    }
                                )
                            },
                            navigationIcon = {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier.testTag("top_back_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            PrimaryTabs.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopTab(item.route) },
                                    modifier = Modifier.testTag("nav_${item.route}"),
                                    icon = {
                                        BadgedBox(badge = {
                                            if (item.route == AppRoutes.DASHBOARD && pendingReasons.isNotEmpty()) {
                                                Badge { Text(pendingReasons.size.toString()) }
                                            }
                                        }) {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        }
                                    },
                                    label = { Text(item.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = AppRoutes.DASHBOARD,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(AppRoutes.DASHBOARD) {
                        DashboardScreen(
                            accounts = accounts,
                            portfolio = portfolio,
                            transactions = transactions,
                            pendingExpenses = pendingReasons,
                            reasonStats = reasonQueueStats,
                            preferences = preferences,
                            isBusy = isBusy,
                            onAddTransaction = {
                                addTxDefaultType = TransactionType.EXPENSE
                                showAddTxDialog = true
                            },
                            onOpenAccounts = { navigateTopTab(AppRoutes.ACCOUNTS) },
                            onOpenSmsHub = { navController.navigate(AppRoutes.SMS_HUB) },
                            onOpenPendingReasons = { navController.navigate(AppRoutes.PENDING_REASONS) },
                            onOpenReports = { navController.navigate(AppRoutes.REPORTS) },
                            onOpenTransactions = { navigateTopTab(AppRoutes.TRANSACTIONS) },
                            onOpenAnalytics = { navigateTopTab(AppRoutes.ANALYTICS) },
                            onToggleCalendar = {
                                val next = if (preferences.calendarSystem == CalendarSystem.ETHIOPIAN) {
                                    CalendarSystem.GREGORIAN
                                } else {
                                    CalendarSystem.ETHIOPIAN
                                }
                                viewModel.setCalendarSystem(next)
                            },
                            onCompleteReasonOnboarding = { importNow ->
                                viewModel.completeReasonOnboarding(importSmsNow = importNow)
                            },
                            onConfirmReason = { viewModel.openReasonSelection(it) },
                            onSkipReason = viewModel::skipTransactionReason,
                            onEditTransaction = { editingTx = it }
                        )
                    }

                    composable(AppRoutes.PENDING_REASONS) {
                        PendingReasonsScreen(
                            allTransactions = transactions,
                            pendingReasons = pendingReasons,
                            skippedReasons = skippedReasons,
                            reasonStats = reasonQueueStats,
                            expenseCategories = expenseCategories,
                            expenseSubcategories = expenseSubcategories,
                            incomeCategories = incomeCategories,
                            preferences = preferences,
                            isBusy = isBusy,
                            loadSuggestions = viewModel::loadSmartSuggestionsFor,
                            onConfirmSingle = viewModel::confirmTransactionReason,
                            onBatchConfirm = viewModel::batchConfirmTransactionReasons,
                            onSkip = viewModel::skipTransactionReason,
                            onPassAll = viewModel::passAllPendingReasons,
                            onUnskip = viewModel::unskipTransactionReason,
                            onOpenReasonDialog = { viewModel.openReasonSelection(it) },
                            onScanInbox = { viewModel.scanDeviceSmsInbox(forceFullScan = true) }
                        )
                    }

                    composable(AppRoutes.ACCOUNTS) {
                        AccountsScreen(
                            accounts = accounts,
                            portfolio = portfolio,
                            preferences = preferences,
                            isBusy = isBusy,
                            onScanInbox = viewModel::scanDeviceSmsInbox,
                            onOpenSmsHub = { navController.navigate(AppRoutes.SMS_HUB) },
                            onSaveAccount = viewModel::saveAccount,
                            onUpdateManualBalance = viewModel::updateManualAccountBalance,
                            onToggleIncludeInTotal = viewModel::setAccountIncludedInTotal,
                            onToggleStatus = viewModel::setAccountStatus,
                            onSetPrimary = viewModel::setPrimaryAccount,
                            onDeleteAccount = viewModel::deleteAccountKeepingTransactions
                        )
                    }

                    composable(AppRoutes.TRANSACTIONS) {
                        TransactionsScreen(
                            fixedTypeFilter = null,
                            title = "All Transactions",
                            accounts = accounts,
                            portfolio = portfolio,
                            transactions = transactions,
                            incomeCategories = incomeCategories,
                            expenseCategories = expenseCategories,
                            preferences = preferences,
                            onAddClick = { defType ->
                                addTxDefaultType = defType
                                showAddTxDialog = true
                            },
                            onEditTransaction = { editingTx = it },
                            onConfirmReason = { viewModel.openReasonSelection(it) },
                            loadLinkCandidates = viewModel::loadManualTransferLinkCandidates,
                            onLinkTransfer = viewModel::linkTransactionsAsTransfer,
                            onUnlinkTransfer = viewModel::unlinkInternalTransfer
                        )
                    }

                    composable(AppRoutes.INCOME) {
                        TransactionsScreen(
                            fixedTypeFilter = TransactionType.INCOME,
                            title = "Income • ገቢ",
                            accounts = accounts,
                            portfolio = portfolio,
                            transactions = transactions,
                            incomeCategories = incomeCategories,
                            expenseCategories = expenseCategories,
                            preferences = preferences,
                            onAddClick = {
                                addTxDefaultType = TransactionType.INCOME
                                showAddTxDialog = true
                            },
                            onEditTransaction = { editingTx = it },
                            onConfirmReason = { viewModel.openReasonSelection(it) },
                            loadLinkCandidates = viewModel::loadManualTransferLinkCandidates,
                            onLinkTransfer = viewModel::linkTransactionsAsTransfer,
                            onUnlinkTransfer = viewModel::unlinkInternalTransfer
                        )
                    }

                    composable(AppRoutes.EXPENSES) {
                        TransactionsScreen(
                            fixedTypeFilter = TransactionType.EXPENSE,
                            title = "Expenses • ወጪ",
                            accounts = accounts,
                            portfolio = portfolio,
                            transactions = transactions,
                            incomeCategories = incomeCategories,
                            expenseCategories = expenseCategories,
                            preferences = preferences,
                            onAddClick = {
                                addTxDefaultType = TransactionType.EXPENSE
                                showAddTxDialog = true
                            },
                            onEditTransaction = { editingTx = it },
                            onConfirmReason = { viewModel.openReasonSelection(it) },
                            loadLinkCandidates = viewModel::loadManualTransferLinkCandidates,
                            onLinkTransfer = viewModel::linkTransactionsAsTransfer,
                            onUnlinkTransfer = viewModel::unlinkInternalTransfer
                        )
                    }

                    composable(AppRoutes.RENTALS) {
                        RentalManagementScreen(
                            tenants = tenants,
                            payments = rentalPayments,
                            preferences = preferences,
                            onSaveTenant = viewModel::saveTenant,
                            onDeleteTenant = viewModel::deleteTenant,
                            onRecordPayment = viewModel::recordRentPayment,
                            onDeletePayment = viewModel::deleteRentPayment
                        )
                    }

                    composable(AppRoutes.ANALYTICS) {
                        AnalyticsScreen(
                            accounts = accounts,
                            portfolio = portfolio,
                            transactions = transactions,
                            expenseCategories = expenseCategories,
                            incomeCategories = incomeCategories,
                            preferences = preferences,
                            onEditTransaction = { editingTx = it }
                        )
                    }

                    composable(AppRoutes.MORE) {
                        MoreHubScreen(
                            pendingExpenseCount = pendingReasons.size,
                            accountCount = accounts.size,
                            onNavigate = { route ->
                                if (PrimaryTabs.any { it.route == route }) {
                                    navigateTopTab(route)
                                } else {
                                    navController.navigate(route)
                                }
                            }
                        )
                    }

                    composable(AppRoutes.RECIPIENTS) {
                        RecipientsAndMemoryScreen(
                            recipients = recipients,
                            senders = senders,
                            reasonHistory = reasonHistory,
                            preferences = preferences,
                            onUpdateReasonHistory = viewModel::updateReasonHistory,
                            onDeleteReasonHistory = viewModel::deleteReasonHistory,
                            onUpdateRecipient = viewModel::updateRecipientNotes,
                            onUpdateSender = viewModel::updateSenderNotes
                        )
                    }

                    composable(AppRoutes.EXPENSE_CATEGORIES) {
                        ExpenseCategoriesScreen(
                            categories = expenseCategories,
                            subcategories = expenseSubcategories,
                            transactions = transactions,
                            preferences = preferences,
                            onAddCategory = viewModel::addExpenseCategory,
                            onRenameCategory = viewModel::renameExpenseCategory,
                            onDeleteCategory = viewModel::deleteExpenseCategory,
                            onAddSubcategory = viewModel::addExpenseSubcategory,
                            onRenameSubcategory = viewModel::renameExpenseSubcategory,
                            onDeleteSubcategory = viewModel::deleteExpenseSubcategory
                        )
                    }

                    composable(AppRoutes.INCOME_CATEGORIES) {
                        IncomeCategoriesScreen(
                            categories = incomeCategories,
                            transactions = transactions,
                            preferences = preferences,
                            onAddCategory = viewModel::addIncomeCategory,
                            onRenameCategory = viewModel::renameIncomeCategory,
                            onDeleteCategory = viewModel::deleteIncomeCategory
                        )
                    }

                    composable(AppRoutes.REPORTS) {
                        ReportsAndExportScreen(
                            reports = reports,
                            accounts = accounts,
                            additionalRecords = additionalRecords,
                            transactions = transactions,
                            incomeCategories = incomeCategories,
                            expenseCategories = expenseCategories,
                            preferences = preferences,
                            excelPreview = excelPreview,
                            importPreview = importPreview,
                            isBusy = isBusy,
                            onSaveAdditionalRecord = viewModel::saveAdditionalRecord,
                            onDeleteAdditionalRecord = viewModel::deleteAdditionalRecord,
                            onPreviewReport = { scope, period, cal, startMs, endMs, acctId, typeFilter ->
                                viewModel.buildExcelPreview(
                                    reportType = scope,
                                    period = period,
                                    calendarSystem = cal,
                                    customStartMillis = startMs,
                                    customEndMillis = endMs,
                                    bankFilterAccountId = acctId,
                                    typeFilter = typeFilter
                                )
                            },
                            onConfirmExportSnapshot = { snapshot, onGen ->
                                viewModel.exportConfirmedPreview(snapshot, onGenerated = onGen)
                            },
                            onDismissExcelPreview = viewModel::dismissExcelPreview,
                            onSaveFileToUri = viewModel::copyFileToUri,
                            onDeleteReport = viewModel::deleteReport,
                            onPickExcelForImport = viewModel::analyzeExcelWorkbookUri,
                            onConfirmImport = viewModel::confirmWorkbookImport,
                            onDismissImportPreview = viewModel::dismissImportPreview
                        )
                    }

                    composable(AppRoutes.SMS_HUB) {
                        SmsHubScreen(
                            accounts = accounts,
                            preferences = preferences,
                            isBusy = isBusy,
                            onToggleAutoDetect = viewModel::setSmsAutoDetect,
                            onToggleNotifications = viewModel::setNotificationsEnabled,
                            onToggleAskReasons = viewModel::setAskTransactionReasonEnabled,
                            onScanInbox = { viewModel.scanDeviceSmsInbox(forceFullScan = true) },
                            onProcessManualSms = { sender, body ->
                                viewModel.processManualSms(sender, body, triggerNotification = true)
                            }
                        )
                    }

                    composable(AppRoutes.SETTINGS) {
                        SettingsScreen(
                            preferences = preferences,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetCalendarSystem = viewModel::setCalendarSystem,
                            onSetLanguage = viewModel::setLanguage,
                            onSetCurrency = viewModel::setCurrencyCode,
                            onSetOpeningBalance = viewModel::setOpeningBalance,
                            onExportBackup = viewModel::exportJsonBackupToUri,
                            onRestoreBackup = viewModel::restoreJsonBackupFromUri
                        )
                    }
                }
            }
        }
    }

    // Global Interactive Transaction Reason Dialog (Incoming & Outgoing, Add or Edit)
    activeReasonTx?.let { tx ->
        ConfirmExpenseReasonDialog(
            transaction = tx,
            suggestions = activeReasonSuggestions,
            smartSuggestions = activeSmartSuggestions,
            expenseCategories = expenseCategories,
            expenseSubcategories = expenseSubcategories,
            incomeCategories = incomeCategories,
            currencyCode = tx.currency.ifBlank { preferences.currencyCode },
            onDismiss = viewModel::dismissReasonSelection,
            onSkipLater = { viewModel.skipTransactionReason(tx.id) },
            onConfirm = { catId, subId, reasonText, notes, manualRecipient ->
                viewModel.confirmTransactionReason(tx.id, catId, subId, reasonText, notes, manualRecipient)
            }
        )
    }

    // Global Add / Edit Transaction Dialog
    if (showAddTxDialog || editingTx != null) {
        AddEditTransactionDialog(
            initialType = addTxDefaultType,
            existing = editingTx,
            accounts = accounts,
            incomeCategories = incomeCategories,
            expenseCategories = expenseCategories,
            expenseSubcategories = expenseSubcategories,
            onDismiss = { showAddTxDialog = false; editingTx = null },
            onDelete = editingTx?.let { tx ->
                { id ->
                    viewModel.deleteTransaction(id)
                    editingTx = null
                }
            },
            onRequestLinkTransfer = { tx ->
                editingTx = null
                linkingTx = tx
            },
            onRequestUnlinkTransfer = { id ->
                viewModel.unlinkInternalTransfer(id)
                editingTx = null
            },
            onSave = { type, amount, counterparty, catId, subId, reason, notes, ref, accountId, isInternal ->
                val cur = editingTx
                if (cur == null) {
                    viewModel.addManualTransaction(type, amount, counterparty, catId, subId, reason, notes, ref, accountId, isInternal)
                } else {
                    viewModel.updateExistingTransaction(cur, type, amount, counterparty, catId, subId, reason, notes, ref, accountId, isInternal)
                }
                showAddTxDialog = false
                editingTx = null
            }
        )
    }

    linkingTx?.let { sourceTx ->
        ManualTransferLinkDialog(
            sourceTx = sourceTx,
            calendarSystem = preferences.calendarSystem,
            loadCandidates = viewModel::loadManualTransferLinkCandidates,
            onDismiss = { linkingTx = null },
            onSelectPartner = { partnerId ->
                viewModel.linkTransactionsAsTransfer(sourceTx.id, partnerId)
                linkingTx = null
            }
        )
    }
}
