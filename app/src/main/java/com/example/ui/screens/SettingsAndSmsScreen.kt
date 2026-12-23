package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.HomeWork
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.SmsSupportLevel
import com.example.data.db.AppLanguage
import com.example.data.db.CalendarSystem
import com.example.data.db.ThemeMode
import com.example.data.db.UserPreferenceEntity
import com.example.ui.components.BadgePill
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.SectionCard
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome

/**
 * BirrFlow Finance Hub giving 1-tap navigation to all personal finance modules.
 */
@Composable
fun MoreHubScreen(
    pendingExpenseCount: Int,
    accountCount: Int = 0,
    onNavigate: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text("More", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Accounts, tracking, categories, reports & settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            HubSectionHeader("Tracking")
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.CheckCircle,
                accent = AmberPending,
                title = "Pending Reasons",
                subtitle = "Review or skip uncategorized transactions",
                badge = if (pendingExpenseCount > 0) "$pendingExpenseCount pending" else "All done",
                onClick = { onNavigate("pending_reasons") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.AccountBalance,
                accent = ElectricBlueBright,
                title = "Banks & Wallets",
                subtitle = "Manage discovered bank and wallet accounts",
                badge = if (accountCount > 0) "$accountCount active" else null,
                onClick = { onNavigate("accounts") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Sms,
                accent = ElectricBlueBright,
                title = "SMS Auto-Tracking",
                subtitle = "Sync local Ethiopian bank & wallet SMS alerts",
                onClick = { onNavigate("sms_hub") }
            )
        }

        item {
            HubSectionHeader("Management")
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.HomeWork,
                accent = EmeraldIncome,
                title = "Rental Management • የቤት ኪራይ",
                subtitle = "Tenants, rent cycles & overdue status",
                onClick = { onNavigate("rentals") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.ArrowDownward,
                accent = EmeraldIncome,
                title = "Income • ገቢ",
                subtitle = "Filter income across accounts and categories",
                onClick = { onNavigate("income") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.ArrowUpward,
                accent = CoralExpense,
                title = "Expenses • ወጪ",
                subtitle = "Review outgoing transfers and categories",
                onClick = { onNavigate("expenses") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.People,
                accent = ElectricBlueBright,
                title = "Recipients & Reason Memory",
                subtitle = "Contacts and learned categorization suggestions",
                onClick = { onNavigate("recipients") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Category,
                accent = AmberPending,
                title = "Expense Categories",
                subtitle = "Customize categories and subcategories",
                onClick = { onNavigate("expense_categories") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.AccountBalanceWallet,
                accent = EmeraldIncome,
                title = "Income Categories",
                subtitle = "Manage income streams and custom sources",
                onClick = { onNavigate("income_categories") }
            )
        }

        item {
            HubSectionHeader("Reports & System")
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Description,
                accent = ElectricBlueBright,
                title = "Reports & Excel Export",
                subtitle = "Additional records, preview & .xlsx export/import",
                onClick = { onNavigate("reports") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Settings,
                accent = MaterialTheme.colorScheme.primary,
                title = "Settings & Backup",
                subtitle = "Theme, calendar, currency & JSON backup",
                onClick = { onNavigate("settings") }
            )
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun HubSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

@Composable
private fun HubNavCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    badge: String? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (badge != null) BadgePill(badge, AmberPending)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Production Multi-Bank & Wallet SMS Auto-Tracking Hub.
 * Zero demo/test fixtures shown in production UI; transparently lists verified SMS parsers
 * versus manual-entry institutions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmsHubScreen(
    accounts: List<com.example.data.db.AccountEntity> = emptyList(),
    preferences: UserPreferenceEntity,
    isBusy: Boolean,
    onToggleAutoDetect: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleAskReasons: (Boolean) -> Unit = {},
    onScanInbox: () -> Unit,
    onProcessManualSms: (sender: String, body: String) -> Unit
) {
    val context = LocalContext.current
    var smsSenderInput by remember { mutableStateOf("") }
    var smsBodyInput by remember { mutableStateOf("") }

    fun checkPerm(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var hasReceiveSms by remember { mutableStateOf(checkPerm(Manifest.permission.RECEIVE_SMS)) }
    var hasReadSms by remember { mutableStateOf(checkPerm(Manifest.permission.READ_SMS)) }

    val discoveredInstitutions = remember(accounts) {
        accounts.distinctBy { it.institutionId }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasReceiveSms = grants[Manifest.permission.RECEIVE_SMS] ?: checkPerm(Manifest.permission.RECEIVE_SMS)
        hasReadSms = grants[Manifest.permission.READ_SMS] ?: checkPerm(Manifest.permission.READ_SMS)
        if (hasReadSms) {
            onScanInbox()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Automatic Bank & Wallet SMS Sync", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "100% local on-device discovery • Never asks for banking PINs, passwords, or OTPs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Automatically Discovered Institutions Card
        item {
            SectionCard(
                title = "Discovered From Your SMS (${discoveredInstitutions.size})",
                subtitle = if (discoveredInstitutions.isEmpty()) {
                    "Only Ethiopian banks & digital wallets detected in your device SMS will appear here."
                } else {
                    "Automatically detected from real English & Amharic transaction alerts on this device."
                }
            ) {
                if (discoveredInstitutions.isEmpty()) {
                    Text(
                        text = "Grant READ_SMS and tap Scan Inbox — or paste a real bank/wallet SMS below — to automatically discover your institutions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        discoveredInstitutions.forEach { acct ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    InstitutionLogo(institutionId = acct.institutionId, fallbackName = acct.institutionName, size = 22.dp)
                                    Text(acct.institutionName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Transparent Permission Disclosure Card
        item {
            SectionCard(
                title = "Transparent SMS & Notification Permissions",
                subtitle = "100% offline processing on your device. No SMS ever leaves your phone."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Why SMS access is requested:\n" +
                            "• RECEIVE_SMS automatically detects incoming & outgoing alerts and newly discovered Ethiopian banks or wallets.\n" +
                            "• READ_SMS scans your local inbox incrementally to discover only the banks and wallets you actually use.\n" +
                            "• POST_NOTIFICATIONS displays quick expense reason prompts for outgoing expenses.\n\n" +
                            "Zero-permission fallback: You can always paste a transaction alert below without granting SMS permissions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BadgePill(if (hasReceiveSms) "RECEIVE_SMS: Granted" else "RECEIVE_SMS: Off", if (hasReceiveSms) EmeraldIncome else AmberPending)
                        BadgePill(if (hasReadSms) "READ_SMS: Granted" else "READ_SMS: Off", if (hasReadSms) EmeraldIncome else AmberPending)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val perms = buildList {
                                    add(Manifest.permission.RECEIVE_SMS)
                                    add(Manifest.permission.READ_SMS)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray()
                                permLauncher.launch(perms)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Grant Permissions")
                        }
                        OutlinedButton(
                            onClick = onScanInbox,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan Inbox")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-detect incoming bank & wallet SMS", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = preferences.smsAutoDetectEnabled, onCheckedChange = onToggleAutoDetect)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Transaction reason notifications", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = preferences.notificationsEnabled, onCheckedChange = onToggleNotifications)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ask reasons for new incoming & outgoing SMS", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = preferences.askTransactionReasonEnabled, onCheckedChange = onToggleAskReasons)
                    }
                }
            }
        }

        // Manual SMS Paste Import (Zero-Permission Fallback)
        item {
            SectionCard(
                title = "Manual Bank / Wallet SMS Paste Import",
                subtitle = "Paste a real transaction SMS from any supported bank or wallet to parse & record immediately"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = smsSenderInput,
                        onValueChange = { smsSenderInput = it },
                        label = { Text("SMS Sender (Optional, e.g., CBE, 127, CBEBirr, Awash)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smsBodyInput,
                        onValueChange = { smsBodyInput = it },
                        label = { Text("Paste Transaction SMS Message") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("manual_sms_body_input")
                    )
                    Button(
                        onClick = {
                            if (smsBodyInput.isNotBlank()) {
                                onProcessManualSms(smsSenderInput, smsBodyInput)
                                smsBodyInput = ""
                            }
                        },
                        enabled = smsBodyInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("parse_manual_sms_btn")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Parse & Record Transaction")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

/**
 * BirrFlow Settings: Appearance (System / Light / Dark), Calendar System, Language,
 * Default Currency, Local Backup/Restore & Offline Security Guarantees.
 */
@Composable
fun SettingsScreen(
    preferences: UserPreferenceEntity,
    onSetThemeMode: (String) -> Unit,
    onSetCalendarSystem: (String) -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetCurrency: (String) -> Unit,
    onSetOpeningBalance: (Double) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onRestoreBackup: (Uri, Boolean) -> Unit
) {
    var openingBalInput by remember(preferences.openingTrackedBalance) {
        mutableStateOf(preferences.openingTrackedBalance.toString())
    }
    var currencyInput by remember(preferences.currencyCode) {
        mutableStateOf(preferences.currencyCode)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onRestoreBackup(uri, false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Settings & Privacy", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "BirrFlow • Ethiopian Personal Finance Manager",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Version ${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Theme Mode (System Default, Pure-White Light, Dedicated Dark Navy)
        item {
            SectionCard(
                title = "Appearance / Theme",
                subtitle = "Follows your device theme by default; override anytime"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = preferences.themeMode == ThemeMode.SYSTEM,
                        onClick = { onSetThemeMode(ThemeMode.SYSTEM) },
                        label = { Text("System") },
                        modifier = Modifier.testTag("theme_system_chip")
                    )
                    FilterChip(
                        selected = preferences.themeMode == ThemeMode.LIGHT,
                        onClick = { onSetThemeMode(ThemeMode.LIGHT) },
                        label = { Text("Light") },
                        modifier = Modifier.testTag("theme_light_chip")
                    )
                    FilterChip(
                        selected = preferences.themeMode == ThemeMode.DARK,
                        onClick = { onSetThemeMode(ThemeMode.DARK) },
                        label = { Text("Dark Navy") },
                        modifier = Modifier.testTag("theme_dark_chip")
                    )
                }
            }
        }

        // Calendar System
        item {
            SectionCard(
                title = "Calendar System",
                subtitle = "Exact Julian Day Number conversion between Ethiopian & Gregorian calendars"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = preferences.calendarSystem == CalendarSystem.ETHIOPIAN,
                        onClick = { onSetCalendarSystem(CalendarSystem.ETHIOPIAN) },
                        label = { Text("Ethiopian (ዓ.ም)") }
                    )
                    FilterChip(
                        selected = preferences.calendarSystem == CalendarSystem.GREGORIAN,
                        onClick = { onSetCalendarSystem(CalendarSystem.GREGORIAN) },
                        label = { Text("Gregorian") }
                    )
                }
            }
        }

        // Language Display
        item {
            SectionCard(title = "Language Support (English & Amharic)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = preferences.language == AppLanguage.BILINGUAL, onClick = { onSetLanguage(AppLanguage.BILINGUAL) }, label = { Text("Bilingual") })
                    FilterChip(selected = preferences.language == AppLanguage.ENGLISH, onClick = { onSetLanguage(AppLanguage.ENGLISH) }, label = { Text("English") })
                    FilterChip(selected = preferences.language == AppLanguage.AMHARIC, onClick = { onSetLanguage(AppLanguage.AMHARIC) }, label = { Text("አማርኛ") })
                }
            }
        }

        // Currency & Reference
        item {
            SectionCard(
                title = "Default Currency & Reference",
                subtitle = "Each bank and wallet account maintains its own independent currency and balance. Account balances are never calculated from historical income minus expenses."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = currencyInput,
                            onValueChange = { currencyInput = it },
                            label = { Text("Default Currency (e.g., ETB, USD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { onSetCurrency(currencyInput) }) { Text("Apply") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = openingBalInput,
                            onValueChange = { openingBalInput = it },
                            label = { Text("Legacy Opening Reference (${preferences.currencyCode})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            openingBalInput.replace(",", "").toDoubleOrNull()?.let(onSetOpeningBalance)
                        }) { Text("Save") }
                    }
                }
            }
        }

        // Local Backup & Restore
        item {
            SectionCard(
                title = "Local Database Backup & Restore",
                subtitle = "Save or restore all accounts, transactions, categories, Smart Reason Memory & rental history offline"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { exportBackupLauncher.launch("birrflow_backup.json") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Backup")
                    }
                    OutlinedButton(
                        onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore Backup")
                    }
                }
            }
        }

        // Privacy & Security Guarantee
        item {
            SectionCard(title = "Privacy & Offline Security") {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = EmeraldIncome, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        "• 100% local Room SQLite database on your device\n" +
                            "• Zero internet permission requested; works completely offline\n" +
                            "• Never uploads SMS messages or financial history to any server\n" +
                            "• Never requests bank or wallet PINs, passwords, or OTPs\n" +
                            "• Financial amounts and SMS content are never written to system logs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}
