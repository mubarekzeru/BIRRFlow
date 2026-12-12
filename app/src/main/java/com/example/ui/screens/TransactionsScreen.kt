package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.AccountEntity
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.db.UserPreferenceEntity
import com.example.domain.PortfolioSummary
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionCard
import com.example.ui.components.TransactionRowItem
import com.example.ui.components.formatCurrency
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily

@Composable
fun TransactionsScreen(
    fixedTypeFilter: String? = null,
    title: String = "Transactions Ledger",
    accounts: List<AccountEntity> = emptyList(),
    portfolio: PortfolioSummary = PortfolioSummary(),
    transactions: List<TransactionEntity>,
    incomeCategories: List<IncomeCategoryEntity>,
    expenseCategories: List<ExpenseCategoryEntity>,
    preferences: UserPreferenceEntity,
    onAddClick: (defaultType: String) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onConfirmReason: (TransactionEntity) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember(fixedTypeFilter) { mutableStateOf(fixedTypeFilter) }
    var selectedSource by remember { mutableStateOf<String?>(null) }
    var selectedStatus by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var onlyInternalTransfers by remember { mutableStateOf(false) }

    val filtered = remember(
        transactions, searchQuery, selectedType, selectedSource, selectedStatus,
        selectedCategory, selectedAccountId, onlyInternalTransfers
    ) {
        transactions.filter { tx ->
            if (tx.status == TransactionStatus.FAILED) return@filter false
            if (onlyInternalTransfers && !tx.isInternalTransfer) return@filter false
            if (selectedAccountId != null && tx.accountId != selectedAccountId) return@filter false
            if (selectedType != null && tx.type != selectedType) return@filter false
            if (selectedSource != null) {
                if (selectedSource == "SMS_ALL") {
                    if (!TransactionSource.isSmsSource(tx.source)) return@filter false
                } else if (tx.source != selectedSource) {
                    return@filter false
                }
            }
            if (selectedStatus != null && tx.status != selectedStatus) return@filter false
            if (selectedCategory != null && tx.categoryNameSnapshot != selectedCategory) return@filter false
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim()
                val matches = tx.counterpartyName.contains(q, ignoreCase = true) ||
                    tx.bankName.contains(q, ignoreCase = true) ||
                    tx.categoryNameSnapshot.contains(q, ignoreCase = true) ||
                    tx.subcategoryNameSnapshot.contains(q, ignoreCase = true) ||
                    tx.reasonText.contains(q, ignoreCase = true) ||
                    tx.referenceNumber.contains(q, ignoreCase = true) ||
                    tx.notes.contains(q, ignoreCase = true)
                if (!matches) return@filter false
            }
            true
        }
    }

    val externalFiltered = remember(filtered) { filtered.filter { !it.isInternalTransfer } }
    val totalIn = remember(externalFiltered) { externalFiltered.filter { it.type == TransactionType.INCOME }.sumOf { it.amount } }
    val totalOut = remember(externalFiltered) { externalFiltered.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount } }

    val selectedAccount = remember(accounts, selectedAccountId) {
        accounts.firstOrNull { it.id == selectedAccountId }
    }
    val summaryBalanceText = remember(selectedAccount, portfolio, preferences.currencyCode) {
        when {
            selectedAccount != null ->
                selectedAccount.currentBalance?.let { formatCurrency(it, selectedAccount.currency) } ?: "—"
            else ->
                portfolio.primaryCurrencyTotal(preferences.currencyCode)?.let { formatCurrency(it.totalBalance, it.currency) } ?: "—"
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onAddClick(fixedTypeFilter ?: TransactionType.EXPENSE) },
                modifier = Modifier.testTag("ledger_add_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add transaction")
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
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${filtered.size} matching transaction(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Summary strip
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (fixedTypeFilter != TransactionType.EXPENSE) {
                            Column {
                                Text("Income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    formatCurrency(totalIn, selectedAccount?.currency ?: preferences.currencyCode),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = EmeraldIncome,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (fixedTypeFilter != TransactionType.INCOME) {
                            Column {
                                Text("Expenses", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    formatCurrency(totalOut, selectedAccount?.currency ?: preferences.currencyCode),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = CoralExpense,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (fixedTypeFilter == null) {
                            Column {
                                Text(
                                    selectedAccount?.institutionName?.take(14) ?: "Total Balance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    summaryBalanceText,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("ledger_balance_value")
                                )
                            }
                        }
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search bank, wallet, recipient, category, ref...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_search_input")
                )
            }

            // Bank / Wallet Account Filter Chips
            if (accounts.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedAccountId == null,
                                onClick = { selectedAccountId = null },
                                label = { Text("All Accounts") }
                            )
                        }
                        items(accounts, key = { it.id }) { acct ->
                            FilterChip(
                                selected = selectedAccountId == acct.id,
                                onClick = { selectedAccountId = if (selectedAccountId == acct.id) null else acct.id },
                                label = { Text("${acct.institutionName.take(16)} (${acct.currency})") }
                            )
                        }
                    }
                }
            }

            // Type / Status / Source Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fixedTypeFilter == null) {
                        item {
                            FilterChip(
                                selected = selectedType == null,
                                onClick = { selectedType = null; selectedCategory = null },
                                label = { Text("All") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedType == TransactionType.INCOME,
                                onClick = { selectedType = TransactionType.INCOME; selectedCategory = null },
                                label = { Text("Income / ገቢ") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedType == TransactionType.EXPENSE,
                                onClick = { selectedType = TransactionType.EXPENSE; selectedCategory = null },
                                label = { Text("Expenses / ወጪ") }
                            )
                        }
                    }
                    item {
                        FilterChip(
                            selected = selectedStatus == TransactionStatus.PENDING_REASON,
                            onClick = {
                                selectedStatus = if (selectedStatus == TransactionStatus.PENDING_REASON) null else TransactionStatus.PENDING_REASON
                            },
                            label = { Text("Pending Reason") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlyInternalTransfers,
                            onClick = { onlyInternalTransfers = !onlyInternalTransfers },
                            label = { Text("Internal Transfers") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedSource == "SMS_ALL",
                            onClick = {
                                selectedSource = if (selectedSource == "SMS_ALL") null else "SMS_ALL"
                            },
                            label = { Text("Bank/Wallet SMS") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedSource == TransactionSource.EXCEL_IMPORT,
                            onClick = {
                                selectedSource = if (selectedSource == TransactionSource.EXCEL_IMPORT) null else TransactionSource.EXCEL_IMPORT
                            },
                            label = { Text("Excel Imported") }
                        )
                    }
                }
            }

            // Category quick filters
            val catsToShow = when (selectedType) {
                TransactionType.INCOME -> incomeCategories.map { it.name }
                TransactionType.EXPENSE -> expenseCategories.map { it.name }
                else -> emptyList()
            }
            if (catsToShow.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("All Categories") }
                            )
                        }
                        items(catsToShow) { catName ->
                            FilterChip(
                                selected = selectedCategory == catName,
                                onClick = { selectedCategory = if (selectedCategory == catName) null else catName },
                                label = { Text(catName) }
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.ReceiptLong,
                        title = "No matching transactions",
                        subtitle = "Try clearing filters or tap + to record a transaction manually."
                    )
                }
            } else {
                items(filtered, key = { it.id }) { tx ->
                    TransactionRowItem(
                        transaction = tx,
                        calendarSystem = preferences.calendarSystem,
                        currencyCode = preferences.currencyCode,
                        onClick = { onEditTransaction(tx) },
                        onConfirmReasonClick = if (tx.status == TransactionStatus.PENDING_REASON && tx.type == TransactionType.EXPENSE && !tx.isInternalTransfer) {
                            { onConfirmReason(tx) }
                        } else null
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }
}
