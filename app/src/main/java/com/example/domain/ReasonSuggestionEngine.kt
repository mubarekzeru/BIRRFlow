package com.example.domain

import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.SenderEntity
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.data.repository.SuggestedReason
import java.util.Locale

enum class SuggestionSource {
    LEARNED_MEMORY,
    TENANT_MATCH,
    KEYWORD_MATCH
}

/**
 * Advisory suggestion for categorizing an incoming or outgoing transaction.
 * IMPORTANT: Unconfirmed suggestions are NEVER saved automatically to a transaction record;
 * the user must explicitly tap/confirm a category or custom reason.
 */
data class TransactionReasonSuggestion(
    val categoryId: Long,
    val categoryName: String,
    val subcategoryId: Long? = null,
    val subcategoryName: String = "",
    val suggestedReasonText: String = "",
    val source: SuggestionSource,
    val badgeLabel: String,
    val score: Double
)

object ReasonSuggestionEngine {

    private data class KeywordRule(
        val keywords: List<String>,
        val targetCategoryNames: List<String>,
        val hintLabel: String
    )

    private val expenseKeywordRules = listOf(
        KeywordRule(
            keywords = listOf(
                "bakery", "bread", "cafe", "coffee", "restaurant", "hotel", "food", "lunch",
                "dinner", "breakfast", "supermarket", "shoa", "safeway", "fresh", "grocery",
                "ዳቦ", "ምግብ", "ቁርስ", "ምሳ", "እራት", "ካፌ", "ሆቴል"
            ),
            targetCategoryNames = listOf(DefaultFinanceCatalog.MERGED_FOOD_CATEGORY, "Food", "Groceries"),
            hintLabel = "Food & dining match"
        ),
        KeywordRule(
            keywords = listOf(
                "asbeza", "አስቤዛ", "market", "medina", "medi", "መዲ"
            ),
            targetCategoryNames = listOf("ለመዲ የአስቤዛ", DefaultFinanceCatalog.MERGED_FOOD_CATEGORY),
            hintLabel = "Household grocery match"
        ),
        KeywordRule(
            keywords = listOf(
                "internet", "data", "wifi", "broadband", "ethio telecom", "ethiotelecom",
                "safaricom", "package", "bundle", "ኢንተርኔት"
            ),
            targetCategoryNames = listOf("የኢንተርኔት", "Internet", "Telecom"),
            hintLabel = "Internet & data match"
        ),
        KeywordRule(
            keywords = listOf(
                "airtime", "voice", "topup", "top-up", "recharge", "call", "voucher", "mobile card",
                "ቮይስ", "ካርድ", "አየር ሰዓት"
            ),
            targetCategoryNames = listOf("የ ቮይስ", "Airtime", "Voice"),
            hintLabel = "Voice & airtime match"
        ),
        KeywordRule(
            keywords = listOf(
                "electric", "eeu", "power", "utility", "taxi", "ride", "feres", "zayride",
                "fuel", "transport", "መብራት", "ታክሲ", "ትራንስፖርት"
            ),
            targetCategoryNames = listOf("የመብራት ካርድ ከነታክሲው", "Utilities", "Transport"),
            hintLabel = "Utility / taxi match"
        ),
        KeywordRule(
            keywords = listOf(
                "school", "university", "college", "tuition", "academy", "education", "student",
                "ትምህርት", "ትምህርት ቤት", "ዩኒቨርሲቲ"
            ),
            targetCategoryNames = listOf("የትምህርት ቤት ክፍያ", "Education", "School"),
            hintLabel = "Education match"
        ),
        KeywordRule(
            keywords = listOf(
                "atm", "cash withdrawal", "pocket", "cash out", "ኪስ", "ጥሬ ገንዘብ"
            ),
            targetCategoryNames = listOf("ለኪስ", "Pocket", "Cash"),
            hintLabel = "Cash / pocket match"
        )
    )

    private val incomeKeywordRules = listOf(
        KeywordRule(
            keywords = listOf(
                "salary", "payroll", "wage", "stipend", "allowance", "bonus", "hr ", "employer",
                "ደመወዝ", "ደሞዝ"
            ),
            targetCategoryNames = listOf(DefaultFinanceCatalog.SALARY_INCOME_CATEGORY, "Salary"),
            hintLabel = "Salary / payroll match"
        ),
        KeywordRule(
            keywords = listOf(
                "rent", "tenant", "house", "apartment", "lease", "ኪራይ", "የቤት ኪራይ"
            ),
            targetCategoryNames = listOf(DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY, "Rent"),
            hintLabel = "Rental income match"
        ),
        KeywordRule(
            keywords = listOf(
                "dessie", "desie", "ደሴ"
            ),
            targetCategoryNames = listOf(DefaultFinanceCatalog.DESSIE_HOUSE_INCOME_CATEGORY),
            hintLabel = "Dessie house match"
        )
    )

