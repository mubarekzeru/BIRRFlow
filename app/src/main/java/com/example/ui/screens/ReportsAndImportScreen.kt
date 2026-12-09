package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportRecordEntity
import com.example.data.db.ReportType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.AnalyticsPeriod
import com.example.excel.WorkbookImportPreview
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionCard
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ReportScopeOptions = listOf(
    ReportType.COMPLETE to "Complete (8 Sheets)",
    ReportType.INCOME_ONLY to "Income Only",
    ReportType.EXPENSES_ONLY to "Expenses Only",
    ReportType.RENTAL_ONLY to "Rental Only",
    ReportType.ANALYTICS_ONLY to "Analytics Only"
)

@Composable
fun ReportsAndExportScreen(
    reports: List<ReportRecordEntity>,
    preferences: UserPreferenceEntity,
    importPreview: WorkbookImportPreview?,
    isBusy: Boolean,
    onGenerateReport: (reportType: String, period: AnalyticsPeriod, calendarSystem: String, onGenerated: (File) -> Unit) -> Unit,
    onSaveFileToUri: (File, Uri) -> Unit,
    onDeleteReport: (ReportRecordEntity) -> Unit,
    onPickExcelForImport: (Uri) -> Unit,
    onConfirmImport: () -> Unit,
    onDismissImportPreview: () -> Unit
) {
    val context = LocalContext.current
    var selectedScope by remember { mutableStateOf(ReportType.COMPLETE) }
    var selectedPeriod by remember { mutableStateOf(AnalyticsPeriod.ALL_TIME) }
    var selectedCalendar by remember(preferences.calendarSystem) { mutableStateOf(preferences.calendarSystem) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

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

    fun shareFile(file: File) {
        if (!file.exists()) return
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "CBE Money Tracker Excel Report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Excel Report"))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Reports & Excel Hub", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Generate offline styled .xlsx workbooks with formulas & charts, or import your original Excel workbook",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Excel Export Builder Card
        item {
            SectionCard(
                title = "Generate Excel Report (.xlsx)",
                subtitle = "100% offline • Frozen blue headers • ETB formatting • Formulas & native charts"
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

                    Text("Reporting Period", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AnalyticsPeriod.entries.filter { it != AnalyticsPeriod.CUSTOM }) { period ->
                            FilterChip(
                                selected = selectedPeriod == period,
                                onClick = { selectedPeriod = period },
                                label = { Text(period.label) }
                            )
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

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                onGenerateReport(selectedScope, selectedPeriod, selectedCalendar) { generated ->
                                    pendingSaveFile = generated
                                    createXlsxLauncher.launch(generated.name)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).testTag("export_excel_save_btn")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate & Save")
                        }
                        OutlinedButton(
                            onClick = {
                                onGenerateReport(selectedScope, selectedPeriod, selectedCalendar) { generated ->
                                    shareFile(generated)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).testTag("export_excel_share_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate & Share")
                        }
                    }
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
                    subtitle = "Tap Generate & Save above to create a full 8-worksheet styled Excel report offline."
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
