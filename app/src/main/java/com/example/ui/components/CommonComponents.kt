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
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import com.example.data.repository.SuggestedReason
import com.example.domain.InternalTransferEngine
import com.example.domain.StatementDirectionInfo
import com.example.domain.TransactionReasonSuggestion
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
    direction: StatementDirectionInfo? = null,
    modifier: Modifier = Modifier
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val isPending = transaction.needsReason
    val isSkipped = transaction.isSkippedReason
    val txCurrency = transaction.currency.ifBlank { currencyCode }
    val accent = when {
        transaction.isInternalTransfer -> ElectricBlueBright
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
        isSkipped -> "Skipped"
        isPending -> if (isIncome) "Income • Pending reason" else "Expense • Pending reason"
        !isIncome -> DefaultFinanceCatalog.normalizeExpenseCategoryName(transaction.categoryNameSnapshot)
            .ifBlank { transaction.reasonText.ifBlank { "Expense" } }
        else -> transaction.categoryNameSnapshot
            .ifBlank { transaction.reasonText.ifBlank { "Income" } }
    }
    val primaryTitle = when {
        direction != null && (
            transaction.isInternalTransfer ||
                (transaction.transactionSubtype != TransactionSubtype.DEBIT &&
                    InternalTransferEngine.isUnidentifiedInstitutionName(transaction.counterpartyName))
            ) ->
            InternalTransferEngine.formatRouteLabel(direction.sendingInstitution, direction.receivingInstitution)
        else -> transaction.displayCounterpartyName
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
            color = when {
                isPending -> AmberPending.copy(alpha = 0.55f)
                transaction.isInternalTransfer -> ElectricBlueBright.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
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
                fallbackName = transaction.bankName.ifBlank { InternalTransferEngine.OTHER_BANK_LABEL },
                size = 42.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = primaryTitle,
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
                        color = if (isPending || isSkipped) AmberPending else accent
                    )
                    if (transaction.subcategoryNameSnapshot.isNotBlank() && !transaction.isInternalTransfer) {
                        BadgePill(
                            text = transaction.subcategoryNameSnapshot,
                            color = ElectricBlueBright
                        )
                    }
                    SourceMiniTag(source = transaction.source, bankName = transaction.bankName)
                }
                if (!isPending && !isSkipped && transaction.reasonText.isNotBlank() &&
                    !transaction.reasonText.equals(transaction.categoryNameSnapshot, ignoreCase = true)
                ) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Reason: ${transaction.reasonText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                if ((isPending || isSkipped) && onConfirmReasonClick != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onConfirmReasonClick
                    ) {
                        Text("Add Reason", style = MaterialTheme.typography.labelSmall, color = AmberPending)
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
        TransactionSource.BANK_SMS -> bankName.ifBlank { InternalTransferEngine.OTHER_BANK_LABEL } + " SMS"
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
 * Interactive Transaction Reason Selection & Editing Dialog for BOTH Incoming and Outgoing
 * transactions (opened from notifications, dashboard queue, pending screen, or ledger).
 *
 * IMPORTANT: Intelligent suggestions are strictly advisory — they are NEVER pre-selected or
 * auto-saved without the user explicitly tapping a suggestion, category, or typing a custom reason.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfirmExpenseReasonDialog(
    transaction: TransactionEntity,
    suggestions: List<SuggestedReason>,
    smartSuggestions: List<TransactionReasonSuggestion> = emptyList(),
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    incomeCategories: List<IncomeCategoryEntity> = emptyList(),
    currencyCode: String,
    onDismiss: () -> Unit,
    onSkipLater: (() -> Unit)? = null,
    onConfirm: (categoryId: Long?, subcategoryId: Long?, reasonText: String, notes: String, manualRecipient: String?) -> Unit
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val isEditingExisting = transaction.hasSavedReason
    val accent = if (isIncome) EmeraldIncome else CoralExpense

    // Strictly start with the transaction's already-saved values (null / blank for uncategorized items).
    // Unconfirmed suggestions are NEVER pre-saved as a user-provided reason.
    var selectedCatId by remember(transaction.id) { mutableStateOf(transaction.categoryId) }
    var selectedSubId by remember(transaction.id) { mutableStateOf(transaction.subcategoryId) }
    var reasonText by remember(transaction.id) { mutableStateOf(transaction.reasonText) }
    var manualRecipient by remember(transaction.id) { mutableStateOf(transaction.counterpartyName) }
    var notes by remember(transaction.id) { mutableStateOf(transaction.notes) }

    val availableSubs = remember(selectedCatId, expenseSubcategories, isIncome) {
        if (!isIncome && selectedCatId != null) {
            expenseSubcategories.filter { it.categoryId == selectedCatId }
        } else emptyList()
    }
    val canSave = selectedCatId != null || reasonText.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            isEditingExisting -> "Edit Transaction Reason"
                            isIncome -> "Incoming Transaction Reason"
                            else -> "Outgoing Expense Reason"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BadgePill(
                        text = if (isIncome) "Incoming / ገቢ" else "Outgoing / ወጪ",
                        color = accent
                    )
                    Text(
                        text = if (isIncome) {
                            "+${formatCurrency(transaction.amount, currencyCode)} ← ${transaction.displayCounterpartyName}"
                        } else if (transaction.counterpartyName.isNotBlank()) {
                            "-${formatCurrency(transaction.amount, currencyCode)} → ${transaction.counterpartyName}"
                        } else {
                            "-${formatCurrency(transaction.amount, currencyCode)} • ${transaction.displayCounterpartyName}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val combinedSuggestions = remember(smartSuggestions, suggestions) {
                    if (smartSuggestions.isNotEmpty()) {
                        smartSuggestions
                    } else {
                        suggestions.map { s ->
                            TransactionReasonSuggestion(
                                categoryId = s.categoryId,
                                categoryName = s.categoryName,
                                subcategoryId = s.subcategoryId,
                                subcategoryName = s.subcategoryName,
                                suggestedReasonText = s.reasonText,
                                source = com.example.domain.SuggestionSource.LEARNED_MEMORY,
                                badgeLabel = "${s.usageCount}×",
                                score = s.score
                            )
                        }
                    }
                }

                if (combinedSuggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricBlueBright.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, ElectricBlueBright.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = "Suggested categories",
                                    tint = ElectricBlueBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Suggested for ${transaction.displayCounterpartyName} (tap to apply)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricBlueBright,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                combinedSuggestions.take(4).forEach { s ->
                                    val label = if (s.subcategoryName.isNotBlank()) {
                                        "${s.categoryName} • ${s.subcategoryName} (${s.badgeLabel})"
                                    } else {
                                        "${s.categoryName} (${s.badgeLabel})"
                                    }
                                    FilterChip(
                                        selected = selectedCatId == s.categoryId && selectedSubId == s.subcategoryId,
                                        onClick = {
                                            selectedCatId = s.categoryId
                                            selectedSubId = s.subcategoryId
                                            reasonText = s.suggestedReasonText.ifBlank { s.categoryName }
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = if (isIncome) "Income Category (Optional if custom reason entered)" else "Expense Category (Optional if custom reason entered)",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isIncome) {
                        incomeCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = {
                                    selectedCatId = if (selectedCatId == cat.id) null else cat.id
                                },
                                label = { Text(cat.name, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    } else {
                        expenseCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = {
                                    selectedCatId = if (selectedCatId == cat.id) null else cat.id
                                    selectedSubId = null
                                },
                                label = { Text(cat.name, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }

                if (!isIncome && availableSubs.isNotEmpty()) {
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
                    label = { Text("Custom Reason / Description") },
                    placeholder = { Text(if (isIncome) "e.g., Monthly salary, Rent, Refund" else "e.g., Groceries, Coffee, Taxi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reason_text_input")
                )

                OutlinedTextField(
                    value = manualRecipient,
                    onValueChange = { manualRecipient = it },
                    label = { Text(if (isIncome) "Sender / Source (Optional)" else "Recipient / Merchant (Optional)") },
                    placeholder = { Text(if (isIncome) "e.g., Employer, Tenant, Family" else "e.g., Shop, Pharmacy, ATM") },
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
                    val recipientOverride = manualRecipient.trim().ifEmpty { null }
                    onConfirm(selectedCatId, selectedSubId, reasonText, notes, recipientOverride)
                },
                enabled = canSave,
                modifier = Modifier.testTag("confirm_reason_save_btn")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isEditingExisting) "Update Reason" else "Save Reason")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isEditingExisting && onSkipLater != null) {
                    TextButton(
                        onClick = onSkipLater,
                        modifier = Modifier.testTag("skip_reason_later_btn")
                    ) {
                        Text("Answer Later")
                    }
                } else {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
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
    onRequestLinkTransfer: ((TransactionEntity) -> Unit)? = null,
    onRequestUnlinkTransfer: ((Long) -> Unit)? = null,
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
                                leadingIcon = {
                                    InstitutionLogo(
                                        institutionId = acc.institutionId,
                                        fallbackName = acc.institutionName,
                                        size = 18.dp
                                    )
                                },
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

                if (existing != null) {
                    if (existing.isInternalTransfer && onRequestUnlinkTransfer != null) {
                        OutlinedButton(
                            onClick = { onRequestUnlinkTransfer(existing.id) },
                            modifier = Modifier.fillMaxWidth().testTag("edit_unlink_transfer_btn")
                        ) {
                            Text("Unlink Internal Transfer")
                        }
                    } else if (!existing.isInternalTransfer && onRequestLinkTransfer != null) {
                        OutlinedButton(
                            onClick = { onRequestLinkTransfer(existing) },
                            modifier = Modifier.fillMaxWidth().testTag("edit_link_transfer_btn")
                        ) {
                            Text("Pair / Link with Another Account Transfer")
                        }
                    }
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
