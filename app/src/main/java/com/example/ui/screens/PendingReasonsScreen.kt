package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.CalendarSystem
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.ExpenseSubcategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.InternalTransferEngine
import com.example.domain.ReasonQueueStats
import com.example.domain.TransactionReasonSuggestion
import com.example.ui.components.BadgePill
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily

private enum class PendingFilter {
    ALL,
    OUTGOING,
    INCOMING,
    SKIPPED
}

private enum class QueueViewMode {
    QUEUE_LIST,
    ONE_BY_ONE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PendingReasonsScreen(
    allTransactions: List<TransactionEntity>,
    pendingReasons: List<TransactionEntity>,
    skippedReasons: List<TransactionEntity> = emptyList(),
    reasonStats: ReasonQueueStats = remember(allTransactions) { InternalTransferEngine.computeReasonStats(allTransactions) },
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    preferences: UserPreferenceEntity,
    isBusy: Boolean,
    loadSuggestions: suspend (TransactionEntity) -> List<TransactionReasonSuggestion>,
    onConfirmSingle: (txId: Long, catId: Long?, subId: Long?, reasonText: String, notes: String, manualCounterparty: String?) -> Unit,
    onBatchConfirm: (txIds: List<Long>, expectedType: String, catId: Long?, subId: Long?, reasonText: String, notes: String) -> Unit,
    onSkip: (Long) -> Unit,
    onPassAll: () -> Unit = {},
    onUnskip: (Long) -> Unit = {},
    onOpenReasonDialog: (TransactionEntity) -> Unit,
    onScanInbox: () -> Unit
) {
    var filter by remember { mutableStateOf(PendingFilter.ALL) }
    var viewMode by remember { mutableStateOf(QueueViewMode.QUEUE_LIST) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var showBatchDialog by remember { mutableStateOf(false) }
    var showPassAllConfirmDialog by remember { mutableStateOf(false) }

    val completionFraction = reasonStats.completionFraction
    val outgoingPendingCount = remember(pendingReasons) { pendingReasons.count { it.type == TransactionType.EXPENSE } }
    val incomingPendingCount = remember(pendingReasons) { pendingReasons.count { it.type == TransactionType.INCOME } }

    val isShowingSkipped = filter == PendingFilter.SKIPPED
    val filteredQueue = remember(pendingReasons, skippedReasons, filter) {
        when (filter) {
            PendingFilter.ALL -> pendingReasons
            PendingFilter.OUTGOING -> pendingReasons.filter { it.type == TransactionType.EXPENSE }
            PendingFilter.INCOMING -> pendingReasons.filter { it.type == TransactionType.INCOME }
            PendingFilter.SKIPPED -> skippedReasons
        }
    }

    // Keep selectedIds valid when queue updates
    LaunchedEffect(pendingReasons, isShowingSkipped) {
        if (isShowingSkipped) {
            selectedIds.clear()
            selectionMode = false
        } else {
            val validIds = pendingReasons.map { it.id }.toSet()
            selectedIds.removeAll { it !in validIds }
            if (selectedIds.isEmpty()) selectionMode = false
        }
    }

    val selectedType: String? = remember(selectedIds.toList(), pendingReasons) {
        val firstId = selectedIds.firstOrNull() ?: return@remember null
        pendingReasons.firstOrNull { it.id == firstId }?.type
    }

    Scaffold(
        bottomBar = {
            if (selectionMode && !isShowingSkipped && selectedIds.isNotEmpty() && selectedType != null) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedIds.size} ${if (selectedType == TransactionType.INCOME) "incoming" else "outgoing"} selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Assign one category or custom reason together",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { showBatchDialog = true },
                            modifier = Modifier.testTag("batch_categorize_apply_btn")
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Categorize (${selectedIds.size})")
                        }
                    }
                }
            }
        }
    ) { innerPad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding())
                .testTag("pending_reasons_screen"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 4-Counter Summary & Completion Progress Card
            item {
                SectionCard(
                    title = "Transaction Reason Progress",
                    subtitle = if (reasonStats.totalTransactions == 0) {
                        "Import bank or wallet SMS to build your queue"
                    } else {
                        "${(completionFraction * 100).toInt()}% categorized • historical imports stay quiet"
                    },
                    trailing = {
                        FilledTonalButton(
                            onClick = onScanInbox,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("pending_queue_sync_sms_btn")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sync SMS", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator(
                            progress = { completionFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .testTag("pending_completion_progress"),
                            color = if (reasonStats.pendingReasons == 0) EmeraldIncome else ElectricBlueBright,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        // Required 4 counters
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReasonStatPill(
                                    label = "Total transactions",
                                    value = reasonStats.totalTransactions.toString(),
                                    accent = ElectricBlueBright,
                                    modifier = Modifier.weight(1f).testTag("stat_total_transactions")
                                )
                                ReasonStatPill(
                                    label = "Categorized",
                                    value = reasonStats.categorizedTransactions.toString(),
                                    accent = EmeraldIncome,
                                    modifier = Modifier.weight(1f).testTag("stat_categorized_transactions")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReasonStatPill(
                                    label = "Pending reasons",
                                    value = reasonStats.pendingReasons.toString(),
                                    accent = AmberPending,
                                    modifier = Modifier.weight(1f).testTag("stat_pending_reasons")
                                )
                                ReasonStatPill(
                                    label = "Skipped",
                                    value = reasonStats.skippedTransactions.toString(),
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).testTag("stat_skipped_transactions")
                                )
                            }
                        }

                        // Bulk Actions Row
                        if (pendingReasons.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (filter == PendingFilter.SKIPPED) filter = PendingFilter.ALL
                                        viewMode = QueueViewMode.ONE_BY_ONE
                                        selectionMode = false
                                        selectedIds.clear()
                                    },
                                    modifier = Modifier.weight(1f).testTag("bulk_answer_pending_btn"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        "Answer Pending",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = { showPassAllConfirmDialog = true },
                                    modifier = Modifier.weight(1f).testTag("bulk_pass_all_btn"),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Rounded.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        "Pass All",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Filter Chips (Always visible when either active pending or skipped exists)
            if (pendingReasons.isNotEmpty() || skippedReasons.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = filter == PendingFilter.ALL,
                                onClick = { filter = PendingFilter.ALL },
                                label = { Text("Pending (${pendingReasons.size})") },
                                modifier = Modifier.testTag("filter_pending_all")
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter == PendingFilter.OUTGOING,
                                onClick = { filter = PendingFilter.OUTGOING },
                                label = { Text("Outgoing / ወጪ ($outgoingPendingCount)") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter == PendingFilter.INCOMING,
                                onClick = { filter = PendingFilter.INCOMING },
                                label = { Text("Incoming / ገቢ ($incomingPendingCount)") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = filter == PendingFilter.SKIPPED,
                                onClick = {
                                    filter = PendingFilter.SKIPPED
                                    viewMode = QueueViewMode.QUEUE_LIST
                                },
                                label = { Text("Skipped (${skippedReasons.size})") },
                                modifier = Modifier.testTag("filter_pending_skipped")
                            )
                        }
                    }
                }
            }

            if (filteredQueue.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = if (isShowingSkipped) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        else EmeraldIncome.copy(alpha = 0.09f),
                        border = BorderStroke(
                            1.dp,
                            if (isShowingSkipped) MaterialTheme.colorScheme.outlineVariant
                            else EmeraldIncome.copy(alpha = 0.4f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isShowingSkipped) MaterialTheme.colorScheme.surfaceVariant
                                        else EmeraldIncome.copy(alpha = 0.18f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isShowingSkipped) Icons.Rounded.SkipNext else Icons.Rounded.CheckCircle,
                                    contentDescription = if (isShowingSkipped) "No skipped transactions" else "All caught up",
                                    tint = if (isShowingSkipped) MaterialTheme.colorScheme.onSurfaceVariant else EmeraldIncome,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = when {
                                    isShowingSkipped -> "No Skipped Transactions"
                                    filter == PendingFilter.OUTGOING -> "No Outgoing Pending Reasons"
                                    filter == PendingFilter.INCOMING -> "No Incoming Pending Reasons"
                                    else -> "All Caught Up!"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    isShowingSkipped -> "Transactions you skip or dismiss with Pass All will appear here so you can answer them anytime."
                                    reasonStats.totalTransactions == 0 -> "No uncategorized transactions yet. Sync your device SMS inbox anytime to import bank and wallet alerts."
                                    skippedReasons.isNotEmpty() -> "Your active pending queue is empty. ${skippedReasons.size} skipped transaction(s) remain safely in your ledger and Skipped tab."
                                    else -> "Every transaction has a saved reason. New bank or wallet SMS transactions will appear here automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // Mode Switcher (Queue List & Batch vs One-at-a-Time) for active queue
                if (!isShowingSkipped) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = viewMode == QueueViewMode.ONE_BY_ONE,
                                onClick = {
                                    viewMode = QueueViewMode.ONE_BY_ONE
                                    selectionMode = false
                                    selectedIds.clear()
                                },
                                leadingIcon = { Icon(Icons.Rounded.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("One at a Time") },
                                modifier = Modifier.weight(1f).testTag("mode_one_by_one_chip")
                            )
                            FilterChip(
                                selected = viewMode == QueueViewMode.QUEUE_LIST,
                                onClick = { viewMode = QueueViewMode.QUEUE_LIST },
                                leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Queue & Batch") },
                                modifier = Modifier.weight(1f).testTag("mode_queue_list_chip")
                            )
                        }
                    }
                }

                if (!isShowingSkipped && viewMode == QueueViewMode.ONE_BY_ONE) {
                    val activeItem = filteredQueue.firstOrNull()
                    if (activeItem != null) {
                        item(key = "focus_${activeItem.id}") {
                            OneAtATimeReasonCard(
                                transaction = activeItem,
                                queueIndex = 1,
                                queueTotal = filteredQueue.size,
                                expenseCategories = expenseCategories,
                                expenseSubcategories = expenseSubcategories,
                                incomeCategories = incomeCategories,
                                calendarSystem = preferences.calendarSystem,
                                defaultCurrency = preferences.currencyCode,
                                loadSuggestions = loadSuggestions,
                                onConfirm = { catId, subId, reasonText, notes, manualCp ->
                                    onConfirmSingle(activeItem.id, catId, subId, reasonText, notes, manualCp)
                                },
                                onSkip = { onSkip(activeItem.id) }
                            )
                        }
                    }
                } else {
                    if (!isShowingSkipped) {
                        // Multi-select toggle bar
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (selectionMode) {
                                        "Tap ${if (selectedType == TransactionType.INCOME) "incoming" else if (selectedType == TransactionType.EXPENSE) "outgoing" else ""} items to group together"
                                    } else {
                                        "${filteredQueue.size} pending in queue"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        if (selectionMode) {
                                            selectionMode = false
                                            selectedIds.clear()
                                        } else {
                                            selectionMode = true
                                        }
                                    },
                                    modifier = Modifier.testTag("toggle_batch_select_btn")
                                ) {
                                    Text(if (selectionMode) "Cancel Select" else "Select Multiple")
                                }
                            }
                        }
                    } else {
                        item {
                            Text(
                                text = "${skippedReasons.size} skipped transaction(s) — kept safely in your ledger",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    items(filteredQueue, key = { it.id }) { tx ->
                        val isSelected = tx.id in selectedIds
                        val canSelect = !isShowingSkipped && (!selectionMode || selectedType == null || tx.type == selectedType)
                        PendingQueueItemCard(
                            transaction = tx,
                            calendarSystem = preferences.calendarSystem,
                            defaultCurrency = preferences.currencyCode,
                            selectionMode = !isShowingSkipped && selectionMode,
                            isSelected = isSelected,
                            canSelect = canSelect,
                            isSkippedItem = isShowingSkipped,
                            loadSuggestions = loadSuggestions,
                            onToggleSelect = {
                                if (!selectionMode) selectionMode = true
                                if (isSelected) {
                                    selectedIds.remove(tx.id)
                                    if (selectedIds.isEmpty()) selectionMode = false
                                } else if (canSelect) {
                                    selectedIds.add(tx.id)
                                }
                            },
                            onAnswerClick = { onOpenReasonDialog(tx) },
                            onSkipClick = { onSkip(tx.id) },
                            onRestoreClick = { onUnskip(tx.id) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showPassAllConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showPassAllConfirmDialog = false },
            title = { Text("Pass All Pending Reasons?") },
            text = {
                Text(
                    "All ${pendingReasons.size} unanswered reason request(s) will be dismissed from the pending queue.\n\n" +
                        "• Your financial transactions will NOT be deleted.\n" +
                        "• Account balances, dates, and amounts will NOT change.\n" +
                        "• Already categorized transactions remain untouched.\n" +
                        "• You can still answer any skipped transaction later from the Skipped tab or Ledger."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPassAllConfirmDialog = false
                        onPassAll()
                    },
                    modifier = Modifier.testTag("confirm_pass_all_btn")
                ) {
                    Text("Pass All (${pendingReasons.size})")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showPassAllConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBatchDialog && selectedIds.isNotEmpty() && selectedType != null) {
        BatchCategorizeDialog(
            selectedCount = selectedIds.size,
            transactionType = selectedType,
            expenseCategories = expenseCategories,
            expenseSubcategories = expenseSubcategories,
            incomeCategories = incomeCategories,
            onDismiss = { showBatchDialog = false },
            onConfirm = { catId, subId, reasonText, notes ->
                onBatchConfirm(selectedIds.toList(), selectedType, catId, subId, reasonText, notes)
                showBatchDialog = false
                selectedIds.clear()
                selectionMode = false
            }
        )
    }
}

@Composable
private fun ReasonStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OneAtATimeReasonCard(
    transaction: TransactionEntity,
    queueIndex: Int,
    queueTotal: Int,
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    calendarSystem: String,
    defaultCurrency: String,
    loadSuggestions: suspend (TransactionEntity) -> List<TransactionReasonSuggestion>,
    onConfirm: (categoryId: Long?, subcategoryId: Long?, reasonText: String, notes: String, manualCounterparty: String?) -> Unit,
    onSkip: () -> Unit
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val accent = if (isIncome) EmeraldIncome else CoralExpense
    val currency = transaction.currency.ifBlank { defaultCurrency }

    var suggestions by remember(transaction.id) { mutableStateOf<List<TransactionReasonSuggestion>>(emptyList()) }
    LaunchedEffect(transaction.id) {
        suggestions = loadSuggestions(transaction)
    }

    // IMPORTANT: Never pre-select unconfirmed suggestions! User must explicitly tap a suggestion,
    // choose a category, or type a custom reason before saving.
    var selectedCatId by remember(transaction.id) { mutableStateOf<Long?>(null) }
    var selectedSubId by remember(transaction.id) { mutableStateOf<Long?>(null) }
    var customReason by remember(transaction.id) { mutableStateOf("") }
    var manualCounterparty by remember(transaction.id) { mutableStateOf(transaction.counterpartyName) }
    var notes by remember(transaction.id) { mutableStateOf(transaction.notes) }

    val availableSubs = remember(selectedCatId, expenseSubcategories) {
        if (!isIncome && selectedCatId != null) {
            expenseSubcategories.filter { it.categoryId == selectedCatId }
        } else emptyList()
    }
    val dateText = EthiopianCalendar.formatDateForSystem(
        epochMillis = transaction.timestampEpochMillis,
        useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN,
        ethYear = transaction.ethiopianYear.takeIf { it > 0 },
        ethMonth = transaction.ethiopianMonth.takeIf { it in 1..13 },
        ethDay = transaction.ethiopianDay.takeIf { it in 1..30 }
    )
    val canSave = selectedCatId != null || customReason.trim().isNotEmpty()

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("one_by_one_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.45f))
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BadgePill(
                        text = if (isIncome) "Incoming / ገቢ" else "Outgoing / ወጪ",
                        color = accent
                    )
                    Text(
                        text = "$queueIndex of $queueTotal",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                InstitutionLogo(
                    institutionId = transaction.institutionId,
                    fallbackName = transaction.bankName.ifBlank { "Bank" },
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isIncome) {
                            "From: ${transaction.displayCounterpartyName}"
                        } else {
                            "To: ${transaction.displayCounterpartyName}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${transaction.bankName} • ${if (isIncome) "+" else "-"}${formatCurrency(transaction.amount, currency)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (suggestions.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ElectricBlueBright.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, ElectricBlueBright.copy(alpha = 0.32f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = "Suggested categories",
                                tint = ElectricBlueBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Suggested (tap to apply — never auto-saved)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricBlueBright,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            suggestions.forEach { s ->
                                FilterChip(
                                    selected = selectedCatId == s.categoryId && selectedSubId == s.subcategoryId,
                                    onClick = {
                                        selectedCatId = s.categoryId
                                        selectedSubId = s.subcategoryId
                                        customReason = s.suggestedReasonText.ifBlank { s.categoryName }
                                    },
                                    label = {
                                        Text(
                                            "${s.categoryName} • ${s.badgeLabel}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (isIncome) "Select Income Category" else "Select Expense Category",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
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

            if (availableSubs.isNotEmpty()) {
                Text("Subcategory (Optional)", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableSubs.forEach { sub ->
                        FilterChip(
                            selected = selectedSubId == sub.id,
                            onClick = {
                                selectedSubId = if (selectedSubId == sub.id) null else sub.id
                                if (selectedSubId != null && customReason.isBlank()) {
                                    customReason = sub.name
                                }
                            },
                            label = { Text(sub.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customReason,
                onValueChange = { customReason = it },
                label = { Text("Custom Reason (optional if category selected)") },
                placeholder = { Text(if (isIncome) "e.g., Freelance payment, Refund, Gift" else "e.g., Lunch with friends, Pharmacy") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("focus_custom_reason_input")
            )

            if (transaction.counterpartyName.isBlank()) {
                OutlinedTextField(
                    value = manualCounterparty,
                    onValueChange = { manualCounterparty = it },
                    label = { Text(if (isIncome) "Sender Name (Optional)" else "Merchant / Recipient (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.weight(1f).testTag("focus_skip_later_btn")
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Answer Later")
                }
                Button(
                    onClick = {
                        onConfirm(
                            selectedCatId,
                            selectedSubId,
                            customReason,
                            notes,
                            manualCounterparty.trim().ifEmpty { null }
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1.3f).testTag("focus_save_next_btn")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save & Next")
                }
            }
        }
    }
}

@Composable
private fun PendingQueueItemCard(
    transaction: TransactionEntity,
    calendarSystem: String,
    defaultCurrency: String,
    selectionMode: Boolean,
    isSelected: Boolean,
    canSelect: Boolean,
    isSkippedItem: Boolean = false,
    loadSuggestions: suspend (TransactionEntity) -> List<TransactionReasonSuggestion>,
    onToggleSelect: () -> Unit,
    onAnswerClick: () -> Unit,
    onSkipClick: () -> Unit,
    onRestoreClick: () -> Unit = {}
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val accent = if (isIncome) EmeraldIncome else CoralExpense
    val currency = transaction.currency.ifBlank { defaultCurrency }
    var topSuggestion by remember(transaction.id) { mutableStateOf<TransactionReasonSuggestion?>(null) }

    LaunchedEffect(transaction.id) {
        topSuggestion = loadSuggestions(transaction).firstOrNull()
    }

    val dateText = EthiopianCalendar.formatDateForSystem(
        epochMillis = transaction.timestampEpochMillis,
        useEthiopian = calendarSystem == CalendarSystem.ETHIOPIAN,
        ethYear = transaction.ethiopianYear.takeIf { it > 0 },
        ethMonth = transaction.ethiopianMonth.takeIf { it in 1..13 },
        ethDay = transaction.ethiopianDay.takeIf { it in 1..30 }
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (selectionMode) {
                    if (canSelect) onToggleSelect()
                } else {
                    onAnswerClick()
                }
            },
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) ElectricBlueBright.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) ElectricBlueBright else if (isSkippedItem) MaterialTheme.colorScheme.outlineVariant else accent.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { if (canSelect) onToggleSelect() },
                        enabled = canSelect
                    )
                }
                InstitutionLogo(
                    institutionId = transaction.institutionId,
                    fallbackName = transaction.bankName.ifBlank { "Bank" },
                    size = 38.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isIncome) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                            contentDescription = if (isIncome) "Incoming" else "Outgoing",
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = transaction.displayCounterpartyName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BadgePill(if (isIncome) "Incoming / ገቢ" else "Outgoing / ወጪ", accent)
                        if (isSkippedItem || transaction.reasonSkippedAt > 0L) {
                            BadgePill("Skipped", AmberPending)
                        }
                        Text(
                            text = "${transaction.bankName} • $dateText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${if (isIncome) "+" else "-"}${formatCurrency(transaction.amount, currency)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!selectionMode && !isSkippedItem) {
                    IconButton(
                        onClick = onSkipClick,
                        modifier = Modifier.testTag("skip_reason_icon_${transaction.id}")
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Skip reason request",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (topSuggestion != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ElectricBlueBright,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Suggestion: ${topSuggestion!!.categoryName} (${topSuggestion!!.badgeLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlueBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isSkippedItem) {
                        TextButton(
                            onClick = onRestoreClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("restore_reason_btn_${transaction.id}")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore", style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        TextButton(
                            onClick = onSkipClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("skip_reason_btn_${transaction.id}")
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pass / Skip", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = onAnswerClick,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("add_reason_btn_${transaction.id}")
                    ) {
                        Text(
                            text = if (isSkippedItem) "Answer Now" else "Add Reason",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchCategorizeDialog(
    selectedCount: Int,
    transactionType: String,
    expenseCategories: List<ExpenseCategoryEntity>,
    expenseSubcategories: List<ExpenseSubcategoryEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    onDismiss: () -> Unit,
    onConfirm: (categoryId: Long?, subcategoryId: Long?, reasonText: String, notes: String) -> Unit
) {
    val isIncome = transactionType == TransactionType.INCOME
    var selectedCatId by remember { mutableStateOf<Long?>(null) }
    var selectedSubId by remember { mutableStateOf<Long?>(null) }
    var customReason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val availableSubs = remember(selectedCatId, expenseSubcategories) {
        if (!isIncome && selectedCatId != null) {
            expenseSubcategories.filter { it.categoryId == selectedCatId }
        } else emptyList()
    }
    val canSave = selectedCatId != null || customReason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Categorize $selectedCount Transactions", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (isIncome) "Incoming / ገቢ batch update" else "Outgoing / ወጪ batch update",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isIncome) EmeraldIncome else CoralExpense
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isIncome) "Income Category" else "Expense Category",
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
                                onClick = { selectedCatId = if (selectedCatId == cat.id) null else cat.id },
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

                if (availableSubs.isNotEmpty()) {
                    Text("Subcategory (Optional)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableSubs.forEach { sub ->
                            FilterChip(
                                selected = selectedSubId == sub.id,
                                onClick = {
                                    selectedSubId = if (selectedSubId == sub.id) null else sub.id
                                    if (selectedSubId != null && customReason.isBlank()) customReason = sub.name
                                },
                                label = { Text(sub.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customReason,
                    onValueChange = { customReason = it },
                    label = { Text("Custom Reason (optional if category selected)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("batch_reason_input")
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
                onClick = { onConfirm(selectedCatId, selectedSubId, customReason, notes) },
                enabled = canSave,
                modifier = Modifier.testTag("batch_confirm_save_btn")
            ) {
                Text("Apply to All ($selectedCount)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
