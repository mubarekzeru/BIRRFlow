package com.example.domain

import com.example.data.catalog.InstitutionKind
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.BalanceSource
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType

import com.example.data.db.UserPreferenceEntity

data class CurrencyTotal(
    val currency: String,
    val totalBalance: Double,
    val accountCount: Int,
    val bankTotal: Double,
    val walletTotal: Double
)

data class PortfolioSummary(
    val currencyTotals: List<CurrencyTotal> = emptyList(),
    val activeAccounts: List<AccountEntity> = emptyList(),
    val includedAccounts: List<AccountEntity> = emptyList(),
    val bankAccounts: List<AccountEntity> = emptyList(),
    val walletAccounts: List<AccountEntity> = emptyList(),
    val totalIncome: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val netCashFlow: Double = 0.0,
    val excludedInternalTransferCount: Int = 0,
    val latestSyncTimestamp: Long = 0L,
    val hasMixedBalanceSources: Boolean = false,
    val primaryBalanceSourceLabel: String = "No synced accounts"
) {
    val includedAccountCount: Int get() = includedAccounts.size
    val internalTransferCount: Int get() = excludedInternalTransferCount
    val newestSyncTimestamp: Long get() = latestSyncTimestamp

    fun primaryCurrencyTotal(preferredCurrency: String = "ETB"): CurrencyTotal? =
        currencyTotals.firstOrNull { it.currency.equals(preferredCurrency, ignoreCase = true) }
            ?: currencyTotals.firstOrNull()
}

/**
 * Authoritative multi-account & multi-currency portfolio calculator.
 *
 * Rules enforced:
 * 1. Total balance is strictly the sum of the latest valid balances of active, user-included accounts.
 * 2. Historical transaction amounts are NEVER added to a bank-reported current balance.
 * 3. Incompatible currencies (e.g., ETB vs USD) are NEVER summed directly — each currency has its own total.
 * 4. Transfers between the user's own accounts (isInternalTransfer == true) are excluded from consolidated
 *    income and expenses so moving money never double-counts cash flow.
 */
object PortfolioCalculator {

    fun calculate(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        preferences: UserPreferenceEntity
    ): PortfolioSummary = calculate(
        accounts = accounts,
        transactions = transactions,
        defaultCurrency = preferences.currencyCode.ifBlank { "ETB" },
        legacyAuthoritativeCbeBalance = preferences.latestCbeBalance,
        legacyLatestCbeTimestamp = preferences.latestCbeBalanceTimestamp
    )

    fun calculate(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        defaultCurrency: String = "ETB",
        legacyAuthoritativeCbeBalance: Double? = null,
        legacyLatestCbeTimestamp: Long = 0L
    ): PortfolioSummary {
        val visibleAccounts = accounts.filter { it.accountStatus == AccountStatus.ACTIVE }
        val included = visibleAccounts.filter { it.includeInTotal }
        val banks = visibleAccounts.filter { it.institutionKind == InstitutionKind.BANK }
        val wallets = visibleAccounts.filter { it.institutionKind == InstitutionKind.WALLET }

        val currencyTotals: List<CurrencyTotal> = if (included.isNotEmpty()) {
            included
                .filter { it.currentBalance != null }
                .groupBy { it.currency.trim().uppercase().ifEmpty { defaultCurrency } }
                .map { (cur, list) ->
                    val bankSum = list.filter { it.institutionKind == InstitutionKind.BANK }
                        .sumOf { it.currentBalance ?: 0.0 }
                    val walletSum = list.filter { it.institutionKind == InstitutionKind.WALLET }
                        .sumOf { it.currentBalance ?: 0.0 }
                    CurrencyTotal(
                        currency = cur,
                        totalBalance = bankSum + walletSum,
                        accountCount = list.size,
                        bankTotal = bankSum,
                        walletTotal = walletSum
                    )
                }
                .sortedWith(
                    compareByDescending<CurrencyTotal> { it.currency.equals(defaultCurrency, ignoreCase = true) }
                        .thenByDescending { it.totalBalance }
                )
        } else if (accounts.isEmpty() && legacyAuthoritativeCbeBalance != null) {
            // Backward compatibility if a legacy CBE balance exists before an explicit account row is created
            listOf(
                CurrencyTotal(
                    currency = defaultCurrency,
                    totalBalance = legacyAuthoritativeCbeBalance,
                    accountCount = 1,
                    bankTotal = legacyAuthoritativeCbeBalance,
                    walletTotal = 0.0
                )
            )
        } else {
            emptyList()
        }

        val validTx = transactions.filter { it.status != TransactionStatus.FAILED }
        val internalTransferLegs = validTx.filter { it.isInternalTransfer }
        val externalTx = validTx.filter { !it.isInternalTransfer }

        val totalIncome = externalTx.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val totalExpenses = externalTx.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }

        val includedWithBalance = included.filter { it.currentBalance != null }
        val distinctSources = includedWithBalance.map { it.balanceSource }.distinct()
        val latestSync = includedWithBalance.maxOfOrNull { it.lastSyncedAt }
            ?: legacyLatestCbeTimestamp

        val primarySourceLabel = when {
            distinctSources.isEmpty() && legacyAuthoritativeCbeBalance != null -> BalanceSource.displayLabel(BalanceSource.BANK_REPORTED)
            distinctSources.isEmpty() -> "No synced accounts"
            distinctSources.size == 1 -> BalanceSource.displayLabel(distinctSources.first())
            else -> "Mixed (${distinctSources.joinToString(" + ") { BalanceSource.displayLabel(it) }})"
        }

        return PortfolioSummary(
            currencyTotals = currencyTotals,
            activeAccounts = visibleAccounts,
            includedAccounts = included,
            bankAccounts = banks,
            walletAccounts = wallets,
            totalIncome = totalIncome,
            totalExpenses = totalExpenses,
            netCashFlow = totalIncome - totalExpenses,
            excludedInternalTransferCount = internalTransferLegs.size / 2 + internalTransferLegs.size % 2,
            latestSyncTimestamp = latestSync,
            hasMixedBalanceSources = distinctSources.size > 1,
            primaryBalanceSourceLabel = primarySourceLabel
        )
    }
}
