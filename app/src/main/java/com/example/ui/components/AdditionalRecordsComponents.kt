package com.example.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val GregorianMonthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

@Composable
fun AdditionalRecordsSection(
    records: List<AdditionalRecordEntity>,
    currencyCode: String,
    defaultCalendarSystem: String,
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    onSaveRecord: (AdditionalRecordEntity) -> Unit,
    onDeleteRecord: (Long) -> Unit
) {
    var showEditor by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<AdditionalRecordEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<AdditionalRecordEntity?>(null) }

    val unlinkedIncome = remember(records) {
        records.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.INCOME }.sumOf { it.amount }
    }
    val unlinkedExpense = remember(records) {
        records.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.EXPENSE }.sumOf { it.amount }
    }
    val linkedCount = remember(records) { records.count { it.isLinkedToTransaction } }

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("additional_records_section"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Additional Records (${records.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Custom income, rental & expense entries included in Excel statements",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        editingRecord = null
                        showEditor = true
                    },
                    modifier = Modifier.testTag("add_additional_record_btn")
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Add new record",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add New")
                }
            }

            if (records.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldIncome.copy(alpha = 0.08f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("Unlinked In", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatCurrency(unlinkedIncome, currencyCode),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = EmeraldIncome,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = CoralExpense.copy(alpha = 0.08f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("Unlinked Out", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatCurrency(unlinkedExpense, currencyCode),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = CoralExpense,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (linkedCount > 0) {
                    Text(
                        text = "$linkedCount linked record(s) reference existing ledger transactions and are never double-counted.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    records.forEach { rec ->
                        AdditionalRecordCardRow(
                            record = rec,
                            onEdit = {
                                editingRecord = rec
                                showEditor = true
                            },
                            onDelete = { pendingDelete = rec }
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.PostAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Add off-SMS items like cash rental income, business income, or house expenses to include a formatted Additional Records sheet in your Excel export.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        AddEditAdditionalRecordDialog(
            initial = editingRecord,
            defaultCalendarSystem = defaultCalendarSystem,
            defaultCurrency = currencyCode,
            accounts = accounts,
            transactions = transactions,
            incomeCategories = incomeCategories,
            expenseCategories = expenseCategories,
            onDismiss = {
                showEditor = false
                editingRecord = null
            },
            onSave = { saved ->
                onSaveRecord(saved)
                showEditor = false
                editingRecord = null
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete Additional Record?") },
            text = {
                Text(
                    "Remove \"${target.displayReasons}\" (${formatCurrency(target.amount, target.currency)}) from your additional records? Existing bank SMS transactions will not be affected."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteRecord(target.id)
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_additional_record_btn")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AdditionalRecordCardRow(
    record: AdditionalRecordEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isIncome = record.recordType == TransactionType.INCOME
    val accent = if (isIncome) EmeraldIncome else CoralExpense
    val periodLabel = remember(record.calendarSystem, record.periodYear, record.periodMonth) {
        val month = if (record.calendarSystem == CalendarSystem.ETHIOPIAN && record.periodMonth in 1..13) {
            EthiopianCalendar.monthNameAmharic(record.periodMonth)
        } else if (record.periodMonth in 1..12) {
            GregorianMonthNames[record.periodMonth - 1].take(3)
        } else ""
        val yr = if (record.calendarSystem == CalendarSystem.ETHIOPIAN) "${record.periodYear} E.C." else record.periodYear.toString()
        "$month $yr".trim()
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (record.institutionId.isNotBlank()) {
                InstitutionLogo(
                    institutionId = record.institutionId,
                    fallbackName = record.institutionName,
                    size = 32.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = record.counterpartyName.ifBlank { record.displayReasons },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${if (isIncome) "+" else "-"}${formatCurrency(record.amount, record.currency)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BadgePill(if (isIncome) "Income" else "Expense", accent)
                    BadgePill(periodLabel, ElectricBlueBright)
                    if (record.isLinkedToTransaction) {
                        BadgePill("Linked", AmberPending)
                    }
                }
                Text(
                    text = buildString {
                        append(record.displayReasons)
                        if (record.institutionName.isNotBlank()) append(" • ${record.institutionName}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_additional_record_${record.id}")
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit record",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_additional_record_${record.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete record",
                        modifier = Modifier.size(18.dp),
                        tint = CoralExpense
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditAdditionalRecordDialog(
    initial: AdditionalRecordEntity?,
    defaultCalendarSystem: String,
    defaultCurrency: String,
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (AdditionalRecordEntity) -> Unit
) {
    val context = LocalContext.current
    val todayEth = remember { EthiopianCalendar.todayEthiopic() }
    val todayGreg = remember { EthiopianCalendar.todayGregorian() }

    var recordType by remember { mutableStateOf(initial?.recordType ?: TransactionType.INCOME) }
    var calendarSystem by remember { mutableStateOf(initial?.calendarSystem ?: defaultCalendarSystem) }
    var periodYearText by remember {
        mutableStateOf(
            (initial?.periodYear ?: if (calendarSystem == CalendarSystem.ETHIOPIAN) todayEth.year else todayGreg.year).toString()
        )
    }
    var periodMonth by remember {
        mutableStateOf(
            initial?.periodMonth ?: if (calendarSystem == CalendarSystem.ETHIOPIAN) todayEth.month else todayGreg.month
        )
    }
    var txDateMillis by remember { mutableStateOf(initial?.transactionDateMillis ?: System.currentTimeMillis()) }
    var counterparty by remember { mutableStateOf(initial?.counterpartyName.orEmpty()) }
    var amountText by remember {
        mutableStateOf(
            initial?.amount?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
        )
    }
    var selectedAccountId by remember { mutableStateOf(initial?.accountId) }
    var linkedTransactionId by remember { mutableStateOf(initial?.linkedTransactionId) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var customReasonText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val selectedReasons = remember {
        mutableStateListOf<String>().apply {
            val seed = initial?.reasonsList.orEmpty()
            if (seed.isNotEmpty()) addAll(seed)
            else if (!initial?.primaryCategory.isNullOrBlank()) add(initial!!.primaryCategory)
        }
    }

    val reasonOptions = remember(recordType, incomeCategories, expenseCategories) {
        val dbCats = if (recordType == TransactionType.INCOME) {
            incomeCategories.map { it.name.trim() }
        } else {
            expenseCategories.map { it.name.trim() }
        }
        val suggestions = if (recordType == TransactionType.INCOME) {
            AdditionalRecordEntity.SUGGESTED_INCOME_REASONS
        } else {
            AdditionalRecordEntity.SUGGESTED_EXPENSE_REASONS
        }
        (dbCats + suggestions).filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.US) }
    }

    val linkableTransactions = remember(transactions, recordType) {
        transactions
            .filter {
                it.status != TransactionStatus.FAILED &&
                    !it.isInternalTransfer &&
                    it.type == recordType
            }
            .sortedByDescending { it.timestampEpochMillis }
            .take(25)
    }

    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }
    val dateLabel = remember(txDateMillis, calendarSystem) {
        val greg = dateFmt.format(Date(txDateMillis))
        if (calendarSystem == CalendarSystem.ETHIOPIAN) {
            "${EthiopianCalendar.fromEpochMillis(txDateMillis).formatAmharic()} ($greg)"
        } else greg
    }

    fun pickDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = txDateMillis }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val picked = Calendar.getInstance().apply {
                    set(year, month, day, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                txDateMillis = picked.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .heightIn(max = 760.dp)
                .testTag("add_edit_additional_record_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial == null) "Add New Record" else "Edit Record",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Transaction Type
                    Text("Transaction Type", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = recordType == TransactionType.INCOME,
                            onClick = {
                                if (recordType != TransactionType.INCOME) {
                                    recordType = TransactionType.INCOME
                                    linkedTransactionId = null
                                }
                            },
                            label = { Text("Income") },
                            modifier = Modifier.testTag("additional_type_income")
                        )
                        FilterChip(
                            selected = recordType == TransactionType.EXPENSE,
                            onClick = {
                                if (recordType != TransactionType.EXPENSE) {
                                    recordType = TransactionType.EXPENSE
                                    linkedTransactionId = null
                                }
                            },
                            label = { Text("Expense") },
                            modifier = Modifier.testTag("additional_type_expense")
                        )
                    }

                    // Category / Reasons (single or multiple)
                    Text("Category / Reason (select one or more)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        reasonOptions.forEach { reason ->
                            val selected = selectedReasons.any { it.equals(reason, ignoreCase = true) }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) {
                                        selectedReasons.removeAll { it.equals(reason, ignoreCase = true) }
                                    } else {
                                        selectedReasons.add(reason)
                                    }
                                },
                                label = { Text(reason, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customReasonText,
                            onValueChange = { customReasonText = it },
                            label = { Text("Custom reason") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("additional_custom_reason_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val trimmed = customReasonText.trim()
                                if (trimmed.isNotEmpty() && selectedReasons.none { it.equals(trimmed, ignoreCase = true) }) {
                                    selectedReasons.add(trimmed)
                                }
                                customReasonText = ""
                            },
                            modifier = Modifier.testTag("additional_add_custom_reason_btn")
                        ) {
                            Text("Add")
                        }
                    }

                    // Payer / Recipient
                    OutlinedTextField(
                        value = counterparty,
                        onValueChange = { counterparty = it },
                        label = { Text(if (recordType == TransactionType.INCOME) "Payer / Tenant / Source" else "Recipient / Payee") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("additional_counterparty_input")
                    )

                    // Amount
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount ($defaultCurrency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("additional_amount_input")
                    )

                    // Calendar & Reporting Period
                    Text("Reporting Period", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = calendarSystem == CalendarSystem.ETHIOPIAN,
                            onClick = {
                                if (calendarSystem != CalendarSystem.ETHIOPIAN) {
                                    calendarSystem = CalendarSystem.ETHIOPIAN
                                    periodYearText = todayEth.year.toString()
                                    periodMonth = todayEth.month
                                }
                            },
                            label = { Text("Ethiopian (E.C.)") }
                        )
                        FilterChip(
                            selected = calendarSystem == CalendarSystem.GREGORIAN,
                            onClick = {
                                if (calendarSystem != CalendarSystem.GREGORIAN) {
                                    calendarSystem = CalendarSystem.GREGORIAN
                                    periodYearText = todayGreg.year.toString()
                                    periodMonth = todayGreg.month
                                }
                            },
                            label = { Text("Gregorian") }
                        )
                    }

                    val maxMonth = if (calendarSystem == CalendarSystem.ETHIOPIAN) 13 else 12
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((1..maxMonth).toList()) { m ->
                            val label = if (calendarSystem == CalendarSystem.ETHIOPIAN) {
                                EthiopianCalendar.monthNameAmharic(m)
                            } else {
                                GregorianMonthNames[m - 1].take(3)
                            }
                            FilterChip(
                                selected = periodMonth == m,
                                onClick = { periodMonth = m },
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = periodYearText,
                            onValueChange = { periodYearText = it.filter(Char::isDigit).take(4) },
                            label = { Text("Year") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.9f).testTag("additional_year_input")
                        )
                        OutlinedButton(
                            onClick = { pickDate() },
                            modifier = Modifier.weight(1.6f).testTag("additional_date_picker_btn")
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(dateLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // Optional Bank / Wallet
                    if (accounts.isNotEmpty()) {
                        Text("Bank / Wallet (optional)", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedAccountId == null,
                                    onClick = { selectedAccountId = null },
                                    label = { Text("Cash / Unspecified") }
                                )
                            }
                            items(accounts, key = { it.id }) { acct ->
                                FilterChip(
                                    selected = selectedAccountId == acct.id,
                                    onClick = { selectedAccountId = acct.id },
                                    leadingIcon = {
                                        InstitutionLogo(
                                            institutionId = acct.institutionId,
                                            fallbackName = acct.institutionName,
                                            size = 18.dp
                                        )
                                    },
                                    label = { Text(acct.institutionName.take(18)) }
                                )
                            }
                        }
                    }

                    // Optional link to existing transaction (prevents double-counting)
                    if (linkableTransactions.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricBlueBright)
                            Text("Link to existing transaction (optional)", style = MaterialTheme.typography.labelLarge)
                        }
                        Text(
                            text = "Linking keeps this record in the Additional Records sheet without double-counting totals.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = linkedTransactionId == null,
                                    onClick = { linkedTransactionId = null },
                                    label = { Text("Standalone (Count in Totals)") }
                                )
                            }
                            items(linkableTransactions, key = { it.id }) { tx ->
                                FilterChip(
                                    selected = linkedTransactionId == tx.id,
                                    onClick = {
                                        linkedTransactionId = tx.id
                                        if (counterparty.isBlank()) counterparty = tx.displayCounterpartyName
                                        if (amountText.isBlank()) amountText = String.format(Locale.US, "%.2f", tx.amount)
                                        if (selectedAccountId == null) selectedAccountId = tx.accountId
                                    },
                                    label = {
                                        Text(
                                            "${tx.displayCounterpartyName.take(14)} • ${formatCurrency(tx.amount, tx.currency)}",
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Notes
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("additional_notes_input")
                    )

                    errorText?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = CoralExpense)
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val parsedAmt = amountText.replace(",", "").trim().toDoubleOrNull()
                            val parsedYear = periodYearText.toIntOrNull()
                            val pendingCustom = customReasonText.trim()
                            val finalReasons = (selectedReasons.toList() + listOfNotNull(pendingCustom.takeIf { it.isNotEmpty() }))
                                .distinctBy { it.lowercase(Locale.US) }

                            when {
                                parsedAmt == null || parsedAmt <= 0.0 -> {
                                    errorText = "Enter a valid positive amount."
                                }
                                finalReasons.isEmpty() -> {
                                    errorText = "Select or add at least one category / reason."
                                }
                                parsedYear == null || parsedYear < 1900 || parsedYear > 2200 -> {
                                    errorText = "Enter a valid year."
                                }
                                else -> {
                                    val acct = selectedAccountId?.let { id -> accounts.firstOrNull { it.id == id } }
                                    val maxMonths = if (calendarSystem == CalendarSystem.ETHIOPIAN) 13 else 12
                                    onSave(
                                        AdditionalRecordEntity(
                                            id = initial?.id ?: 0L,
                                            recordType = recordType,
                                            reasonsEncoded = AdditionalRecordEntity.encodeReasons(finalReasons),
                                            primaryCategory = finalReasons.first(),
                                            counterpartyName = counterparty.trim(),
                                            amount = parsedAmt,
                                            currency = acct?.currency ?: defaultCurrency,
                                            calendarSystem = calendarSystem,
                                            periodYear = parsedYear,
                                            periodMonth = periodMonth.coerceIn(1, maxMonths),
                                            transactionDateMillis = txDateMillis,
                                            institutionId = acct?.institutionId.orEmpty(),
                                            institutionName = acct?.institutionName.orEmpty(),
                                            accountId = acct?.id,
                                            linkedTransactionId = linkedTransactionId,
                                            notes = notes.trim(),
                                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                                            updatedAt = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1.4f).testTag("save_additional_record_btn")
                    ) {
                        Text(if (initial == null) "Save Record" else "Update Record")
                    }
                }
            }
        }
    }
}

/**
 * Horizontally scrollable 10-column table preview matching the exact exported
 * "Additional Records" Excel worksheet.
 */
@Composable
fun AdditionalRecordsPreviewTable(
    records: List<AdditionalRecordEntity>,
    calendarSystem: String,
    currencyCode: String
) {
    val useEth = calendarSystem == CalendarSystem.ETHIOPIAN
    val scrollState = rememberScrollState()

    val colSpecs: List<Pair<String, Dp>> = remember {
        listOf(
            "Record ID" to 86.dp,
            "Transaction Type" to 112.dp,
            "Category / Reason" to 180.dp,
            "Payer / Recipient" to 140.dp,
            "Month" to 110.dp,
            "Year" to 68.dp,
            "Transaction Date" to 124.dp,
            "Amount" to 120.dp,
            "Bank / Wallet" to 140.dp,
            "Notes" to 180.dp
        )
    }

    val unlinkedIncome = remember(records) {
        records.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.INCOME }.sumOf { it.amount }
    }
    val unlinkedExpense = remember(records) {
        records.filter { !it.isLinkedToTransaction && it.recordType == TransactionType.EXPENSE }.sumOf { it.amount }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().testTag("preview_additional_records_table")
    ) {
        Column(modifier = Modifier.horizontalScroll(scrollState)) {
            // Header
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(vertical = 8.dp, horizontal = 8.dp)
            ) {
                colSpecs.forEach { (title, width) ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(width).padding(horizontal = 4.dp)
                    )
                }
            }
            // Data Rows
            records.forEachIndexed { idx, rec ->
                val bg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surface
                val typeLabel = if (rec.recordType == TransactionType.INCOME) "Income" else "Expense"
                val monthLabel = when {
                    rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodMonth in 1..13 -> {
                        if (useEth) EthiopianCalendar.monthLabelBilingual(rec.periodMonth)
                        else EthiopianCalendar.monthNameEnglish(rec.periodMonth)
                    }
                    rec.periodMonth in 1..12 -> GregorianMonthNames[rec.periodMonth - 1]
                    else -> "-"
                }
                val dateText = EthiopianCalendar.formatDateForSystem(
                    epochMillis = rec.transactionDateMillis,
                    useEthiopian = useEth,
                    ethYear = if (rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodYear > 0) rec.periodYear else null,
                    ethMonth = if (rec.calendarSystem == CalendarSystem.ETHIOPIAN && rec.periodMonth in 1..13) rec.periodMonth else null,
                    preferAmharic = true
                )
                val notesStr = listOf(
                    rec.notes.trim(),
                    if (rec.isLinkedToTransaction) "[Linked to Tx #${rec.linkedTransactionId}]" else ""
                ).filter { it.isNotEmpty() }.joinToString(" ").ifBlank { "-" }

                val values = listOf(
                    if (rec.id > 0L) "AR-${rec.id}" else "AR-${idx + 1}",
                    typeLabel,
                    rec.displayReasons,
                    rec.counterpartyName.ifBlank { "-" },
                    monthLabel,
                    rec.periodYear.toString(),
                    dateText,
                    formatCurrency(rec.amount, rec.currency),
                    rec.displayBankOrWallet,
                    notesStr
                )
                Row(
                    modifier = Modifier
                        .background(bg)
                        .padding(vertical = 7.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    values.forEachIndexed { colIdx, text ->
                        Text(
                            text = text,
                            style = if (colIdx == 7) MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                            else MaterialTheme.typography.labelSmall,
                            color = if (colIdx == 1) {
                                if (rec.recordType == TransactionType.INCOME) EmeraldIncome else CoralExpense
                            } else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (colIdx == 7 || colIdx == 1) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(colSpecs[colIdx].second).padding(horizontal = 4.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            // Footer Summary
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(vertical = 8.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "Unlinked Income: ${formatCurrency(unlinkedIncome, currencyCode)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = EmeraldIncome
                )
                Text(
                    "Unlinked Expenses: ${formatCurrency(unlinkedExpense, currencyCode)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = CoralExpense
                )
                Text(
                    "Net Impact: ${formatCurrency(unlinkedIncome - unlinkedExpense, currencyCode)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
