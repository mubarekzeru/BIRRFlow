package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.ExpenseSubcategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.ReasonHistoryEntity
import com.example.data.db.RecipientEntity
import com.example.data.db.SenderEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.ui.components.BadgePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionCard
import com.example.ui.components.formatCurrency
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily

/**
 * Section 5: Recipients / Contacts, Senders & Smart Reason Memory Management.
 */
@Composable
fun RecipientsAndMemoryScreen(
    recipients: List<RecipientEntity>,
    senders: List<SenderEntity>,
    reasonHistory: List<ReasonHistoryEntity>,
    preferences: UserPreferenceEntity,
    onUpdateReasonHistory: (ReasonHistoryEntity) -> Unit,
    onDeleteReasonHistory: (Long) -> Unit,
    onUpdateRecipient: (RecipientEntity, String, String) -> Unit,
    onUpdateSender: (SenderEntity, String, String) -> Unit
) {
    var tab by remember { mutableStateOf("RECIPIENTS") }
    var editingReason by remember { mutableStateOf<ReasonHistoryEntity?>(null) }
    var editingRecipient by remember { mutableStateOf<RecipientEntity?>(null) }
    var editingSender by remember { mutableStateOf<SenderEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Recipients & Smart Memory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Review recipients, senders, and edit/delete learned expense reason suggestions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == "RECIPIENTS", onClick = { tab = "RECIPIENTS" }, label = { Text("Recipients (${recipients.size})") })
                FilterChip(selected = tab == "MEMORY", onClick = { tab = "MEMORY" }, label = { Text("Reason Memory (${reasonHistory.size})") })
                FilterChip(selected = tab == "SENDERS", onClick = { tab = "SENDERS" }, label = { Text("Senders (${senders.size})") })
            }
        }

        when (tab) {
            "RECIPIENTS" -> {
                if (recipients.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.People,
                            title = "No Recipients Yet",
                            subtitle = "Outgoing CBE transfers and manual expenses automatically register recipients here."
                        )
                    }
                } else {
                    items(recipients, key = { it.id }) { rec ->
                        val reasonsForRec = reasonHistory.filter { it.recipientKey == rec.normalizedName }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rec.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${rec.transactionCount} transfer(s) • Total ${formatCurrency(rec.totalSent, preferences.currencyCode)}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                            color = CoralExpense
                                        )
                                        if (rec.phoneNumber.isNotBlank() || rec.notes.isNotBlank()) {
                                            Text(
                                                listOf(rec.phoneNumber, rec.notes).filter { it.isNotBlank() }.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(onClick = { editingRecipient = rec }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit recipient")
                                    }
                                }
                                if (reasonsForRec.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Text(
                                        "Remembered reasons:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlueBright
                                    )
                                    reasonsForRec.forEach { rh ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                BadgePill(rh.categoryName, ElectricBlueBright)
                                                Text(
                                                    "${rh.reasonText} (${rh.usageCount}×)",
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Row {
                                                IconButton(onClick = { editingReason = rh }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit reason", modifier = Modifier.size(16.dp))
                                                }
                                                IconButton(onClick = { onDeleteReasonHistory(rh.id) }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete reason", tint = CoralExpense, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "MEMORY" -> {
                if (reasonHistory.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Smart Reason Memory is Empty",
                            subtitle = "Confirm an expense reason for any recipient and CBE Money Tracker will automatically suggest it next time—while always letting you change it."
                        )
                    }
                } else {
                    items(reasonHistory, key = { it.id }) { rh ->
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
                                    Text(rh.recipientDisplayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        BadgePill(rh.categoryName, ElectricBlueBright)
                                        if (rh.subcategoryName.isNotBlank()) BadgePill(rh.subcategoryName, EmeraldIncome)
                                    }
                                    Text(
                                        "Reason: ${rh.reasonText} • Confirmed ${rh.usageCount}×",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    IconButton(onClick = { editingReason = rh }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit memory")
                                    }
                                    IconButton(onClick = { onDeleteReasonHistory(rh.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete memory", tint = CoralExpense)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                if (senders.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.People,
                            title = "No Income Senders Yet",
                            subtitle = "Incoming CBE transfers and logged income records appear here."
                        )
                    }
                } else {
                    items(senders, key = { it.id }) { snd ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(snd.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${snd.transactionCount} incoming • ${formatCurrency(snd.totalReceived, preferences.currencyCode)}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = EmeraldIncome
                                    )
                                    if (snd.phoneNumber.isNotBlank() || snd.notes.isNotBlank()) {
                                        Text(
                                            listOf(snd.phoneNumber, snd.notes).filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { editingSender = snd }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit sender")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }

    editingReason?.let { rh ->
        var txt by remember(rh.id) { mutableStateOf(rh.reasonText) }
        AlertDialog(
            onDismissRequest = { editingReason = null },
            title = { Text("Edit Remembered Reason") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${rh.recipientDisplayName} • ${rh.categoryName}", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = txt,
                        onValueChange = { txt = it },
                        label = { Text("Reason Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (txt.isNotBlank()) onUpdateReasonHistory(rh.copy(reasonText = txt.trim()))
                    editingReason = null
                }) { Text("Save") }
            },
            dismissButton = { OutlinedButton(onClick = { editingReason = null }) { Text("Cancel") } }
        )
    }

    editingRecipient?.let { rec ->
        var phone by remember(rec.id) { mutableStateOf(rec.phoneNumber) }
        var notes by remember(rec.id) { mutableStateOf(rec.notes) }
        AlertDialog(
            onDismissRequest = { editingRecipient = null },
            title = { Text("Edit ${rec.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onUpdateRecipient(rec, phone, notes); editingRecipient = null }) { Text("Save") }
            },
            dismissButton = { OutlinedButton(onClick = { editingRecipient = null }) { Text("Cancel") } }
        )
    }

    editingSender?.let { snd ->
        var phone by remember(snd.id) { mutableStateOf(snd.phoneNumber) }
        var notes by remember(snd.id) { mutableStateOf(snd.notes) }
        AlertDialog(
            onDismissRequest = { editingSender = null },
            title = { Text("Edit ${snd.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onUpdateSender(snd, phone, notes); editingSender = null }) { Text("Save") }
            },
            dismissButton = { OutlinedButton(onClick = { editingSender = null }) { Text("Cancel") } }
        )
    }
}

/**
 * Section 6: Expense Categories & Custom Subcategories (including exact 10 under አንዳንድ ወጪዎች).
 */
@Composable
fun ExpenseCategoriesScreen(
    categories: List<ExpenseCategoryEntity>,
    subcategories: List<ExpenseSubcategoryEntity>,
    transactions: List<TransactionEntity>,
    preferences: UserPreferenceEntity,
    onAddCategory: (String) -> Unit,
    onRenameCategory: (ExpenseCategoryEntity, String) -> Unit,
    onDeleteCategory: (ExpenseCategoryEntity) -> Unit,
    onAddSubcategory: (Long, String) -> Unit,
    onRenameSubcategory: (ExpenseSubcategoryEntity, String) -> Unit,
    onDeleteSubcategory: (ExpenseSubcategoryEntity) -> Unit
) {
    var showAddCategory by remember { mutableStateOf(false) }
    var renamingCategory by remember { mutableStateOf<ExpenseCategoryEntity?>(null) }
    var addingSubForCat by remember { mutableStateOf<ExpenseCategoryEntity?>(null) }
    var renamingSub by remember { mutableStateOf<ExpenseSubcategoryEntity?>(null) }

    val validExpenses = remember(transactions) {
        transactions.filter { it.type == TransactionType.EXPENSE && it.status != TransactionStatus.FAILED }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddCategory = true }, modifier = Modifier.testTag("add_expense_cat_fab")) {
                Icon(Icons.Rounded.Add, contentDescription = "Add expense category")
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
                    Text("Expense Categories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Legacy bread categories are unified into የምግብ. Tap + to add categories or subcategories.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(categories, key = { it.id }) { cat ->
                val catTotal = validExpenses.filter {
                    it.categoryId == cat.id || DefaultFinanceCatalog.normalizeExpenseCategoryName(it.categoryNameSnapshot) == cat.name
                }.sumOf { it.amount }
                val subs = subcategories.filter { it.categoryId == cat.id }

                SectionCard(
                    title = cat.name,
                    subtitle = "Total spent: ${formatCurrency(catTotal, preferences.currencyCode)}",
                    trailing = {
                        Row {
                            IconButton(onClick = { addingSubForCat = cat }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add subcategory", tint = ElectricBlueBright)
                            }
                            IconButton(onClick = { renamingCategory = cat }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Rename category")
                            }
                            if (!cat.isDefault) {
                                IconButton(onClick = { onDeleteCategory(cat) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete category", tint = CoralExpense)
                                }
                            }
                        }
                    }
                ) {
                    if (subs.isEmpty()) {
                        Text(
                            "No subcategories yet. Tap + to add custom subcategories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            subs.forEach { sub ->
                                val subSpent = validExpenses.filter {
                                    it.subcategoryId == sub.id || it.subcategoryNameSnapshot == sub.name
                                }.sumOf { it.amount }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sub.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(
                                            formatCurrency(subSpent, preferences.currencyCode),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { renamingSub = sub }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit subcategory", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onDeleteSubcategory(sub) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete subcategory", tint = CoralExpense, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    if (showAddCategory) {
        SingleTextPromptDialog(
            title = "New Expense Category",
            label = "Category Name",
            initial = "",
            onDismiss = { showAddCategory = false },
            onConfirm = { onAddCategory(it); showAddCategory = false }
        )
    }
    renamingCategory?.let { cat ->
        SingleTextPromptDialog(
            title = "Rename Expense Category",
            label = "Category Name",
            initial = cat.name,
            onDismiss = { renamingCategory = null },
            onConfirm = { onRenameCategory(cat, it); renamingCategory = null }
        )
    }
    addingSubForCat?.let { cat ->
        SingleTextPromptDialog(
            title = "Add Subcategory under ${cat.name}",
            label = "Subcategory Name",
            initial = "",
            onDismiss = { addingSubForCat = null },
            onConfirm = { onAddSubcategory(cat.id, it); addingSubForCat = null }
        )
    }
    renamingSub?.let { sub ->
        SingleTextPromptDialog(
            title = "Rename Subcategory",
            label = "Subcategory Name",
            initial = sub.name,
            onDismiss = { renamingSub = null },
            onConfirm = { onRenameSubcategory(sub, it); renamingSub = null }
        )
    }
}

/**
 * Section 7: Income Categories Management.
 */
@Composable
fun IncomeCategoriesScreen(
    categories: List<IncomeCategoryEntity>,
    transactions: List<TransactionEntity>,
    preferences: UserPreferenceEntity,
    onAddCategory: (String) -> Unit,
    onRenameCategory: (IncomeCategoryEntity, String) -> Unit,
    onDeleteCategory: (IncomeCategoryEntity) -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<IncomeCategoryEntity?>(null) }

    val validIncome = remember(transactions) {
        transactions.filter { it.type == TransactionType.INCOME && it.status != TransactionStatus.FAILED }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, modifier = Modifier.testTag("add_income_cat_fab")) {
                Icon(Icons.Rounded.Add, contentDescription = "Add income category")
            }
        }
    ) { innerPad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPad.calculateBottomPadding()),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column {
                    Text("Income Categories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Default streams: የቤት ኪራይ, ደመወዝ, የደሴው ቤት — add custom income sources anytime",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(categories, key = { it.id }) { cat ->
                val catTotal = validIncome.filter {
                    it.categoryId == cat.id || it.categoryNameSnapshot == cat.name
                }.sumOf { it.amount }
                val count = validIncome.count { it.categoryId == cat.id || it.categoryNameSnapshot == cat.name }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Category, contentDescription = null, tint = EmeraldIncome, modifier = Modifier.size(18.dp))
                                Text(cat.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                "${formatCurrency(catTotal, preferences.currencyCode)} • $count record(s)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                color = EmeraldIncome
                            )
                        }
                        Row {
                            IconButton(onClick = { renaming = cat }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Rename income category")
                            }
                            if (!cat.isDefault) {
                                IconButton(onClick = { onDeleteCategory(cat) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete income category", tint = CoralExpense)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    if (showAdd) {
        SingleTextPromptDialog(
            title = "New Income Category",
            label = "Income Category Name",
            initial = "",
            onDismiss = { showAdd = false },
            onConfirm = { onAddCategory(it); showAdd = false }
        )
    }
    renaming?.let { cat ->
        SingleTextPromptDialog(
            title = "Rename Income Category",
            label = "Income Category Name",
            initial = cat.name,
            onDismiss = { renaming = null },
            onConfirm = { onRenameCategory(cat, it); renaming = null }
        )
    }
}

@Composable
private fun SingleTextPromptDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }, enabled = value.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
