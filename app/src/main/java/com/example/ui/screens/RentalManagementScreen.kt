package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HomeWork
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.RentalPaymentEntity
import com.example.data.db.RentalStatus
import com.example.data.db.TenantEntity
import com.example.data.db.UserPreferenceEntity
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiTile
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily

@Composable
fun RentalManagementScreen(
    tenants: List<TenantEntity>,
    payments: List<RentalPaymentEntity>,
    preferences: UserPreferenceEntity,
    onSaveTenant: (TenantEntity) -> Unit,
    onDeleteTenant: (TenantEntity) -> Unit,
    onRecordPayment: (
        tenantId: Long,
        ethYear: Int,
        ethMonth: Int,
        expectedAmount: Double,
        paidAmount: Double,
        notes: String,
        alsoRecordIncome: Boolean
    ) -> Unit,
    onDeletePayment: (Long) -> Unit
) {
    val todayEth = remember { EthiopianCalendar.todayEthiopic() }
    var selectedYear by remember { mutableIntStateOf(todayEth.year) }
    var selectedMonth by remember { mutableIntStateOf(todayEth.month) }

    var editingTenant by remember { mutableStateOf<TenantEntity?>(null) }
    var showAddTenant by remember { mutableStateOf(false) }
    var recordingForTenant by remember { mutableStateOf<TenantEntity?>(null) }
    var historyTenant by remember { mutableStateOf<TenantEntity?>(null) }

    val availableYears = remember(payments, todayEth.year) {
        (payments.map { it.ethiopianYear } + listOf(2019, 2020, todayEth.year - 1, todayEth.year))
            .distinct()
            .sortedDescending()
    }

    val monthPayments = remember(payments, selectedYear, selectedMonth) {
        payments.filter { it.ethiopianYear == selectedYear && it.ethiopianMonth == selectedMonth }
            .associateBy { it.tenantId }
    }
    val yearPayments = remember(payments, selectedYear) {
        payments.filter { it.ethiopianYear == selectedYear }
    }

    val monthlyExpected = tenants.filter { it.isActive }.sumOf { t ->
        monthPayments[t.id]?.expectedAmount ?: t.expectedMonthlyRent
    }
    val monthlyCollected = monthPayments.values.sumOf { it.paidAmount }
    val monthlyOutstanding = (monthlyExpected - monthlyCollected).coerceAtLeast(0.0)
    val yearlyCollected = yearPayments.sumOf { it.paidAmount }

    val isPastSelectedMonth = selectedYear < todayEth.year ||
        (selectedYear == todayEth.year && selectedMonth < todayEth.month)

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTenant = true },
                modifier = Modifier.testTag("add_tenant_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add tenant")
            }
        }
    ) { innerPad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding()),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Rental Income • የቤት ኪራይ",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Manage tenants, Ethiopian monthly rent, partial & overdue balances",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Year Selector
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableYears) { yr ->
                        FilterChip(
                            selected = selectedYear == yr,
                            onClick = { selectedYear = yr },
                            label = { Text("$yr ዓ.ም") }
                        )
                    }
                }
            }

            // Ethiopian Month Selector (1..12)
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((1..12).toList()) { m ->
                        FilterChip(
                            selected = selectedMonth == m,
                            onClick = { selectedMonth = m },
                            label = { Text(EthiopianCalendar.monthNameAmharic(m)) }
                        )
                    }
                }
            }

            // Monthly & Yearly Rental Summary KPIs
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        KpiTile(
                            label = "Collected (${EthiopianCalendar.monthNameAmharic(selectedMonth)})",
                            value = formatCurrency(monthlyCollected, preferences.currencyCode),
                            accent = EmeraldIncome,
                            icon = Icons.Rounded.Payments,
                            subtitle = "Expected: ${formatCurrency(monthlyExpected, preferences.currencyCode)}",
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "Outstanding",
                            value = formatCurrency(monthlyOutstanding, preferences.currencyCode),
                            accent = if (monthlyOutstanding > 0) CoralExpense else EmeraldIncome,
                            icon = Icons.Rounded.HomeWork,
                            subtitle = "Year $selectedYear total: ${formatCurrency(yearlyCollected, preferences.currencyCode)}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (tenants.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.HomeWork,
                        title = "No Tenants Added Yet",
                        subtitle = "Add your tenants manually or import them directly from the 'የቤት ኪራይ መመዝገቢያ' sheet in your original Excel workbook.",
                        actionLabel = "Add First Tenant",
                        onAction = { showAddTenant = true }
                    )
                }
            } else {
                items(tenants, key = { it.id }) { tenant ->
                    val rec = monthPayments[tenant.id]
                    val expected = rec?.expectedAmount ?: tenant.expectedMonthlyRent
                    val paid = rec?.paidAmount ?: 0.0
                    val owed = (expected - paid).coerceAtLeast(0.0)
                    val computedStatus = when {
                        paid >= expected && expected > 0 -> RentalStatus.PAID
                        paid > 0.0 -> RentalStatus.PARTIAL
                        isPastSelectedMonth -> RentalStatus.OVERDUE
                        else -> RentalStatus.UNPAID
                    }
                    val statusColor = when (computedStatus) {
                        RentalStatus.PAID -> EmeraldIncome
                        RentalStatus.PARTIAL -> AmberPending
                        RentalStatus.OVERDUE -> CoralExpense
                        else -> ElectricBlueBright
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (computedStatus == RentalStatus.OVERDUE) CoralExpense.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(tenant.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        BadgePill(text = computedStatus, color = statusColor)
                                    }
                                    if (tenant.phoneNumber.isNotBlank() || tenant.unitLabel.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                            if (tenant.phoneNumber.isNotBlank()) {
                                                Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(tenant.phoneNumber, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (tenant.unitLabel.isNotBlank()) {
                                                Text(" • ${tenant.unitLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                Row {
                                    IconButton(onClick = { historyTenant = tenant }) {
                                        Icon(Icons.Rounded.History, contentDescription = "Payment history")
                                    }
                                    IconButton(onClick = { editingTenant = tenant }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit tenant")
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Expected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatCurrency(expected, preferences.currencyCode), style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily))
                                }
                                Column {
                                    Text("Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatCurrency(paid, preferences.currencyCode), style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily), color = EmeraldIncome)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Remaining", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        formatCurrency(owed, preferences.currencyCode),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                        color = if (owed > 0) CoralExpense else EmeraldIncome
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = { recordingForTenant = tenant },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (paid > 0) "Add Payment" else "Record Rent")
                                }
                            }
                        }
                    }
                }
            }

            // Yearly Breakdown Card
            item {
                SectionCard(
                    title = "Annual Rental Report ($selectedYear ዓ.ም)",
                    subtitle = "Month-by-month collections across active & historical tenants"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in 1..12) {
                            val mSum = yearPayments.filter { it.ethiopianMonth == m }.sumOf { it.paidAmount }
                            if (mSum > 0 || m == selectedMonth) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedMonth = m }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = EthiopianCalendar.monthLabelBilingual(m),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (m == selectedMonth) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = formatCurrency(mSum, preferences.currencyCode),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = if (mSum > 0) EmeraldIncome else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    if (showAddTenant || editingTenant != null) {
        TenantEditorDialog(
            existing = editingTenant,
            defaultYear = selectedYear,
            onDismiss = { showAddTenant = false; editingTenant = null },
            onDelete = editingTenant?.let { t ->
                {
                    onDeleteTenant(t)
                    editingTenant = null
                }
            },
            onSave = { tenant ->
                onSaveTenant(tenant)
                showAddTenant = false
                editingTenant = null
            }
        )
    }

    recordingForTenant?.let { tenant ->
        val existingRec = monthPayments[tenant.id]
        RecordRentPaymentDialog(
            tenant = tenant,
            ethYear = selectedYear,
            ethMonth = selectedMonth,
            alreadyPaid = existingRec?.paidAmount ?: 0.0,
            currencyCode = preferences.currencyCode,
            onDismiss = { recordingForTenant = null },
            onConfirm = { expected, paid, notes, alsoRecordIncome ->
                onRecordPayment(tenant.id, selectedYear, selectedMonth, expected, paid, notes, alsoRecordIncome)
                recordingForTenant = null
            }
        )
    }

    historyTenant?.let { tenant ->
        val tenantHistory = payments.filter { it.tenantId == tenant.id }
        AlertDialog(
            onDismissRequest = { historyTenant = null },
            title = { Text("${tenant.name} — Payment History") },
            text = {
                if (tenantHistory.isEmpty()) {
                    Text("No rent payments recorded yet for this tenant.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tenantHistory.take(12).forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        "${EthiopianCalendar.monthNameAmharic(p.ethiopianMonth)} ${p.ethiopianYear} (${p.status})",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        "Paid ${formatCurrency(p.paidAmount, preferences.currencyCode)} / ${formatCurrency(p.expectedAmount, preferences.currencyCode)}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                                    )
                                }
                                IconButton(onClick = { onDeletePayment(p.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete record", tint = CoralExpense, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { historyTenant = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun TenantEditorDialog(
    existing: TenantEntity?,
    defaultYear: Int,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (TenantEntity) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var phone by remember { mutableStateOf(existing?.phoneNumber.orEmpty()) }
    var unit by remember { mutableStateOf(existing?.unitLabel.orEmpty()) }
    var rent by remember { mutableStateOf(existing?.expectedMonthlyRent?.takeIf { it > 0 }?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Tenant" else "Edit Tenant")
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete tenant", tint = CoralExpense)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tenant Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("tenant_name_input"))
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("House / Room Label (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = rent,
                    onValueChange = { rent = it },
                    label = { Text("Expected Monthly Rent (ETB)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tenant_rent_input")
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val rentVal = rent.replace(",", "").toDoubleOrNull() ?: 0.0
            Button(
                onClick = {
                    onSave(
                        (existing ?: TenantEntity(name = name, expectedMonthlyRent = rentVal, startEthYear = defaultYear)).copy(
                            name = name.trim(),
                            phoneNumber = phone.trim(),
                            unitLabel = unit.trim(),
                            expectedMonthlyRent = rentVal,
                            notes = notes.trim()
                        )
                    )
                },
                enabled = name.isNotBlank() && rentVal > 0.0,
                modifier = Modifier.testTag("save_tenant_btn")
            ) { Text("Save") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RecordRentPaymentDialog(
    tenant: TenantEntity,
    ethYear: Int,
    ethMonth: Int,
    alreadyPaid: Double,
    currencyCode: String,
    onDismiss: () -> Unit,
    onConfirm: (expected: Double, paid: Double, notes: String, alsoRecordIncome: Boolean) -> Unit
) {
    val remaining = (tenant.expectedMonthlyRent - alreadyPaid).coerceAtLeast(0.0)
    var paidText by remember { mutableStateOf(if (remaining > 0) remaining.toString() else tenant.expectedMonthlyRent.toString()) }
    var notes by remember { mutableStateOf("") }
    var alsoAddIncome by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Rent — ${tenant.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${EthiopianCalendar.monthLabelBilingual(ethMonth)} $ethYear • Expected: ${formatCurrency(tenant.expectedMonthlyRent, currencyCode)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (alreadyPaid > 0) {
                    Text(
                        "Already paid this month: ${formatCurrency(alreadyPaid, currencyCode)} (supports partial payments)",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldIncome
                    )
                }
                OutlinedTextField(
                    value = paidText,
                    onValueChange = { paidText = it },
                    label = { Text("Payment Amount ($currencyCode)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Receipt Ref (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoAddIncome, onCheckedChange = { alsoAddIncome = it })
                    Text("Also log under Income (የቤት ኪራይ)", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            val paidVal = paidText.replace(",", "").toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onConfirm(tenant.expectedMonthlyRent, paidVal, notes, alsoAddIncome) },
                enabled = paidVal > 0.0
            ) { Text("Save Payment") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
