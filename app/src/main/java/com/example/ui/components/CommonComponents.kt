package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.AccountEntity
import com.example.data.db.CalendarSystem
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.ExpenseSubcategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.SuggestedReason
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import androidx.compose.material3.Switch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

fun formatCurrency(amount: Double, currencyCode: String = "ETB"): String {
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "${nf.format(amount)} $currencyCode"
}

fun formatCompactAmount(amount: Double): String {
    val a = abs(amount)
    val sign = if (amount < 0) "-" else ""
    return when {
        a >= 1_000_000 -> String.format(Locale.US, "%s%.1fM", sign, a / 1_000_000.0)
        a >= 1_000 -> String.format(Locale.US, "%s%.1fk", sign, a / 1_000.0)
        else -> String.format(Locale.US, "%s%.0f", sign, a)
    }
}

@Composable
fun SectionCard(
    title: String? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (title != null || trailing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (title != null) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (trailing != null) trailing()
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TransactionRowItem(
    transaction: TransactionEntity,
    calendarSystem: String,
    currencyCode: String,
    onClick: () -> Unit,
    onConfirmReasonClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val isPending = transaction.status == TransactionStatus.PENDING_REASON && !isIncome && !transaction.isInternalTransfer
    val txCurrency = transaction.currency.ifBlank { currencyCode }
    val accent = when {
        transaction.isInternalTransfer -> ElectricBlueBright
        isPending -> AmberPending
        isIncome -> EmeraldIncome
        else -> CoralExpense
    }
    val dateText = EthiopianCalendar.formatDateForSystem(
        epochMillis = transaction.timestampEpochMillis,
        useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN,
        ethYear = transaction.ethiopianYear.takeIf { it > 0 },
        ethMonth = transaction.ethiopianMonth.takeIf { it in 1..13 },
        ethDay = transaction.ethiopianDay.takeIf { it in 1..30 }
    )
    val categoryDisplay = when {
        transaction.isInternalTransfer -> "Internal Transfer"
        isPending -> "Pending reason"
        !isIncome -> DefaultFinanceCatalog.normalizeExpenseCategoryName(transaction.categoryNameSnapshot).ifBlank { "Expense" }
        else -> transaction.categoryNameSnapshot.ifBlank { "Income" }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPending) AmberPending.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstitutionLogo(
                institutionId = transaction.institutionId,
                fallbackName = transaction.bankName.ifBlank { "Bank" },
                size = 42.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.displayCounterpartyName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(
                        text = categoryDisplay,
                        color = accent
                    )
                    if (transaction.subcategoryNameSnapshot.isNotBlank() && !transaction.isInternalTransfer) {
                        BadgePill(
                            text = transaction.subcategoryNameSnapshot,
                            color = ElectricBlueBright
                        )
                    }
                    SourceMiniTag(source = transaction.source, bankName = transaction.bankName)
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = buildString {
                        append(dateText)
                        if (transaction.timeString.isNotBlank()) append(" • ${transaction.timeString}")
                        if (transaction.referenceNumber.isNotBlank()) append(" • ${transaction.referenceNumber}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${if (isIncome) "+" else "-"}${formatCurrency(transaction.amount, txCurrency)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                    color = if (transaction.isInternalTransfer) ElectricBlueBright else if (isIncome) EmeraldIncome else CoralExpense,
                    fontWeight = FontWeight.Bold
                )
                if (TransactionSource.isSmsSource(transaction.source) && transaction.accountBalanceAfter != null) {
                    Text(
                        text = "Bal: ${formatCurrency(transaction.accountBalanceAfter, txCurrency)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isPending && onConfirmReasonClick != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onConfirmReasonClick,
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Assign Reason", style = MaterialTheme.typography.labelSmall, color = AmberPending)
                    }
                }
            }
        }
    }
}

@Composable
fun BadgePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SourceMiniTag(source: String, bankName: String = "") {
    val label = when (source) {
        TransactionSource.CBE_SMS -> bankName.ifBlank { "CBE" } + " SMS"
        TransactionSource.BANK_SMS -> bankName.ifBlank { "Bank" } + " SMS"
        TransactionSource.EXCEL_IMPORT -> "Excel"
        else -> bankName.ifBlank { "Manual" }
    }
    val tint = when {
        TransactionSource.isSmsSource(source) -> ElectricBlueBright
        source == TransactionSource.EXCEL_IMPORT -> Color(0xFF8B5CF6)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

/**
 * Interactive Smart Expense Reason Selection Dialog (opened from notifications, dashboard banner, or ledger).
 * Displays Smart Reason Memory suggestions first, followed by the 8 default categories and subcategories.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfirmExpenseReasonDialog(
    transaction: TransactionEntity,
    suggestions: List<SuggestedReason>,
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    currencyCode: String,
    onDismiss: () -> Unit,
    onConfirm: (categoryId: Long, subcategoryId: Long?, reasonText: String, notes: String, manualRecipient: String?) -> Unit
) {
    val initialCatId = transaction.categoryId
        ?: suggestions.firstOrNull()?.categoryId
        ?: expenseCategories.firstOrNull()?.id
    val initialSubId = transaction.subcategoryId ?: suggestions.firstOrNull()?.subcategoryId

    var selectedCatId by remember(transaction.id) { mutableStateOf(initialCatId) }
    var selectedSubId by remember(transaction.id) { mutableStateOf(initialSubId) }
    var reasonText by remember(transaction.id) {
        mutableStateOf(transaction.reasonText.ifBlank { suggestions.firstOrNull()?.reasonText.orEmpty() })
    }
    var manualRecipient by remember(transaction.id) { mutableStateOf(transaction.counterpartyName) }
    var notes by remember(transaction.id) { mutableStateOf(transaction.notes) }

    val availableSubs = remember(selectedCatId, expenseSubcategories) {
        expenseSubcategories.filter { it.categoryId == selectedCatId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Confirm Expense Reason", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (transaction.counterpartyName.isNotBlank()) {
                        "${formatCurrency(transaction.amount, currencyCode)} → ${transaction.counterpartyName}"
                    } else {
                        "${formatCurrency(transaction.amount, currencyCode)} • ${transaction.displayCounterpartyName}"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = CoralExpense
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (suggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricBlueBright.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, ElectricBlueBright.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = "Smart Reason Memory",
                                    tint = ElectricBlueBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Smart Reason Memory for ${transaction.displayCounterpartyName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricBlueBright,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                suggestions.take(4).forEach { s ->
                                    val label = if (s.subcategoryName.isNotBlank()) {
                                        "${s.categoryName} • ${s.subcategoryName} (${s.usageCount}×)"
                                    } else {
                                        "${s.categoryName} (${s.usageCount}×)"
                                    }
                                    FilterChip(
                                        selected = selectedCatId == s.categoryId && selectedSubId == s.subcategoryId,
                                        onClick = {
                                            selectedCatId = s.categoryId
                                            selectedSubId = s.subcategoryId
                                            reasonText = s.reasonText
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }

                Text("Expense Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    expenseCategories.forEach { cat ->
                        FilterChip(
                            selected = selectedCatId == cat.id,
                            onClick = {
                                selectedCatId = cat.id
                                selectedSubId = null
                                if (reasonText.isBlank()) reasonText = cat.name
                            },
                            label = { Text(cat.name, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                if (availableSubs.isNotEmpty()) {
                    Text("Subcategory", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableSubs.forEach { sub ->
                            FilterChip(
                                selected = selectedSubId == sub.id,
                                onClick = {
                                    selectedSubId = if (selectedSubId == sub.id) null else sub.id
                                    if (selectedSubId != null) reasonText = sub.name
                                },
                                label = { Text(sub.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Reason / Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reason_text_input")
                )

                OutlinedTextField(
                    value = manualRecipient,
                    onValueChange = { manualRecipient = it },
                    label = { Text("Recipient / Merchant (Optional)") },
                    placeholder = { Text("e.g., Shop, Pharmacy, ATM") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("optional_recipient_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Optional Notes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val catId = selectedCatId ?: return@Button
                    val recipientOverride = manualRecipient.trim().ifEmpty { null }
                    onConfirm(catId, selectedSubId, reasonText, notes, recipientOverride)
                },
                enabled = selectedCatId != null,
                modifier = Modifier.testTag("confirm_reason_save_btn")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Confirm & Remember")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep Pending") }
        }
    )
}

/**
 * Dialog to manually create or edit an Income or Expense transaction across any bank or wallet account.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionDialog(
    initialType: String = TransactionType.EXPENSE,
    existing: TransactionEntity? = null,
    accounts: List<AccountEntity> = emptyList(),
    incomeCategories: List<IncomeCategoryEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    onDismiss: () -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onSave: (
        type: String,
        amount: Double,
        counterparty: String,
        categoryId: Long?,
        subcategoryId: Long?,
        reason: String,
        notes: String,
        reference: String,
        accountId: Long?,
        isInternalTransfer: Boolean
    ) -> Unit
) {
    var txType by remember { mutableStateOf(existing?.type ?: initialType) }
    var amountText by remember { mutableStateOf(existing?.amount?.toString().orEmpty()) }
    var counterparty by remember { mutableStateOf(existing?.counterpartyName.orEmpty()) }
    var selectedCatId by remember { mutableStateOf(existing?.categoryId) }
    var selectedSubId by remember { mutableStateOf(existing?.subcategoryId) }
    var reason by remember { mutableStateOf(existing?.reasonText.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var reference by remember { mutableStateOf(existing?.referenceNumber.orEmpty()) }
    var selectedAccountId by remember {
        mutableStateOf(existing?.accountId ?: accounts.firstOrNull { it.isPrimary }?.id ?: accounts.firstOrNull()?.id)
    }
    var isInternalTransfer by remember { mutableStateOf(existing?.isInternalTransfer ?: false) }

    val availableSubs = remember(selectedCatId, expenseSubcategories) {
        expenseSubcategories.filter { it.categoryId == selectedCatId }
    }
    val activeCurrency = accounts.firstOrNull { it.id == selectedAccountId }?.currency ?: existing?.currency ?: "ETB"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (existing == null) "Record Transaction" else "Edit Transaction",
                    style = MaterialTheme.typography.titleLarge
                )
                if (existing != null && onDelete != null) {
                    IconButton(onClick = { onDelete(existing.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete transaction", tint = CoralExpense)
                    }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = txType == TransactionType.EXPENSE,
                        onClick = { txType = TransactionType.EXPENSE; selectedCatId = null; selectedSubId = null },
                        label = { Text("Expense / ወጪ") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = txType == TransactionType.INCOME,
                        onClick = { txType = TransactionType.INCOME; selectedCatId = null; selectedSubId = null },
                        label = { Text("Income / ገቢ") },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (accounts.isNotEmpty()) {
                    Text("Account / Wallet", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        accounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = acc.id },
                                label = {
                                    Text(
                                        "${acc.institutionName.take(14)} (${acc.currency})",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount ($activeCurrency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tx_amount_input")
                )

                OutlinedTextField(
                    value = counterparty,
                    onValueChange = { counterparty = it },
                    label = { Text(if (txType == TransactionType.INCOME) "Sender / Source" else "Recipient") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tx_counterparty_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Internal own-account transfer", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Excluded from consolidated Income/Expenses",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isInternalTransfer, onCheckedChange = { isInternalTransfer = it })
                }

                Text(
                    if (txType == TransactionType.INCOME) "Income Category" else "Expense Category",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (txType == TransactionType.INCOME) {
                        incomeCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id },
                                label = { Text(cat.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    } else {
                        expenseCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id; selectedSubId = null },
                                label = { Text(cat.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                if (txType == TransactionType.EXPENSE && availableSubs.isNotEmpty()) {
                    Text("Subcategory", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableSubs.forEach { sub ->
                            FilterChip(
                                selected = selectedSubId == sub.id,
                                onClick = {
                                    selectedSubId = if (selectedSubId == sub.id) null else sub.id
                                    if (selectedSubId != null && reason.isBlank()) reason = sub.name
                                },
                                label = { Text(sub.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = reference,
                    onValueChange = { reference = it },
                    label = { Text("Reference No. (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val parsedAmount = amountText.replace(",", "").toDoubleOrNull()
            Button(
                onClick = {
                    if (parsedAmount != null && parsedAmount > 0.0) {
                        onSave(
                            txType,
                            parsedAmount,
                            counterparty.ifBlank { if (txType == TransactionType.INCOME) "Manual Income" else "Manual Expense" },
                            selectedCatId,
                            selectedSubId,
                            reason,
                            notes,
                            reference,
                            selectedAccountId,
                            isInternalTransfer
                        )
                    }
                },
                enabled = parsedAmount != null && parsedAmount > 0.0,
                modifier = Modifier.testTag("save_transaction_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                colors = ButtonDefaults.outlinedButtonColors()
            ) { Text("Cancel") }
        }
    )
}

/**
 * Interactive drill-down modal showing the exact matching transactions behind any tapped chart bar,
 * donut category slice, or balance history point.
 */
@Composable
fun ChartDrillDownDialog(
    title: String,
    transactions: List<TransactionEntity>,
    calendarSystem: String,
    currencyCode: String,
    onDismiss: () -> Unit,
    onSelectTransaction: (TransactionEntity) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${transactions.size} matching transaction(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                transactions.take(25).forEach { tx ->
                    TransactionRowItem(
                        transaction = tx,
                        calendarSystem = calendarSystem,
                        currencyCode = currencyCode,
                        onClick = {
                            onDismiss()
                            onSelectTransaction(tx)
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
