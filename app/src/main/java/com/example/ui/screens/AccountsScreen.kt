package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.InstitutionKind
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.AccountType
import com.example.data.db.BalanceSource
import com.example.data.db.UserPreferenceEntity
import com.example.domain.PortfolioSummary
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DiscoveredAccountsFilter { ACTIVE, HIDDEN }

@Composable
fun AccountsScreen(
    accounts: List<AccountEntity>,
    portfolio: PortfolioSummary,
    preferences: UserPreferenceEntity,
    isBusy: Boolean,
    onScanInbox: (forceFullScan: Boolean) -> Unit,
    onOpenSmsHub: () -> Unit,
    onSaveAccount: (AccountEntity) -> Unit,
    onUpdateManualBalance: (accountId: Long, newBalance: Double, currency: String) -> Unit,
    onToggleIncludeInTotal: (accountId: Long, include: Boolean) -> Unit,
    onToggleStatus: (accountId: Long, newStatus: String) -> Unit,
    onSetPrimary: (accountId: Long) -> Unit,
    onDeleteAccount: (accountId: Long) -> Unit
) {
    val context = LocalContext.current
    fun checkReadSms() = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_SMS
    ) == PackageManager.PERMISSION_GRANTED

    var hasReadSms by remember { mutableStateOf(checkReadSms()) }
    var activeFilter by remember { mutableStateOf(DiscoveredAccountsFilter.ACTIVE) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var manualBalanceTarget by remember { mutableStateOf<AccountEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<AccountEntity?>(null) }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.READ_SMS] ?: checkReadSms()
        hasReadSms = granted
        if (granted) {
            onScanInbox(true)
        }
    }

    val selectedAccount = remember(accounts, selectedAccountId) {
        selectedAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
    }

    val activeAccounts = remember(accounts) {
        accounts.filter { it.accountStatus == AccountStatus.ACTIVE }
    }
    val hiddenAccounts = remember(accounts) {
        accounts.filter { it.accountStatus != AccountStatus.ACTIVE }
    }
    val visibleAccounts = if (activeFilter == DiscoveredAccountsFilter.HIDDEN && hiddenAccounts.isNotEmpty()) {
        hiddenAccounts
    } else {
        activeAccounts
    }
    val bankAccounts = remember(visibleAccounts) {
        visibleAccounts.filter { it.institutionKind != InstitutionKind.WALLET }
    }
    val walletAccounts = remember(visibleAccounts) {
        visibleAccounts.filter { it.institutionKind == InstitutionKind.WALLET }
    }

    val lastScanLabel = remember(preferences.lastSmsSyncMillis) {
        if (preferences.lastSmsSyncMillis > 0L) {
            "Last SMS check: ${SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(preferences.lastSmsSyncMillis))}"
        } else {
            "Local on-device discovery • No SMS uploaded"
        }
    }

    fun triggerDiscovery(forceFullScan: Boolean) {
        if (checkReadSms()) {
            hasReadSms = true
            onScanInbox(forceFullScan)
        } else {
            smsPermLauncher.launch(
                arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
            )
        }
    }

    if (selectedAccount != null) {
        AccountDetailsScreen(
            account = selectedAccount,
            onBack = { selectedAccountId = null },
            onEdit = { editingAccount = selectedAccount },
            onUpdateBalance = { manualBalanceTarget = selectedAccount },
            onToggleIncludeInTotal = { onToggleIncludeInTotal(selectedAccount.id, it) },
            onToggleHidden = {
                val next = if (selectedAccount.accountStatus == AccountStatus.HIDDEN) {
                    AccountStatus.ACTIVE
                } else {
                    AccountStatus.HIDDEN
                }
                onToggleStatus(selectedAccount.id, next)
            },
            onSetPrimary = { onSetPrimary(selectedAccount.id) },
            onDelete = { deleteTarget = selectedAccount }
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("accounts_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "My Accounts",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap any account card for details and management",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Automatic SMS Discovery Status & Sync Controls
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activeAccounts.isEmpty()) {
                                        "Automatic SMS Discovery"
                                    } else {
                                        "${activeAccounts.size} Discovered Institution${if (activeAccounts.size == 1) "" else "s"}"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = lastScanLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                BadgePill(
                                    text = if (hasReadSms) "SMS Ready" else "Permission Off",
                                    color = if (hasReadSms) EmeraldIncome else AmberPending
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { triggerDiscovery(forceFullScan = accounts.isEmpty()) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("discover_sms_accounts_button")
                            ) {
                                Icon(
                                    imageVector = if (hasReadSms) Icons.Rounded.Sync else Icons.Rounded.Sms,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        !hasReadSms -> "Discover from SMS"
                                        accounts.isEmpty() -> "Scan Device SMS"
                                        else -> "Sync New SMS"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (hasReadSms && accounts.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { triggerDiscovery(forceFullScan = true) },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("rescan_full_sms_button")
                                ) {
                                    Text("Full Rescan", maxLines = 1)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onOpenSmsHub,
                                    modifier = Modifier.testTag("open_sms_hub_from_accounts")
                                ) {
                                    Text("Paste SMS", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Active / Hidden filter chips (only shown when the user has manually hidden discovered institutions)
            if (hiddenAccounts.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeFilter == DiscoveredAccountsFilter.ACTIVE,
                            onClick = { activeFilter = DiscoveredAccountsFilter.ACTIVE },
                            label = { Text("Active (${activeAccounts.size})") },
                            modifier = Modifier.testTag("filter_active_accounts_chip")
                        )
                        FilterChip(
                            selected = activeFilter == DiscoveredAccountsFilter.HIDDEN,
                            onClick = { activeFilter = DiscoveredAccountsFilter.HIDDEN },
                            label = { Text("Hidden (${hiddenAccounts.size})") },
                            modifier = Modifier.testTag("filter_hidden_accounts_chip")
                        )
                    }
                }
            }

            // Consolidated Multi-Currency Balance Strip
            if (activeFilter == DiscoveredAccountsFilter.ACTIVE && portfolio.currencyTotals.isNotEmpty()) {
                item {
                    SectionCard(
                        title = "Included Portfolio Balance",
                        subtitle = "${portfolio.includedAccountCount} active account(s) included • Grouped strictly by currency"
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            portfolio.currencyTotals.forEach { ct ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${ct.currency} (${ct.accountCount} acct)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatCurrency(ct.totalBalance, ct.currency),
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (accounts.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.AccountBalance,
                        title = "No Banks or Wallets Discovered Yet",
                        subtitle = "BirrFlow automatically discovers only the Ethiopian banks and digital wallets found in your device SMS messages—never cluttering your screen with banks you don't use. All SMS reading happens 100% locally on your phone.",
                        actionLabel = if (hasReadSms) "Scan Device SMS Now" else "Discover from Device SMS",
                        onAction = { triggerDiscovery(forceFullScan = true) }
                    )
                }
            } else if (visibleAccounts.isEmpty() && activeFilter == DiscoveredAccountsFilter.ACTIVE) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.VisibilityOff,
                        title = "All Discovered Accounts Are Hidden",
                        subtitle = "You have ${hiddenAccounts.size} hidden institution(s). Switch to the Hidden tab above to restore any bank or wallet at any time.",
                        actionLabel = "View Hidden Institutions",
                        onAction = { activeFilter = DiscoveredAccountsFilter.HIDDEN }
                    )
                }
            } else {
                if (bankAccounts.isNotEmpty()) {
                    item {
                        Text(
                            text = if (activeFilter == DiscoveredAccountsFilter.HIDDEN) {
                                "Hidden Bank Accounts (${bankAccounts.size})"
                            } else {
                                "Discovered Bank Accounts (${bankAccounts.size})"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(bankAccounts, key = { it.id }) { acct ->
                        SimplifiedAccountCard(
                            account = acct,
                            onOpenDetails = { selectedAccountId = acct.id },
                            onToggleInclude = { onToggleIncludeInTotal(acct.id, it) }
                        )
                    }
                }

                if (walletAccounts.isNotEmpty()) {
                    item {
                        Text(
                            text = if (activeFilter == DiscoveredAccountsFilter.HIDDEN) {
                                "Hidden Digital Wallets (${walletAccounts.size})"
                            } else {
                                "Discovered Digital Wallets (${walletAccounts.size})"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(walletAccounts, key = { it.id }) { acct ->
                        SimplifiedAccountCard(
                            account = acct,
                            onOpenDetails = { selectedAccountId = acct.id },
                            onToggleInclude = { onToggleIncludeInTotal(acct.id, it) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    editingAccount?.let { existing ->
        EditDiscoveredAccountDialog(
            existing = existing,
            onDismiss = { editingAccount = null },
            onSave = { updated ->
                onSaveAccount(updated)
                editingAccount = null
            }
        )
    }

    manualBalanceTarget?.let { acct ->
        QuickManualBalanceDialog(
            account = acct,
            onDismiss = { manualBalanceTarget = null },
            onConfirm = { newBal, curr ->
                onUpdateManualBalance(acct.id, newBal, curr)
                manualBalanceTarget = null
            }
        )
    }

    deleteTarget?.let { acct ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Remove Account?") },
            text = {
                Text(
                    "Remove \"${acct.institutionName} — ${acct.displayName}\" from your accounts list?\n\n" +
                        "Your historical transactions will be safely preserved and will NOT be deleted."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val removingId = acct.id
                        onDeleteAccount(removingId)
                        deleteTarget = null
                        if (selectedAccountId == removingId) {
                            selectedAccountId = null
                        }
                    }
                ) { Text("Remove Account") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SimplifiedAccountCard(
    account: AccountEntity,
    onOpenDetails: () -> Unit,
    onToggleInclude: (Boolean) -> Unit
) {
    val isHidden = account.accountStatus == AccountStatus.HIDDEN
    val hasBalance = account.currentBalance != null
    val balanceSourceLabel = when {
        !hasBalance -> "Balance Unavailable"
        account.balanceSource == BalanceSource.BANK_REPORTED -> "Verified SMS"
        account.balanceSource == BalanceSource.SMS_DERIVED -> "SMS Synced"
        account.balanceSource == BalanceSource.API_SYNCED -> "API Synced"
        account.balanceSource == BalanceSource.MANUAL -> "Manual"
        account.balanceSource == BalanceSource.ESTIMATED -> "Estimated"
        else -> "Balance Unavailable"
    }
    val balanceSourceColor = when {
        !hasBalance -> AmberPending
        account.balanceSource == BalanceSource.BANK_REPORTED || account.balanceSource == BalanceSource.API_SYNCED -> EmeraldIncome
        account.balanceSource == BalanceSource.MANUAL || account.balanceSource == BalanceSource.SMS_DERIVED -> ElectricBlueBright
        else -> AmberPending
    }
    val syncedText = remember(account.lastSyncedAt) {
        if (account.lastSyncedAt > 0L) {
            SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US).format(Date(account.lastSyncedAt))
        } else {
            "Awaiting SMS sync"
        }
    }
    val hasDistinctNickname = account.nickname.isNotBlank() &&
        !account.nickname.equals(account.institutionName, ignoreCase = true)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("account_card_${account.institutionId}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (account.isPrimary && !isHidden) 1.5.dp else 1.dp,
            color = if (account.isPrimary && !isHidden) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: Logo, Name, Nickname, Masked Number, Chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InstitutionLogo(
                    institutionId = account.institutionId,
                    fallbackName = account.institutionName,
                    size = 48.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = account.institutionName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (account.isPrimary && !isHidden) BadgePill("Primary", ElectricBlueBright)
                        if (isHidden) BadgePill("Hidden", AmberPending)
                    }
                    if (hasDistinctNickname) {
                        Text(
                            text = account.nickname,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (account.maskedAccountNumber.isNotBlank()) {
                        Text(
                            text = account.maskedAccountNumber,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "View account details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Balance & Verification Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val currentBalance = account.currentBalance
                    Text(
                        text = if (currentBalance != null) {
                            formatCurrency(currentBalance, account.currency)
                        } else {
                            "Balance unavailable"
                        },
                        style = if (hasBalance) {
                            MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily)
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (hasBalance) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Currency: ${account.currency}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BadgePill(balanceSourceLabel, balanceSourceColor)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            // Footer: Last sync timestamp & Include in Total switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Synced: $syncedText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!isHidden) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Include in total",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = account.includeInTotal,
                            onCheckedChange = onToggleInclude,
                            modifier = Modifier.testTag("account_include_switch_${account.id}")
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDiscoveredAccountDialog(
    existing: AccountEntity,
    onDismiss: () -> Unit,
    onSave: (AccountEntity) -> Unit
) {
    val institution = EthiopianInstitutionDirectory.findById(existing.institutionId)
    val isWallet = existing.institutionKind == InstitutionKind.WALLET

    var label by remember { mutableStateOf(existing.nickname) }
    var maskedNumber by remember { mutableStateOf(existing.maskedAccountNumber) }
    var accountType by remember { mutableStateOf(existing.accountType) }
    var currency by remember { mutableStateOf(existing.currency) }
    var balanceText by remember { mutableStateOf(existing.currentBalance?.toString().orEmpty()) }
    var includeInTotal by remember { mutableStateOf(existing.includeInTotal) }
    var isPrimary by remember { mutableStateOf(existing.isPrimary) }

    val availableTypes = if (isWallet) {
        listOf(AccountType.MOBILE_WALLET)
    } else {
        listOf(AccountType.SAVINGS, AccountType.CHECKING, AccountType.CURRENT, AccountType.BUSINESS, AccountType.INTEREST_FREE)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InstitutionLogo(institutionId = existing.institutionId, fallbackName = existing.institutionName, size = 36.dp)
                Column {
                    Text("Edit Account", style = MaterialTheme.typography.titleLarge)
                    Text(
                        institution?.officialName ?: existing.institutionName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Account Nickname / Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_label_input")
                )
                OutlinedTextField(
                    value = maskedNumber,
                    onValueChange = { maskedNumber = it },
                    label = { Text("Masked Account / Phone Suffix") },
                    placeholder = { Text("e.g., 1********6587") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Account Type", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    availableTypes.forEach { t ->
                        FilterChip(
                            selected = accountType == t,
                            onClick = { accountType = t },
                            label = { Text(t.replace('_', ' '), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text("Currency", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ETB", "USD", "EUR").forEach { c ->
                        FilterChip(
                            selected = currency == c,
                            onClick = { currency = c },
                            label = { Text(c) }
                        )
                    }
                }
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("Current Balance ($currency, Optional)") },
                    placeholder = { Text("Leave blank if unavailable") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_balance_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Include in Total Balance", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includeInTotal, onCheckedChange = { includeInTotal = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Set as Primary Account", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isPrimary, onCheckedChange = { isPrimary = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedBal = balanceText.replace(",", "").trim().toDoubleOrNull()
                    val balChanged = parsedBal != existing.currentBalance
                    val source = when {
                        parsedBal == null -> BalanceSource.UNKNOWN
                        balChanged -> BalanceSource.MANUAL
                        else -> existing.balanceSource
                    }
                    onSave(
                        existing.copy(
                            nickname = label.trim().ifBlank { existing.institutionName },
                            maskedAccountNumber = maskedNumber.trim(),
                            accountType = accountType,
                            currency = currency,
                            currentBalance = parsedBal,
                            balanceSource = source,
                            lastSyncedAt = if (parsedBal != null && balChanged) {
                                System.currentTimeMillis()
                            } else {
                                existing.lastSyncedAt
                            },
                            includeInTotal = includeInTotal,
                            isPrimary = isPrimary
                        )
                    )
                },
                modifier = Modifier.testTag("save_account_button")
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun QuickManualBalanceDialog(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var balanceText by remember { mutableStateOf(account.currentBalance?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update ${account.institutionName} Balance") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter the latest verified balance for ${account.displayName}. This marks the balance source as Manual until a newer bank/wallet SMS arrives.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("Verified Balance (${account.currency})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("quick_balance_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = balanceText.replace(",", "").trim().toDoubleOrNull()
                    if (v != null && v >= 0.0) {
                        onConfirm(v, account.currency)
                    }
                }
            ) { Text("Save Balance") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
