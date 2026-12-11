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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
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
import com.example.data.db.AppLanguage
import com.example.data.db.CalendarSystem
import com.example.data.db.ThemeMode
import com.example.data.db.UserPreferenceEntity
import com.example.sms.CbeSmsParser
import com.example.ui.components.BadgePill
import com.example.ui.components.SectionCard
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome

/**
 * More / Banking Hub Directory giving 1-tap navigation to all 11 application modules.
 */
@Composable
fun MoreHubScreen(
    pendingExpenseCount: Int,
    onNavigate: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text("Finance Hub", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Access all CBE Money Tracker modules",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            HubNavCard(
                icon = Icons.Rounded.Sms,
                accent = ElectricBlueBright,
                title = "CBE SMS Auto-Tracking & Tester",
                subtitle = "Permissions, inbox sync, manual SMS paste & anonymized CBE sample testing",
                badge = if (pendingExpenseCount > 0) "$pendingExpenseCount pending" else null,
                onClick = { onNavigate("sms_hub") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.ArrowDownward,
                accent = EmeraldIncome,
                title = "Income Management • ገቢ",
                subtitle = "Filter income history, assign categories (የቤት ኪራይ, ደመወዝ, የደሴው ቤት)",
                onClick = { onNavigate("income") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.ArrowUpward,
                accent = CoralExpense,
                title = "Expenses Management • ወጪ",
                subtitle = "Review outgoing transfers, confirm pending reasons & categories",
                onClick = { onNavigate("expenses") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.People,
                accent = ElectricBlueBright,
                title = "Recipients & Smart Reason Memory",
                subtitle = "View contacts, edit or delete learned recipient expense suggestions",
                onClick = { onNavigate("recipients") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Category,
                accent = AmberPending,
                title = "Expense Categories & Subcategories",
                subtitle = "Manage 8 core categories & 10 አንዳንድ ወጪዎች subcategories",
                onClick = { onNavigate("expense_categories") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.AccountBalanceWallet,
                accent = EmeraldIncome,
                title = "Income Categories",
                subtitle = "Manage income streams & add custom sources",
                onClick = { onNavigate("income_categories") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Description,
                accent = ElectricBlueBright,
                title = "Reports, Excel Export & Workbook Import",
                subtitle = "Export 8-sheet styled .xlsx reports & import your original Excel workbook",
                onClick = { onNavigate("reports") }
            )
        }
        item {
            HubNavCard(
                icon = Icons.Rounded.Settings,
                accent = MaterialTheme.colorScheme.primary,
                title = "Settings, Calendar & Local Backup",
                subtitle = "Theme, Ethiopian/Gregorian calendar, currency, opening balance & JSON backup",
                onClick = { onNavigate("settings") }
            )
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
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
 * Transparent CBE SMS Detection Hub, Permission Manager, Inbox Scanner & Sample Tester.
 */
@Composable
fun SmsHubScreen(
    preferences: UserPreferenceEntity,
    isBusy: Boolean,
    onToggleAutoDetect: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onScanInbox: () -> Unit,
    onProcessManualSms: (sender: String, body: String) -> Unit
) {
    val context = LocalContext.current
    var smsSenderInput by remember { mutableStateOf("CBE") }
    var smsBodyInput by remember { mutableStateOf("") }

    fun checkPerm(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var hasReceiveSms by remember { mutableStateOf(checkPerm(Manifest.permission.RECEIVE_SMS)) }
    var hasReadSms by remember { mutableStateOf(checkPerm(Manifest.permission.READ_SMS)) }
    var hasNotifications by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) checkPerm(Manifest.permission.POST_NOTIFICATIONS) else true
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasReceiveSms = grants[Manifest.permission.RECEIVE_SMS] ?: checkPerm(Manifest.permission.RECEIVE_SMS)
        hasReadSms = grants[Manifest.permission.READ_SMS] ?: checkPerm(Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasNotifications = grants[Manifest.permission.POST_NOTIFICATIONS] ?: checkPerm(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("CBE SMS Auto-Tracking", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Local-only SMS parsing • Never asks for CBE PINs, passwords, or OTPs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                            "• RECEIVE_SMS detects incoming & outgoing Commercial Bank of Ethiopia alerts automatically.\n" +
                            "• READ_SMS lets you optionally scan past CBE transaction SMS messages.\n" +
                            "• POST_NOTIFICATIONS displays quick expense reason confirmations for outgoing transfers.\n\n" +
                            "Note: If you prefer not to grant SMS permissions (or if restricted by Play Store policy), use the Manual SMS Paste Importer below as a full fallback.",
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
                            Text("Scan CBE Inbox")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-detect incoming CBE SMS", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = preferences.smsAutoDetectEnabled, onCheckedChange = onToggleAutoDetect)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Expense reason notifications", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = preferences.notificationsEnabled, onCheckedChange = onToggleNotifications)
                    }
                }
            }
        }

        // Manual SMS Import Fallback Card
        item {
            SectionCard(
                title = "Manual CBE SMS Paste Import (Zero-Permission Fallback)",
                subtitle = "Paste any CBE SMS alert below to parse and record immediately"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = smsSenderInput,
                        onValueChange = { smsSenderInput = it },
                        label = { Text("SMS Sender (e.g., CBE, CBEBirr)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smsBodyInput,
                        onValueChange = { smsBodyInput = it },
                        label = { Text("Paste CBE SMS Message") },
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
                        Text("Parse & Register CBE Transaction")
                    }
                }
            }
        }

        // Anonymized CBE SMS Samples Tester
        item {
            Text("Test with Anonymized CBE SMS Samples", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        items(CbeSmsParser.ANONYMIZED_TEST_SAMPLES) { sample ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(sample.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { onProcessManualSms(sample.sender, sample.body) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test")
                        }
                    }
                    Text(sample.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Expected: ${sample.expectedOutcome}", style = MaterialTheme.typography.labelSmall, color = ElectricBlueBright)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

/**
 * Section 11: Settings, Theme, Calendar System, Opening Balance, Backup/Restore & Privacy.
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
            Text("Settings & Privacy", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        // Theme Mode
        item {
            SectionCard(title = "Appearance / Theme") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = preferences.themeMode == ThemeMode.DARK, onClick = { onSetThemeMode(ThemeMode.DARK) }, label = { Text("Dark Navy") })
                    FilterChip(selected = preferences.themeMode == ThemeMode.LIGHT, onClick = { onSetThemeMode(ThemeMode.LIGHT) }, label = { Text("Light") })
                    FilterChip(selected = preferences.themeMode == ThemeMode.SYSTEM, onClick = { onSetThemeMode(ThemeMode.SYSTEM) }, label = { Text("System") })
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

        // Opening Balance & Currency
        item {
            SectionCard(
                title = "Currency & Cash-Flow Reference",
                subtitle = "Your CBE Account Balance is synced directly from CBE SMS alerts and is never calculated from opening balance or income minus expenses."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = openingBalInput,
                            onValueChange = { openingBalInput = it },
                            label = { Text("Opening Balance (${preferences.currencyCode})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            openingBalInput.replace(",", "").toDoubleOrNull()?.let(onSetOpeningBalance)
                        }) { Text("Save") }
                    }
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
                }
            }
        }

        // Local Backup & Restore
        item {
            SectionCard(
                title = "Local Database Backup & Restore",
                subtitle = "Save or restore all transactions, categories, Smart Reason Memory & rental history offline"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { exportBackupLauncher.launch("cbe_money_tracker_backup.json") },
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
                            "• Never requests CBE banking credentials, PINs, passwords, or OTPs\n" +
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
