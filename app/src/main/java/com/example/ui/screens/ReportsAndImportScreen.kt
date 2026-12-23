package com.example.ui.screens

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.ReportRecordEntity
import com.example.data.db.ReportType
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.AnalyticsPeriod
import com.example.excel.ExcelReportSnapshot
import com.example.excel.ExportTypeFilter
import com.example.excel.WorkbookImportPreview
import com.example.ui.components.AdditionalRecordsPreviewTable
import com.example.ui.components.AdditionalRecordsSection
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val ReportScopeOptions = listOf(
    ReportType.COMPLETE to "Complete (6 Sheets)",
    ReportType.INCOME_ONLY to "Income Only",
    ReportType.EXPENSES_ONLY to "Expenses Only",
    ReportType.RENTAL_ONLY to "Rental Only",
    ReportType.ANALYTICS_ONLY to "Analytics Only"
)

@Composable
fun ReportsAndExportScreen(
    reports: List<ReportRecordEntity>,
    accounts: List<AccountEntity> = emptyList(),
    additionalRecords: List<AdditionalRecordEntity> = emptyList(),
    transactions: List<TransactionEntity> = emptyList(),
    incomeCategories: List<IncomeCategoryEntity> = emptyList(),
    expenseCategories: List<ExpenseCategoryEntity> = emptyList(),
    preferences: UserPreferenceEntity,
    excelPreview: ExcelReportSnapshot? = null,
    importPreview: WorkbookImportPreview?,
    isBusy: Boolean,
    onSaveAdditionalRecord: (AdditionalRecordEntity) -> Unit = {},
    onDeleteAdditionalRecord: (Long) -> Unit = {},
    onPreviewReport: (
        reportType: String,
        period: AnalyticsPeriod,
        calendarSystem: String,
        customStartMillis: Long?,
        customEndMillis: Long?,
        bankFilterAccountId: Long?,
        typeFilter: ExportTypeFilter
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onConfirmExportSnapshot: (snapshot: ExcelReportSnapshot, onGenerated: (File) -> Unit) -> Unit = { _, _ -> },
    onDismissExcelPreview: () -> Unit = {},
    onGenerateReport: (reportType: String, period: AnalyticsPeriod, calendarSystem: String, onGenerated: (File) -> Unit) -> Unit = { _, _, _, _ -> },
    onSaveFileToUri: (File, Uri) -> Unit,
    onDeleteReport: (ReportRecordEntity) -> Unit,
    onPickExcelForImport: (Uri) -> Unit,
    onConfirmImport: () -> Unit,
    onDismissImportPreview: () -> Unit
) {
    val context = LocalContext.current
    var selectedScope by remember { mutableStateOf(ReportType.COMPLETE) }
    var selectedPeriod by remember { mutableStateOf(AnalyticsPeriod.ALL_TIME) }
    var customStartMillis by remember {
        mutableStateOf(
            Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -30)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            }.timeInMillis
        )
    }
    var customEndMillis by remember {
        mutableStateOf(
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
            }.timeInMillis
        )
    }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var selectedTypeFilter by remember { mutableStateOf(ExportTypeFilter.ALL) }
    var selectedCalendar by remember(preferences.calendarSystem) { mutableStateOf(preferences.calendarSystem) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val dateDisplayFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }

    val createXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        val src = pendingSaveFile
        if (uri != null && src != null) {
            onSaveFileToUri(src, uri)
        }
        pendingSaveFile = null
    }

    val openWorkbookLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickExcelForImport(uri)
        }
    }

    fun pickDate(initialMillis: Long, endOfDay: Boolean, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = initialMillis }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val picked = Calendar.getInstance().apply {
                    set(year, month, day)
                    if (endOfDay) {
                        set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
                    } else {
                        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }
                }
                onPicked(picked.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun shareFile(file: File) {
        if (!file.exists()) return
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "BirrFlow Excel Statement")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Excel Statement"))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("reports_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Reports & Excel Export", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Manage additional records, preview statements & export offline .xlsx workbooks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Additional Structured Records Management (Prominent "Add New" Action)
        item {
            AdditionalRecordsSection(
                records = additionalRecords,
                currencyCode = preferences.currencyCode,
                defaultCalendarSystem = preferences.calendarSystem,
                accounts = accounts,
                transactions = transactions,
                incomeCategories = incomeCategories,
                expenseCategories = expenseCategories,
                onSaveRecord = onSaveAdditionalRecord,
                onDeleteRecord = onDeleteAdditionalRecord
            )
        }

        // Excel Export Builder Card (Preview FIRST, never auto-download)
        item {
            SectionCard(
                title = "Export Financial Statement (.xlsx)",
                subtitle = if (additionalRecords.isNotEmpty()) {
                    "Includes Additional Records worksheet automatically"
                } else {
                    "Summary • Transactions • Income • Expenses • Transfers • Accounts"
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Report Scope", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ReportScopeOptions) { (code, label) ->
                            FilterChip(
                                selected = selectedScope == code,
                                onClick = { selectedScope = code },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("Filter by Transaction Type", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ExportTypeFilter.entries) { filter ->
                            FilterChip(
                                selected = selectedTypeFilter == filter,
                                onClick = { selectedTypeFilter = filter },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("export_type_filter_${filter.name.lowercase(Locale.US)}")
                            )
                        }
                    }

                    if (accounts.isNotEmpty()) {
                        Text("Filter by Bank / Wallet", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedAccountId == null,
                                    onClick = { selectedAccountId = null },
                                    label = { Text("All Banks & Wallets") }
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
                                    label = { Text("${acct.institutionName.take(18)} (${acct.currency})") }
                                )
                            }
                        }
                    }

                    Text("Reporting Period", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AnalyticsPeriod.entries) { period ->
                            FilterChip(
                                selected = selectedPeriod == period,
                                onClick = { selectedPeriod = period },
                                label = { Text(period.label) }
                            )
                        }
                    }

                    if (selectedPeriod == AnalyticsPeriod.CUSTOM) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    pickDate(customStartMillis, endOfDay = false) { picked ->
                                        customStartMillis = picked
                                        if (customEndMillis < picked) customEndMillis = picked + 86_399_999L
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("From: ${dateDisplayFmt.format(Date(customStartMillis))}", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    pickDate(customEndMillis, endOfDay = true) { picked ->
                                        customEndMillis = maxOf(picked, customStartMillis)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("To: ${dateDisplayFmt.format(Date(customEndMillis))}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Text("Calendar System for Report Dates", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedCalendar == CalendarSystem.ETHIOPIAN,
                            onClick = { selectedCalendar = CalendarSystem.ETHIOPIAN },
                            label = { Text("Ethiopian Calendar (ዓ.ም)") }
                        )
                        FilterChip(
                            selected = selectedCalendar == CalendarSystem.GREGORIAN,
                            onClick = { selectedCalendar = CalendarSystem.GREGORIAN },
                            label = { Text("Gregorian Calendar") }
                        )
                    }

                    Button(
                        onClick = {
                            onPreviewReport(
                                selectedScope,
                                selectedPeriod,
                                selectedCalendar,
                                if (selectedPeriod == AnalyticsPeriod.CUSTOM) customStartMillis else null,
                                if (selectedPeriod == AnalyticsPeriod.CUSTOM) customEndMillis else null,
                                selectedAccountId,
                                selectedTypeFilter
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("preview_excel_report_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Preview Report Before Download")
                    }
                    Text(
                        text = "BirrFlow shows a complete in-app statement preview before creating or downloading the Excel file.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Original Excel Workbook Import Card
        item {
            SectionCard(
                title = "Import Original Excel Workbook (.xlsx)",
                subtitle = "Analyzes የቤት ኪራይ መመዝገቢያ, ገቢና ወጪ, አንዳንድ ወጪዎች, and summary of years"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "• Automatically merges የጧት ዳቦ and የምሳና የራት ዳቦ into የምግብ\n" +
                            "• Preserves Ethiopian years (2019, 2020) and original amounts\n" +
                            "• Lets you review all parsed entries and warnings before confirming\n" +
                            "• Never overwrites your original file or fabricates missing refs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            openWorkbookLauncher.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/octet-stream"
                                )
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("import_excel_workbook_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Original .xlsx Workbook")
                    }
                }
            }
        }

        // Generated Report History
        item {
            Text("Generated Reports (${reports.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        if (reports.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Description,
                    title = "No Generated Reports Yet",
                    subtitle = "Tap Preview Report Before Download above to review and export a styled 6-worksheet Excel statement offline."
                )
            }
        } else {
            items(reports, key = { it.id }) { rep ->
                val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(rep.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BadgePill(rep.calendarSystem, ElectricBlueBright)
                                BadgePill("${rep.rowCount} rows", EmeraldIncome)
                            }
                            Text(
                                dateFmt.format(Date(rep.generatedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            IconButton(onClick = {
                                val f = File(rep.filePath)
                                if (f.exists()) {
                                    pendingSaveFile = f
                                    createXlsxLauncher.launch(f.name)
                                }
                            }) {
                                Icon(Icons.Rounded.SaveAlt, contentDescription = "Save copy")
                            }
                            IconButton(onClick = { shareFile(File(rep.filePath)) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share report", tint = ElectricBlueBright)
                            }
                            IconButton(onClick = { onDeleteReport(rep) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete report", tint = CoralExpense)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    // Complete In-App Excel Preview Modal (Single Source of Truth before Download)
    excelPreview?.let { snapshot ->
        ExcelExportPreviewDialog(
            snapshot = snapshot,
            isBusy = isBusy,
            onDismiss = onDismissExcelPreview,
            onConfirmDownload = {
                onConfirmExportSnapshot(snapshot) { generated ->
                    pendingSaveFile = generated
                    createXlsxLauncher.launch(generated.name)
                }
            },
            onConfirmShare = {
                onConfirmExportSnapshot(snapshot) { generated ->
                    shareFile(generated)
                }
            }
        )
    }

    // Import Review & Confirmation Dialog
    importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onDismissImportPreview,
            title = { Text("Review Excel Workbook Import") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Detected sheets (${preview.detectedSheets.size}): ${preview.detectedSheets.joinToString(", ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlueBright
                    )
                    Text(
                        "• Income & Expense rows: ${preview.transactions.size}\n" +
                            "• Tenants detected: ${preview.tenants.size}\n" +
                            "• Rental payment rows: ${preview.rentalPayments.size}\n" +
                            "• Annual summary rows: ${preview.annualSummaries.size}\n" +
                            "• Legacy food entries merged into የምግብ: ${preview.mergedFoodRowsCount}",
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (preview.annualSummaries.isNotEmpty()) {
                        Text("Annual Summary Snapshot:", style = MaterialTheme.typography.labelLarge)
                        preview.annualSummaries.take(5).forEach { s ->
                            Text(
                                "${s.label}: In=${s.totalIncome ?: "-"}, Out=${s.totalExpenses ?: "-"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (preview.warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberPending.copy(alpha = 0.14f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberPending, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Import Notes (${preview.warnings.size})", style = MaterialTheme.typography.labelMedium, color = AmberPending)
                                }
                                preview.warnings.forEach { w ->
                                    Text("• $w", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmImport,
                    enabled = preview.transactions.isNotEmpty() || preview.tenants.isNotEmpty() || preview.rentalPayments.isNotEmpty()
                ) {
                    Text("Confirm Migration")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissImportPreview) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ExcelExportPreviewDialog(
    snapshot: ExcelReportSnapshot,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirmDownload: () -> Unit,
    onConfirmShare: () -> Unit
) {
    val useEth = snapshot.calendarSystem == CalendarSystem.ETHIOPIAN
    val netColor = if (snapshot.netCashFlow >= 0) EmeraldIncome else CoralExpense

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 24.dp)
                .heightIn(max = 760.dp)
                .testTag("excel_preview_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Excel Statement Preview",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                    Text(
                        text = snapshot.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = ElectricBlueBright
                    )
                    Text(
                        text = "${snapshot.periodLabel} • ${snapshot.bankFilterLabel} • ${snapshot.typeFilter.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider()

                // Scrollable Body matching exact XLSX content
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Summary Totals
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewMetricTile(
                                    label = "Total Income",
                                    value = formatCurrency(snapshot.totalIncome, snapshot.currencyCode),
                                    color = EmeraldIncome,
                                    modifier = Modifier.weight(1f).testTag("preview_total_income")
                                )
                                PreviewMetricTile(
                                    label = "Total Expenses",
                                    value = formatCurrency(snapshot.totalExpenses, snapshot.currencyCode),
                                    color = CoralExpense,
                                    modifier = Modifier.weight(1f).testTag("preview_total_expenses")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewMetricTile(
                                    label = "Net Cash Flow",
                                    value = formatCurrency(snapshot.netCashFlow, snapshot.currencyCode),
                                    color = netColor,
                                    modifier = Modifier.weight(1f).testTag("preview_net_cash_flow")
                                )
                                PreviewMetricTile(
                                    label = "Transactions",
                                    value = snapshot.filteredTransactions.size.toString(),
                                    subtitle = "${snapshot.incomeCount} in • ${snapshot.expenseCount} out • ${snapshot.internalTransfers.size} xfer",
                                    color = ElectricBlueBright,
                                    modifier = Modifier.weight(1f).testTag("preview_tx_count")
                                )
                            }
                            if (snapshot.additionalRecords.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            "Ledger vs. Additional Records Breakdown",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "Income: ${formatCurrency(snapshot.ledgerTotalIncome, snapshot.currencyCode)} ledger + ${formatCurrency(snapshot.additionalIncomeTotal, snapshot.currencyCode)} unlinked additional",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "Expenses: ${formatCurrency(snapshot.ledgerTotalExpenses, snapshot.currencyCode)} ledger + ${formatCurrency(snapshot.additionalExpenseTotal, snapshot.currencyCode)} unlinked additional",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (snapshot.linkedAdditionalCount > 0) {
                                            Text(
                                                "${snapshot.linkedAdditionalCount} linked record(s) excluded from totals (no double-count)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AmberPending
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Selected Categories Strip
                    if (snapshot.selectedCategoryLabels.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Categories in Report (${snapshot.selectedCategoryLabels.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(snapshot.selectedCategoryLabels) { cat ->
                                        BadgePill(cat, EmeraldIncome)
                                    }
                                }
                            }
                        }
                    }

                    // Included Worksheets Pill Strip (dynamic)
                    val includedSheets = buildList {
                        when (snapshot.reportType) {
                            ReportType.INCOME_ONLY -> {
                                add("Income"); add("Income Analytics")
                            }
                            ReportType.EXPENSES_ONLY -> {
                                add("Expenses"); add("Expense Analytics")
                            }
                            ReportType.RENTAL_ONLY -> {
                                add("Rental Management")
                            }
                            ReportType.ANALYTICS_ONLY -> {
                                add("Financial Summary"); add("Expense Analytics")
                                add("Income Analytics"); add("Annual Summary")
                            }
                            else -> {
                                add("Financial Summary"); add("All Transactions")
                                add("Income"); add("Expenses")
                                add("Internal Transfers"); add("Account Balances")
                            }
                        }
                        if (snapshot.additionalRecords.isNotEmpty() || snapshot.includeAdditionalRecordsSheet) {
                            add("Additional Records")
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${includedSheets.size} Included Excel Worksheets",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(includedSheets) { sheetName ->
                                    BadgePill(sheetName, ElectricBlueBright)
                                }
                            }
                        }
                    }

                    // Additional Records Table Preview (Exact 10 columns matching Excel)
                    if (snapshot.additionalRecords.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Additional Records (${snapshot.additionalRecords.size}) — scroll horizontally",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                AdditionalRecordsPreviewTable(
                                    records = snapshot.additionalRecords,
                                    calendarSystem = snapshot.calendarSystem,
                                    currencyCode = snapshot.currencyCode
                                )
                            }
                        }
                    }

                    // Rental Income Details Preview
                    val rentalAdditional = snapshot.additionalRecords.filter { it.isRentalRelated }
                    if (snapshot.rentalPreviewRows.isNotEmpty() || rentalAdditional.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Rental Income Details",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        snapshot.rentalPreviewRows.take(15).forEach { r ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = listOf(r.tenantName, r.unitLabel).filter { it.isNotBlank() }.joinToString(" • "),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${r.periodLabel} • ${r.status}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = "${formatCurrency(r.paidAmount, snapshot.currencyCode)} / ${formatCurrency(r.expectedAmount, snapshot.currencyCode)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                    color = EmeraldIncome,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        rentalAdditional.forEach { rec ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = rec.counterpartyName.ifBlank { "Rental Entry" },
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${rec.displayReasons} • ${rec.displayBankOrWallet}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = formatCurrency(rec.amount, rec.currency),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                    color = EmeraldIncome,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bank & Wallet Breakdown
                    if (snapshot.accountBreakdowns.isNotEmpty()) {
                        item {
                            Text(
                                "Bank & Wallet Breakdown (${snapshot.accountBreakdowns.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        items(snapshot.accountBreakdowns) { b ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    InstitutionLogo(
                                        institutionId = b.institutionId,
                                        fallbackName = b.institutionName,
                                        size = 34.dp
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${b.institutionName} — ${b.accountName}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                b.currentBalance?.let { formatCurrency(it, b.currency) } ?: "Not synced",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            "In: ${formatCurrency(b.externalIncome, b.currency)} • Out: ${formatCurrency(b.externalExpenses, b.currency)} • ${b.transferCount} transfer leg(s) • ${b.transactionCount} tx",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Transaction Details Preview
                    item {
                        Text(
                            "Transaction Details (${snapshot.filteredTransactions.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (snapshot.filteredTransactions.isEmpty()) {
                        item {
                            Text(
                                "No transactions match the selected filters and date range.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(snapshot.filteredTransactions.take(100), key = { it.id }) { tx ->
                            val dir = snapshot.directionByTxId[tx.id]
                            val isTransfer = tx.isInternalTransfer
                            val isIncome = tx.type == TransactionType.INCOME
                            val accent = when {
                                isTransfer -> ElectricBlueBright
                                isIncome -> EmeraldIncome
                                else -> CoralExpense
                            }
                            val dateStr = EthiopianCalendar.formatDateForSystem(
                                epochMillis = tx.timestampEpochMillis,
                                useEthiopian = useEth,
                                ethYear = tx.ethiopianYear.takeIf { it > 0 },
                                ethMonth = tx.ethiopianMonth.takeIf { it in 1..13 },
                                ethDay = tx.ethiopianDay.takeIf { it in 1..30 }
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        InstitutionLogo(
                                            institutionId = tx.institutionId,
                                            fallbackName = tx.bankName,
                                            size = 26.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = dir?.description ?: tx.displayCounterpartyName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = formatCurrency(tx.amount, tx.currency),
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (dir != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (isTransfer) {
                                                Icon(
                                                    Icons.Rounded.SwapHoriz,
                                                    contentDescription = "Internal transfer",
                                                    tint = ElectricBlueBright,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            Text(
                                                text = "FROM: ${dir.sendingInstitution}  →  TO: ${dir.receivingInstitution}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isTransfer) ElectricBlueBright else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "$dateStr • ${dir?.transactionTypeLabel ?: tx.type} • ${dir?.reasonOrCategory ?: "-"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (dir != null && dir.reference != "-") {
                                            Text(
                                                text = dir.reference,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (tx.debugSmsRedacted.isNotBlank()) {
                                        var showSms by remember(tx.id) { mutableStateOf(false) }
                                        TextButton(
                                            onClick = { showSms = !showSms },
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                        ) {
                                            Text(
                                                if (showSms) "Hide original SMS" else "View original SMS (audit)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricBlueBright
                                            )
                                        }
                                        if (showSms) {
                                            Text(
                                                text = tx.debugSmsRedacted,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (snapshot.filteredTransactions.size > 100) {
                            item {
                                Text(
                                    "+ ${snapshot.filteredTransactions.size - 100} more transaction(s) will be included in the downloaded Excel file.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                // Confirm & Download / Share Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onConfirmShare,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).testTag("confirm_share_excel_btn")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                    Button(
                        onClick = onConfirmDownload,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1.5f).testTag("confirm_download_excel_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Confirm & Download")
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewMetricTile(
    label: String,
    value: String,
    color: Color,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.09f))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