    fun suggestForTransaction(
        transaction: TransactionEntity,
        learnedExpenseSuggestions: List<SuggestedReason>,
        expenseCategories: List<ExpenseCategoryEntity>,
        incomeCategories: List<IncomeCategoryEntity>,
        senders: List<SenderEntity>,
        tenants: List<TenantEntity>,
        priorConfirmedTransactions: List<TransactionEntity>
    ): List<TransactionReasonSuggestion> {
        val results = mutableListOf<TransactionReasonSuggestion>()
        val seenKeys = mutableSetOf<String>()

        fun addUnique(item: TransactionReasonSuggestion) {
            val key = "${item.categoryId}|${item.subcategoryId ?: -1L}|${item.suggestedReasonText.lowercase(Locale.US)}"
            if (seenKeys.add(key)) {
                results.add(item)
            }
        }

        val searchCorpus = listOf(
            transaction.counterpartyName,
            transaction.displayCounterpartyName,
            transaction.notes,
            transaction.debugSmsRedacted,
            transaction.bankName
        ).joinToString(" ").lowercase(Locale.US)

        if (transaction.type == TransactionType.EXPENSE) {
            // 1. Learned Smart Reason Memory (highest priority)
            learnedExpenseSuggestions.forEach { learned ->
                addUnique(
                    TransactionReasonSuggestion(
                        categoryId = learned.categoryId,
                        categoryName = learned.categoryName,
                        subcategoryId = learned.subcategoryId,
                        subcategoryName = learned.subcategoryName,
                        suggestedReasonText = learned.reasonText,
                        source = SuggestionSource.LEARNED_MEMORY,
                        badgeLabel = "Used ${learned.usageCount}× before",
                        score = 100.0 + learned.score
                    )
                )
            }

            // 2. Keyword & description intelligence mapped strictly to existing expense categories
            expenseKeywordRules.forEach { rule ->
                if (rule.keywords.any { searchCorpus.contains(it) }) {
                    val matchedCat = rule.targetCategoryNames.firstNotNullOfOrNull { target ->
                        expenseCategories.firstOrNull { cat ->
                            cat.name.equals(target, ignoreCase = true) ||
                                cat.name.contains(target, ignoreCase = true)
                        }
                    }
                    if (matchedCat != null) {
                        addUnique(
                            TransactionReasonSuggestion(
                                categoryId = matchedCat.id,
                                categoryName = matchedCat.name,
                                suggestedReasonText = matchedCat.name,
                                source = SuggestionSource.KEYWORD_MATCH,
                                badgeLabel = rule.hintLabel,
                                score = 40.0
                            )
                        )
                    }
                }
            }
        } else {
            // INCOMING transaction intelligence
            val senderKey = transaction.counterpartyKey.trim()

            // 1. Registered tenant match -> Rental income category
            if (senderKey.isNotEmpty()) {
                val tenantMatch = tenants.firstOrNull { tenant ->
                    val tKey = tenant.name.trim().lowercase(Locale.US)
                    tKey.isNotEmpty() && (tKey == senderKey || senderKey.contains(tKey) || tKey.contains(senderKey))
                }
                if (tenantMatch != null) {
                    val rentalCat = incomeCategories.firstOrNull {
                        it.name == DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY
                    } ?: incomeCategories.firstOrNull { it.name.contains("rent", ignoreCase = true) }
                    if (rentalCat != null) {
                        addUnique(
                            TransactionReasonSuggestion(
                                categoryId = rentalCat.id,
                                categoryName = rentalCat.name,
                                suggestedReasonText = "Rent from ${tenantMatch.name}",
                                source = SuggestionSource.TENANT_MATCH,
                                badgeLabel = "Registered tenant",
                                score = 120.0
                            )
                        )
                    }
                }

                // 2. Sender preferred income category or prior confirmed incoming reasons from same sender
                val senderRecord = senders.firstOrNull { it.normalizedName == senderKey }
                if (senderRecord?.preferredIncomeCategoryId != null) {
                    val prefCat = incomeCategories.firstOrNull { it.id == senderRecord.preferredIncomeCategoryId }
                    if (prefCat != null) {
                        addUnique(
                            TransactionReasonSuggestion(
                                categoryId = prefCat.id,
                                categoryName = prefCat.name,
                                suggestedReasonText = prefCat.name,
                                source = SuggestionSource.LEARNED_MEMORY,
                                badgeLabel = "Usual for sender",
                                score = 110.0
                            )
                        )
                    }
                }

                val priorFromSender = priorConfirmedTransactions
                    .filter {
                        it.type == TransactionType.INCOME &&
                            it.id != transaction.id &&
                            it.counterpartyKey == senderKey &&
                            it.categoryId != null
                    }
                    .groupingBy { it.categoryId!! to it.reasonText.trim() }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }

                priorFromSender.take(3).forEach { (pair, count) ->
                    val (catId, prevReason) = pair
                    val cat = incomeCategories.firstOrNull { it.id == catId } ?: return@forEach
                    addUnique(
                        TransactionReasonSuggestion(
                            categoryId = cat.id,
                            categoryName = cat.name,
                            suggestedReasonText = prevReason.ifBlank { cat.name },
                            source = SuggestionSource.LEARNED_MEMORY,
                            badgeLabel = "Used ${count}× before",
                            score = 100.0 + count
                        )
                    )
                }
            }

            // 3. Description/keyword intelligence for incoming transfers
            incomeKeywordRules.forEach { rule ->
                if (rule.keywords.any { searchCorpus.contains(it) }) {
                    val matchedCat = rule.targetCategoryNames.firstNotNullOfOrNull { target ->
                        incomeCategories.firstOrNull { cat ->
                            cat.name.equals(target, ignoreCase = true) ||
                                cat.name.contains(target, ignoreCase = true)
                        }
                    }
                    if (matchedCat != null) {
                        addUnique(
                            TransactionReasonSuggestion(
                                categoryId = matchedCat.id,
                                categoryName = matchedCat.name,
                                suggestedReasonText = matchedCat.name,
                                source = SuggestionSource.KEYWORD_MATCH,
                                badgeLabel = rule.hintLabel,
                                score = 40.0
                            )
                        )
                    }
                }
            }
        }

        return results.sortedByDescending { it.score }.take(4)
    }
}
