package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.InternalTransferEngine
import com.example.domain.InternalTransferRecord
import com.example.domain.PortfolioSummary
import com.example.domain.StatementDirectionInfo
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.SectionCard
import com.example.ui.components.TransactionRowItem
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily

private enum class LedgerViewMode {
    LEDGER,
    STATEMENTS,
    TRANSFERS
}

@Composable
fun TransactionsScreen(
    fixedTypeFilter: String? = null,
    title: String = "Transactions Ledger",
    accounts: List<AccountEntity> = emptyList(),
    portfolio: PortfolioSummary = PortfolioSummary(),
    transactions: List<TransactionEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    preferences: UserPreferenceEntity,
    onAddClick: (defaultType: String) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onConfirmReason: (TransactionEntity) -> Unit,
    loadLinkCandidates: suspend (Long) -> List<TransactionEntity> = { emptyList() },
    onLinkTransfer: (txIdA: Long, txIdB: Long) -> Unit = { _, _ -> },
    onUnlinkTransfer: (Long) -> Unit = {}
) {
    var viewMode by remember { mutableStateOf(LedgerViewMode.LEDGER) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember(fixedTypeFilter) { mutableStateOf(fixedTypeFilter) }
    var selectedSource by remember { mutableStateOf<String?>(null) }
    var selectedStatus by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var onlyInternalTransfers by remember { mutableStateOf(false) }
    var linkingTx by remember { mutableStateOf<TransactionEntity?>(null) }

    val txByIdAll = remember(transactions) {
        transactions.filter { it.status != TransactionStatus.FAILED }.associateBy { it.id }
    }

    val filtered = remember(
        transactions, searchQuery, selectedType, selectedSource, selectedStatus,
        selectedCategory, selectedAccountId, onlyInternalTransfers
    ) {
        transactions.filter { tx ->
            if (tx.status == TransactionStatus.FAILED) return@filter false
            if (onlyInternalTransfers && !tx.isInternalTransfer) return@filter false
            if (selectedAccountId != null && tx.accountId != selectedAccountId) return@filter false
            if (selectedType != null && tx.type != selectedType) return@filter false
            if (selectedSource != null) {
                if (selectedSource == "SMS_ALL") {
                    if (!TransactionSource.isSmsSource(tx.source)) return@filter false
                } else if (tx.source != selectedSource) {
                    return@filter false
                }
            }
            if (selectedStatus != null && tx.status != selectedStatus) return@filter false
            if (selectedCategory != null && tx.categoryNameSnapshot != selectedCategory) return@filter false
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim()
                val dir = InternalTransferEngine.resolveDirection(tx, accounts, txByIdAll)
                val matches = tx.counterpartyName.contains(q, ignoreCase = true) ||
                    tx.bankName.contains(q, ignoreCase = true) ||
                    tx.categoryNameSnapshot.contains(q, ignoreCase = true) ||
                    tx.subcategoryNameSnapshot.contains(q, ignoreCase = true) ||
                    tx.reasonText.contains(q, ignoreCase = true) ||
                    tx.referenceNumber.contains(q, ignoreCase = true) ||
                    tx.notes.contains(q, ignoreCase = true) ||
                    dir.sendingInstitution.contains(q, ignoreCase = true) ||
                    dir.receivingInstitution.contains(q, ignoreCase = true) ||
                    dir.description.contains(q, ignoreCase = true)
                if (!matches) return@filter false
            }
            true
        }
    }

    val transferRecords = remember(transactions, accounts, selectedAccountId, searchQuery) {
        val allTransfers = InternalTransferEngine.buildInternalTransferRecords(transactions, accounts)
        allTransfers.filter { rec ->
            if (selectedAccountId != null) {
                val matchOut = rec.outgoingTx?.accountId == selectedAccountId
                val matchIn = rec.incomingTx?.accountId == selectedAccountId
                if (!matchOut && !matchIn) return@filter false
            }
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim()
                rec.fromInstitution.contains(q, ignoreCase = true) ||
                    rec.toInstitution.contains(q, ignoreCase = true) ||
                    rec.referenceNumber.contains(q, ignoreCase = true) ||
                    rec.fromAccount.contains(q, ignoreCase = true) ||
                    rec.toAccount.contains(q, ignoreCase = true)
            } else true
        }
    }

    val externalFiltered = remember(filtered) { filtered.filter { !it.isInternalTransfer } }
    val totalIn = remember(externalFiltered) { externalFiltered.filter { it.type == TransactionType.INCOME }.sumOf { it.amount } }
    val totalOut = remember(externalFiltered) { externalFiltered.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount } }

    val selectedAccount = remember(accounts, selectedAccountId) {
        accounts.firstOrNull { it.id == selectedAccountId }
    }
    val summaryBalanceText = remember(selectedAccount, portfolio, preferences.currencyCode) {
        when {
            selectedAccount != null ->
                selectedAccount.currentBalance?.let { formatCurrency(it, selectedAccount.currency) } ?: "—"
            else ->
                portfolio.primaryCurrencyTotal(preferences.currencyCode)?.let { formatCurrency(it.totalBalance, it.currency) } ?: "—"
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onAddClick(fixedTypeFilter ?: TransactionType.EXPENSE) },
                modifier = Modifier.testTag("ledger_add_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add transaction")
            }
        }
    ) { innerPad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding()),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (viewMode == LedgerViewMode.TRANSFERS) {
                            "${transferRecords.size} internal transfer(s) tracked across your accounts"
                        } else {
                            "${filtered.size} matching transaction(s)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // View Mode Switcher (Ledger / Statements / Transfers)
            if (fixedTypeFilter == null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = viewMode == LedgerViewMode.LEDGER,
                            onClick = { viewMode = LedgerViewMode.LEDGER },
                            label = { Text("Ledger") },
                            modifier = Modifier.testTag("view_mode_ledger")
                        )
                        FilterChip(
                            selected = viewMode == LedgerViewMode.STATEMENTS,
                            onClick = { viewMode = LedgerViewMode.STATEMENTS },
                            label = { Text("Statements") },
                            modifier = Modifier.testTag("view_mode_statements")
                        )
                        FilterChip(
                            selected = viewMode == LedgerViewMode.TRANSFERS,
                            onClick = { viewMode = LedgerViewMode.TRANSFERS },
                            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Transfers (${transferRecords.size})") },
                            modifier = Modifier.testTag("view_mode_transfers")
                        )
                    }
                }
            }

            // Summary strip
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (fixedTypeFilter != TransactionType.EXPENSE) {
                            Column {
                                Text("Income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    formatCurrency(totalIn, selectedAccount?.currency ?: preferences.currencyCode),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = EmeraldIncome,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (fixedTypeFilter != TransactionType.INCOME) {
                            Column {
                                Text("Expenses", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    formatCurrency(totalOut, selectedAccount?.currency ?: preferences.currencyCode),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = CoralExpense,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (fixedTypeFilter == null) {
                            Column {
                                Text(
                                    selectedAccount?.institutionName?.take(14) ?: "Total Balance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    summaryBalanceText,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("ledger_balance_value")
                                )
                            }
                        }
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search bank, wallet, recipient, category, ref...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_search_input")
                )
            }

            // Bank / Wallet Account Filter Chips
            if (accounts.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedAccountId == null,
                                onClick = { selectedAccountId = null },
                                label = { Text("All Accounts") }
                            )
                        }
                        items(accounts, key = { it.id }) { acct ->
                            FilterChip(
                                selected = selectedAccountId == acct.id,
                                onClick = { selectedAccountId = if (selectedAccountId == acct.id) null else acct.id },
                                leadingIcon = {
                                    InstitutionLogo(
                                        institutionId = acct.institutionId,
                                        fallbackName = acct.institutionName,
                                        size = 18.dp
                                    )
                                },
                                label = { Text("${acct.institutionName.take(16)} (${acct.currency})") }
                            )
                        }
                    }
                }
            }

            // Type / Status / Source Filter Chips (Ledger & Statements modes)
            if (viewMode != LedgerViewMode.TRANSFERS) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (fixedTypeFilter == null) {
                            item {
                                FilterChip(
                                    selected = selectedType == null,
                                    onClick = { selectedType = null; selectedCategory = null },
                                    label = { Text("All") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedType == TransactionType.INCOME,
                                    onClick = { selectedType = TransactionType.INCOME; selectedCategory = null },
                                    label = { Text("Income / ገቢ") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedType == TransactionType.EXPENSE,
                                    onClick = { selectedType = TransactionType.EXPENSE; selectedCategory = null },
                                    label = { Text("Expenses / ወጪ") }
                                )
                            }
                        }
                        item {
                            FilterChip(
                                selected = selectedStatus == TransactionStatus.PENDING_REASON,
                                onClick = {
                                    selectedStatus = if (selectedStatus == TransactionStatus.PENDING_REASON) null else TransactionStatus.PENDING_REASON
                                },
                                label = { Text("Pending Reason") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = onlyInternalTransfers,
                                onClick = { onlyInternalTransfers = !onlyInternalTransfers },
                                label = { Text("Internal Transfers") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedSource == "SMS_ALL",
                                onClick = {
                                    selectedSource = if (selectedSource == "SMS_ALL") null else "SMS_ALL"
                                },
                                label = { Text("Bank/Wallet SMS") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedSource == TransactionSource.EXCEL_IMPORT,
                                onClick = {
                                    selectedSource = if (selectedSource == TransactionSource.EXCEL_IMPORT) null else TransactionSource.EXCEL_IMPORT
                                },
                                label = { Text("Excel Imported") }
                            )
                        }
                    }
                }

                // Category quick filters
                val catsToShow = when (selectedType) {
                    TransactionType.INCOME -> incomeCategories.map { it.name }
                    TransactionType.EXPENSE -> expenseCategories.map { it.name }
                    else -> emptyList()
                }
                if (catsToShow.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    label = { Text("All Categories") }
                                )
                            }
                            items(catsToShow) { catName ->
                                FilterChip(
                                    selected = selectedCategory == catName,
                                    onClick = { selectedCategory = if (selectedCategory == catName) null else catName },
                                    label = { Text(catName) }
                                )
                            }
                        }
                    }
                }
            }

            when (viewMode) {
                LedgerViewMode.TRANSFERS -> {
                    if (transferRecords.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.SwapHoriz,
                                title = "No Internal Transfers Yet",
                                subtitle = "Transfers between your own banks and wallets (such as CBE → Telebirr) are matched automatically when unambiguous. Unidentified external institutions are labeled automatically as \"Other Bank\"."
                            )
                        }
                    } else {
                        items(transferRecords, key = { it.primaryId }) { rec ->
                            InternalTransferCard(
                                record = rec,
                                calendarSystem = preferences.calendarSystem,
                                onUnlink = { onUnlinkTransfer(rec.primaryId) }
                            )
                        }
                    }
                }

                LedgerViewMode.STATEMENTS -> {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.ReceiptLong,
                                title = "No matching statements",
                                subtitle = "Try clearing filters or tap + to record a transaction manually."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { tx ->
                            val dir = remember(tx, accounts, txByIdAll) {
                                InternalTransferEngine.resolveDirection(tx, accounts, txByIdAll)
                            }
                            StatementRowCard(
                                transaction = tx,
                                direction = dir,
                                calendarSystem = preferences.calendarSystem,
                                currencyCode = preferences.currencyCode,
                                onClick = { onEditTransaction(tx) },
                                onConfirmReasonClick = if (tx.needsReason || tx.isSkippedReason) {
                                    { onConfirmReason(tx) }
                                } else null,
                                onLinkTransferClick = if (!tx.isInternalTransfer) {
                                    { linkingTx = tx }
                                } else null,
                                onUnlinkTransferClick = if (tx.isInternalTransfer) {
                                    { onUnlinkTransfer(tx.id) }
                                } else null
                            )
                        }
                    }
                }

                LedgerViewMode.LEDGER -> {
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.ReceiptLong,
                                title = "No matching transactions",
                                subtitle = "Try clearing filters or tap + to record a transaction manually."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { tx ->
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
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    linkingTx?.let { sourceTx ->
        ManualTransferLinkDialog(
            sourceTx = sourceTx,
            calendarSystem = preferences.calendarSystem,
            loadCandidates = loadLinkCandidates,
            onDismiss = { linkingTx = null },
            onSelectPartner = { partnerId ->
                onLinkTransfer(sourceTx.id, partnerId)
                linkingTx = null
            }
        )
    }
}

@Composable
private fun StatementRowCard(
    transaction: TransactionEntity,
    direction: StatementDirectionInfo,
    calendarSystem: String,
    currencyCode: String,
    onClick: () -> Unit,
    onConfirmReasonClick: (() -> Unit)?,
    onLinkTransferClick: (() -> Unit)?,
    onUnlinkTransferClick: (() -> Unit)?
) {
    val isTransfer = direction.isInternalTransfer
    var showAuditSms by remember(transaction.id) { mutableStateOf(false) }
    val isIncome = transaction.type == TransactionType.INCOME
    val accent = when {
        isTransfer -> ElectricBlueBright
        isIncome -> EmeraldIncome
        else -> CoralExpense
    }
    val dateStr = EthiopianCalendar.formatDateForSystem(
        epochMillis = transaction.timestampEpochMillis,
        useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN,
        ethYear = transaction.ethiopianYear.takeIf { it > 0 },
        ethMonth = transaction.ethiopianMonth.takeIf { it in 1..13 },
        ethDay = transaction.ethiopianDay.takeIf { it in 1..30 }
    )
    val txCurrency = transaction.currency.ifBlank { currencyCode }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("statement_row_${transaction.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isTransfer) ElectricBlueBright.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BadgePill(direction.transactionTypeLabel, accent)
                    Text(
                        text = "$dateStr${if (transaction.timeString.isNotBlank()) " • ${transaction.timeString}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatCurrency(transaction.amount, txCurrency),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = direction.description,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InstitutionLogo(
                            institutionId = null,
                            fallbackName = direction.sendingInstitution,
                            size = 20.dp
                        )
                        Text(
                            text = "FROM: ${direction.sendingInstitution}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isTransfer) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isTransfer) ElectricBlueBright else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InstitutionLogo(
                            institutionId = null,
                            fallbackName = direction.receivingInstitution,
                            size = 20.dp
                        )
                        Text(
                            text = "TO: ${direction.receivingInstitution}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isTransfer) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isTransfer) ElectricBlueBright else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Reason / Category: ${direction.reasonOrCategory}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Ref: ${direction.reference}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    if (transaction.debugSmsRedacted.isNotBlank()) {
                        TextButton(
                            onClick = { showAuditSms = !showAuditSms },
                            modifier = Modifier.testTag("statement_audit_sms_btn_${transaction.id}")
                        ) {
                            Icon(Icons.Rounded.Sms, contentDescription = "Toggle audit SMS", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(if (showAuditSms) "Hide SMS" else "SMS", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (onConfirmReasonClick != null) {
                        TextButton(onClick = onConfirmReasonClick) {
                            Text("Reason", color = AmberPending, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (onLinkTransferClick != null) {
                        TextButton(
                            onClick = onLinkTransferClick,
                            modifier = Modifier.testTag("link_transfer_btn_${transaction.id}")
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Link", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (onUnlinkTransferClick != null) {
                        TextButton(onClick = onUnlinkTransferClick) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Unlink", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showAuditSms && transaction.debugSmsRedacted.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(14.dp), tint = ElectricBlueBright)
                        Text(transaction.debugSmsRedacted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun InternalTransferCard(
    record: InternalTransferRecord,
    calendarSystem: String,
    onUnlink: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val dateStr = EthiopianCalendar.formatDateForSystem(
        epochMillis = record.timestampMillis,
        useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN
    )
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("internal_transfer_card_${record.primaryId}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ElectricBlueBright.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(record.status, if (record.isPaired) EmeraldIncome else AmberPending)
                    BadgePill(record.matchMethod, ElectricBlueBright)
                }
                Text(
                    text = formatCurrency(record.amount, record.currency),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                    color = ElectricBlueBright,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ElectricBlueBright.copy(alpha = 0.08f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InstitutionLogo(
                            institutionId = record.outgoingTx?.institutionId,
                            fallbackName = record.fromInstitution,
                            size = 28.dp
                        )
                        Column {
                            Text(
                                text = "FROM: ${record.fromInstitution}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Account: ${record.fromAccount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InstitutionLogo(
                            institutionId = record.incomingTx?.institutionId,
                            fallbackName = record.toInstitution,
                            size = 28.dp
                        )
                        Column {
                            Text(
                                text = "TO: ${record.toInstitution}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Account: ${record.toAccount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$dateStr${if (record.timeString.isNotBlank()) " ${record.timeString}" else ""} • Ref: ${record.referenceNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    if (record.associatedSmsRecords.isNotEmpty()) {
                        TextButton(onClick = { expanded = !expanded }) {
                            Icon(
                                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle SMS records",
                                modifier = Modifier.size(16.dp)
                            )
                            Text("SMS (${record.associatedSmsRecords.size})", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    TextButton(onClick = onUnlink) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Unlink", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    record.associatedSmsRecords.forEach { sms ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(14.dp), tint = ElectricBlueBright)
                                Text(sms, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManualTransferLinkDialog(
    sourceTx: TransactionEntity,
    calendarSystem: String,
    loadCandidates: suspend (Long) -> List<TransactionEntity>,
    onDismiss: () -> Unit,
    onSelectPartner: (Long) -> Unit
) {
    var candidates by remember(sourceTx.id) { mutableStateOf<List<TransactionEntity>>(emptyList()) }
    var loaded by remember(sourceTx.id) { mutableStateOf(false) }

    LaunchedEffect(sourceTx.id) {
        candidates = loadCandidates(sourceTx.id)
        loaded = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link Internal Transfer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Optional: pair this ${if (sourceTx.type == TransactionType.EXPENSE) "outgoing" else "incoming"} ${InternalTransferEngine.resolveInstitutionDisplayName(sourceTx.institutionId, sourceTx.bankName)} record (${formatCurrency(sourceTx.amount, sourceTx.currency)}) with another recorded transaction between your own accounts. Unidentified external banks are automatically labeled \"Other Bank\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!loaded) {
                    Text("Searching matching records…", style = MaterialTheme.typography.bodySmall)
                } else if (candidates.isEmpty()) {
                    Text(
                        "No opposite-direction unlinked transactions found in ${sourceTx.currency}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    candidates.take(20).forEach { cand ->
                        val dateStr = EthiopianCalendar.formatDateForSystem(
                            epochMillis = cand.timestampEpochMillis,
                            useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN
                        )
                        val sameRef = sourceTx.referenceNumber.isNotBlank() &&
                            cand.referenceNumber.equals(sourceTx.referenceNumber, ignoreCase = true)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectPartner(cand.id) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (sameRef) EmeraldIncome else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                InstitutionLogo(
                                    institutionId = cand.institutionId,
                                    fallbackName = cand.bankName,
                                    size = 32.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${cand.bankName} • ${cand.displayCounterpartyName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "$dateStr • Ref: ${cand.referenceNumber.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (sameRef) {
                                        BadgePill("Exact Ref Match", EmeraldIncome)
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(onClick = { onSelectPartner(cand.id) }) {
                                    Text(formatCurrency(cand.amount, cand.currency), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
