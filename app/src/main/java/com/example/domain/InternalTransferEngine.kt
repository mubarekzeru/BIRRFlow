package com.example.domain

import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.db.AccountEntity
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import java.util.Locale
import kotlin.math.abs

/**
 * Counts displayed on the Pending Reasons management header and dashboard.
 */
data class ReasonQueueStats(
    val totalTransactions: Int = 0,
    val categorizedTransactions: Int = 0,
    val pendingReasons: Int = 0,
    val skippedTransactions: Int = 0,
    val internalTransfers: Int = 0
) {
    val categorizableTotal: Int
        get() = (categorizedTransactions + pendingReasons + skippedTransactions).coerceAtLeast(0)

    val completionFraction: Float
        get() {
            val denom = categorizableTotal
            if (denom <= 0) return 1f
            return (categorizedTransactions.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Verified sending/receiving direction metadata for a financial statement row.
 * Never fabricates institution names or counterparties when absent from the record.
 */
data class StatementDirectionInfo(
    val isInternalTransfer: Boolean,
    val sendingInstitution: String,
    val sendingAccount: String,
    val receivingInstitution: String,
    val receivingAccount: String,
    val transactionTypeLabel: String,
    val description: String,
    val reasonOrCategory: String,
    val reference: String
)

/**
 * Consolidated record representing a confirmed transfer between the user's own banks/wallets
 * (or a single-leg manually marked internal transfer).
 */
data class InternalTransferRecord(
    val primaryId: Long,
    val outgoingTx: TransactionEntity?,
    val incomingTx: TransactionEntity?,
    val fromInstitution: String,
    val fromAccount: String,
    val toInstitution: String,
    val toAccount: String,
    val amount: Double,
    val currency: String,
    val timestampMillis: Long,
    val dateString: String,
    val timeString: String,
    val referenceNumber: String,
    val status: String,
    val associatedSmsRecords: List<String>,
    val matchMethod: String
) {
    val isPaired: Boolean
        get() = outgoingTx != null && incomingTx != null

    val directionLabel: String
        get() = "$fromInstitution → $toInstitution"
}

/**
 * Pure, deterministic multi-bank internal transfer matcher and statement direction resolver.
 */
object InternalTransferEngine {

    const val OTHER_BANK_LABEL = "Other Bank"
    const val UNKNOWN_LABEL = OTHER_BANK_LABEL
    const val NOT_IDENTIFIED_LABEL = "Not identified"

    private val UNIDENTIFIED_INSTITUTION_VALUES = setOf(
        "",
        "unknown",
        "unknown bank",
        "unknown wallet",
        "unknown sender",
        "unknown recipient",
        "not identified",
        "unidentified",
        "other",
        "other bank",
        "other wallet",
        "n/a",
        "-",
        "bank",
        "wallet",
        "account"
    )

    private val INSTITUTION_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("\\btelebirr\\b") to "Telebirr",
        Regex("\\bcbe\\s*birr\\b|\\bcbebirr\\b") to "CBE Birr",
        Regex("commercial\\s+bank(?:\\s+of\\s+ethiopia)?|\\bcbe\\b") to "Commercial Bank of Ethiopia",
        Regex("\\bdashen\\b|\\bamole\\b") to "Dashen Bank",
        Regex("abyssinia|\\bboa\\b") to "Bank of Abyssinia",
        Regex("\\bawash\\b") to "Awash Bank",
        Regex("\\bm-?pesa\\b") to "M-Pesa Ethiopia",
        Regex("\\bhibret\\b") to "Hibret Bank",
        Regex("\\bwegagen\\b") to "Wegagen Bank",
        Regex("\\bzemen\\b") to "Zemen Bank",
        Regex("\\bnib\\b") to "Nib International Bank",
        Regex("\\bcoop(?:erative\\s+bank)?\\b|oromia") to "Cooperative Bank of Oromia",
        Regex("abay\\s+bank") to "Abay Bank",
        Regex("\\bbunna\\b") to "Bunna Bank",
        Regex("\\bberhan\\b") to "Berhan Bank",
        Regex("\\bsiinqee\\b") to "Siinqee Bank",
        Regex("\\benat\\b") to "Enat Bank",
        Regex("amhara\\s+bank") to "Amhara Bank",
        Regex("\\bahadu\\b") to "Ahadu Bank",
        Regex("\\bhijra\\b") to "Hijra Bank",
        Regex("\\bzamzam\\b") to "ZamZam Bank"
    )

    private val SMS_BOILERPLATE_REGEX = Regex(
        "(?i)(thank\\s+you\\s+for\\s+(?:banking|using)\\s+with[^.]*\\.?|thanks\\s+for\\s+(?:banking|using)\\s+with[^.]*\\.?|your\\s+(?:current|available)\\s+balance[^.]*\\.?|for\\s+more\\s+info[^.]*\\.?)"
    )

    fun isUnidentifiedInstitutionName(raw: String?): Boolean {
        val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean in UNIDENTIFIED_INSTITUTION_VALUES) return true
        return clean.startsWith("unknown ") || clean.endsWith(" outgoing transfer") || clean.endsWith(" incoming transfer")
    }

    const val REFERENCE_MATCH_WINDOW_MS = 24 * 60 * 60_000L
    const val AMOUNT_TIME_WINDOW_MS = 15 * 60_000L

    fun computeReasonStats(allTransactions: List<TransactionEntity>): ReasonQueueStats {
        val valid = allTransactions.filter { it.status != TransactionStatus.FAILED }
        val internal = valid.count { it.isInternalTransfer }
        val categorized = valid.count { !it.isInternalTransfer && it.hasSavedReason }
        val pending = valid.count { it.needsReason }
        val skipped = valid.count { it.isSkippedReason }
        return ReasonQueueStats(
            totalTransactions = valid.size,
            categorizedTransactions = categorized,
            pendingReasons = pending,
            skippedTransactions = skipped,
            internalTransfers = internal
        )
    }

    /**
     * Resolves an unambiguous transfer match for [saved] among [candidates], or returns null
     * when no reliable match exists or when multiple ambiguous candidates compete.
     */
    fun findUnambiguousMatch(
        saved: TransactionEntity,
        candidates: List<TransactionEntity>
    ): TransactionEntity? {
        val eligible = candidates.filter { candidate ->
            if (candidate.id == saved.id) return@filter false
            if (candidate.status == TransactionStatus.FAILED) return@filter false
            if (candidate.isInternalTransfer || candidate.linkedTransferId != null) return@filter false
            if (candidate.type == saved.type) return@filter false
            if (!candidate.currency.equals(saved.currency, ignoreCase = true)) return@filter false
            isDifferentOwnAccount(saved, candidate)
        }
        if (eligible.isEmpty()) return null

        // Priority 1: Exact non-empty reference match (with compatible amount, within 24h)
        val cleanRef = saved.referenceNumber.trim()
        if (cleanRef.isNotEmpty()) {
            val refMatches = eligible.filter { c ->
                c.referenceNumber.trim().equals(cleanRef, ignoreCase = true) &&
                    abs(c.timestampEpochMillis - saved.timestampEpochMillis) <= REFERENCE_MATCH_WINDOW_MS &&
                    amountsCompatible(saved, c)
            }
            if (refMatches.size == 1) {
                return refMatches.first()
            }
            if (refMatches.size > 1) {
                // Ambiguous duplicate reference — refuse to auto-link
                return null
            }
        }

        // Priority 2: Amount + Timestamp (<= 15 min) + optional description hint
        val timeAmountMatches = eligible.filter { c ->
            abs(c.timestampEpochMillis - saved.timestampEpochMillis) <= AMOUNT_TIME_WINDOW_MS &&
                amountsCompatible(saved, c)
        }
        if (timeAmountMatches.isEmpty()) return null
        if (timeAmountMatches.size == 1) {
            return timeAmountMatches.first()
        }

        // Multiple candidates share the exact same amount & time window:
        // Only disambiguate if EXACTLY ONE mentions the opposite institution / account suffix.
        val hintMatches = timeAmountMatches.filter { c -> hasCrossInstitutionHint(saved, c) }
        return if (hintMatches.size == 1) hintMatches.first() else null
    }

    fun isDifferentOwnAccount(a: TransactionEntity, b: TransactionEntity): Boolean {
        return when {
            a.accountId != null && b.accountId != null -> a.accountId != b.accountId
            else -> !a.institutionId.equals(b.institutionId, ignoreCase = true)
        }
    }

    fun amountsCompatible(a: TransactionEntity, b: TransactionEntity): Boolean {
        val principalDiff = abs(a.baseAmount - b.baseAmount)
        val totalDiff = abs(a.amount - b.amount)
        return principalDiff <= 0.05 || totalDiff <= 0.05 ||
            abs(a.baseAmount - b.amount) <= 0.05 || abs(a.amount - b.baseAmount) <= 0.05
    }

    private fun hasCrossInstitutionHint(a: TransactionEntity, b: TransactionEntity): Boolean {
        val aNames = institutionSearchTokens(a)
        val bNames = institutionSearchTokens(b)
        val aText = "${a.counterpartyName} ${a.notes} ${a.reasonText} ${a.destinationAccount} ${a.sourceAccount}".lowercase(Locale.US)
        val bText = "${b.counterpartyName} ${b.notes} ${b.reasonText} ${b.destinationAccount} ${b.sourceAccount}".lowercase(Locale.US)
        val aMentionsB = bNames.any { tok -> tok.length >= 3 && aText.contains(tok) }
        val bMentionsA = aNames.any { tok -> tok.length >= 3 && bText.contains(tok) }
        val aOutMask = last4(a.destinationAccount)
        val bInMask = last4(b.destinationAccount)
        val aInMask = last4(a.sourceAccount)
        val bOutMask = last4(b.sourceAccount)
        val maskCrossMatch = (aOutMask != null && (aOutMask == bInMask || aOutMask == bOutMask)) ||
            (bInMask != null && bInMask == aInMask)
        return aMentionsB || bMentionsA || maskCrossMatch
    }

    private fun institutionSearchTokens(tx: TransactionEntity): Set<String> {
        val info = EthiopianInstitutionDirectory.findById(tx.institutionId)
        return buildSet {
            add(tx.institutionId.lowercase(Locale.US))
            if (tx.bankName.isNotBlank()) add(tx.bankName.lowercase(Locale.US))
            if (info != null) {
                add(info.shortName.lowercase(Locale.US))
                add(info.officialName.lowercase(Locale.US))
            }
        }
    }

    private fun last4(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 4) digits.takeLast(4) else null
    }

    fun resolveInstitutionDisplayName(
        institutionId: String?,
        bankName: String?,
        account: AccountEntity? = null
    ): String {
        if (account != null && !isUnidentifiedInstitutionName(account.institutionName)) {
            val cleanId = account.institutionId.trim().lowercase(Locale.US)
            val info = if (cleanId.isNotEmpty()) EthiopianInstitutionDirectory.findById(cleanId) else null
            return info?.officialName ?: account.institutionName.trim()
        }
        val cleanId = institutionId?.trim()?.lowercase(Locale.US).orEmpty()
        val info = if (cleanId.isNotEmpty()) EthiopianInstitutionDirectory.findById(cleanId) else null
        if (info != null) return info.officialName
        val cleanBank = bankName?.trim().orEmpty()
        if (!isUnidentifiedInstitutionName(cleanBank)) {
            val inferred = EthiopianInstitutionDirectory.findById(
                EthiopianInstitutionDirectory.inferInstitutionId(cleanBank)
            )
            return inferred?.officialName ?: cleanBank
        }
        return OTHER_BANK_LABEL
    }

    fun inferInstitutionFromText(
        text: String?,
        excludeInstitutionId: String? = null,
        excludeInstitutionName: String? = null
    ): String? {
        val lower = text?.trim()?.lowercase(Locale.US).orEmpty()
        if (lower.isEmpty()) return null
        val excludedOfficial = buildSet {
            val exId = excludeInstitutionId?.trim()?.lowercase(Locale.US).orEmpty()
            if (exId.isNotEmpty()) {
                EthiopianInstitutionDirectory.findById(exId)?.officialName?.lowercase(Locale.US)?.let(::add)
            }
            val exName = excludeInstitutionName?.trim()?.lowercase(Locale.US).orEmpty()
            if (exName.isNotEmpty()) {
                add(exName)
                EthiopianInstitutionDirectory.findById(
                    EthiopianInstitutionDirectory.inferInstitutionId(exName)
                )?.officialName?.lowercase(Locale.US)?.let(::add)
            }
        }
        for ((regex, officialName) in INSTITUTION_PATTERNS) {
            if (officialName.lowercase(Locale.US) in excludedOfficial) continue
            if (regex.containsMatchIn(lower)) return officialName
        }
        return null
    }

    fun inferCounterpartyFromSms(
        smsBody: String?,
        excludeInstitutionId: String? = null,
        excludeInstitutionName: String? = null
    ): String? {
        val raw = smsBody?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val stripped = SMS_BOILERPLATE_REGEX.replace(raw, " ")
        return inferInstitutionFromText(stripped, excludeInstitutionId, excludeInstitutionName)
    }

    /**
     * Returns the verified counterparty/institution name for any transaction, automatically
     * falling back to "Other Bank" when neither the counterparty nor SMS identifies one.
     */
    fun resolveCounterpartyLabel(tx: TransactionEntity): String {
        val clean = tx.counterpartyName.trim()
        if (!isUnidentifiedInstitutionName(clean)) {
            return clean
        }
        return inferCounterpartyFromSms(tx.debugSmsRedacted, tx.institutionId, tx.bankName)
            ?: OTHER_BANK_LABEL
    }

    fun formatRouteLabel(fromInstitution: String, toInstitution: String): String {
        return "$fromInstitution → $toInstitution"
    }

    /**
     * Groups linked internal transfer legs (and single-leg internal transfers) into clean,
     * deduplicated [InternalTransferRecord] objects for statements and Excel export.
     */
    fun buildInternalTransferRecords(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>
    ): List<InternalTransferRecord> {
        val valid = transactions.filter { it.status != TransactionStatus.FAILED && it.isInternalTransfer }
        if (valid.isEmpty()) return emptyList()

        val accountById = accounts.associateBy { it.id }
        val txById = valid.associateBy { it.id }
        val consumedIds = mutableSetOf<Long>()
        val results = mutableListOf<InternalTransferRecord>()

        valid.sortedByDescending { it.timestampEpochMillis }.forEach { tx ->
            if (tx.id in consumedIds) return@forEach
            val counterpart = tx.linkedTransferId?.let { txById[it] }?.takeIf { it.id !in consumedIds }

            val outTx: TransactionEntity?
            val inTx: TransactionEntity?
            if (counterpart != null) {
                consumedIds += tx.id
                consumedIds += counterpart.id
                if (tx.type == TransactionType.EXPENSE) {
                    outTx = tx
                    inTx = counterpart
                } else {
                    outTx = counterpart
                    inTx = tx
                }
            } else {
                consumedIds += tx.id
                if (tx.type == TransactionType.EXPENSE) {
                    outTx = tx
                    inTx = null
                } else {
                    outTx = null
                    inTx = tx
                }
            }

            val anchor = outTx ?: inTx!!
            val outAcct = outTx?.accountId?.let { accountById[it] }
            val inAcct = inTx?.accountId?.let { accountById[it] }

            val fromInstitution = when {
                outTx != null -> resolveInstitutionDisplayName(outTx.institutionId, outTx.bankName, outAcct)
                inTx != null -> inferInstitutionFromText(inTx.counterpartyName, inTx.institutionId, inTx.bankName)
                    ?: inferCounterpartyFromSms(inTx.debugSmsRedacted, inTx.institutionId, inTx.bankName)
                    ?: OTHER_BANK_LABEL
                else -> OTHER_BANK_LABEL
            }
            val toInstitution = when {
                inTx != null -> resolveInstitutionDisplayName(inTx.institutionId, inTx.bankName, inAcct)
                outTx != null -> inferInstitutionFromText(outTx.counterpartyName, outTx.institutionId, outTx.bankName)
                    ?: inferCounterpartyFromSms(outTx.debugSmsRedacted, outTx.institutionId, outTx.bankName)
                    ?: OTHER_BANK_LABEL
                else -> OTHER_BANK_LABEL
            }

            val fromAccount = when {
                outTx != null && outTx.sourceAccount.isNotBlank() -> outTx.sourceAccount
                outAcct != null && outAcct.maskedAccountNumber.isNotBlank() -> outAcct.maskedAccountNumber
                inTx != null && inTx.sourceAccount.isNotBlank() -> inTx.sourceAccount
                else -> NOT_IDENTIFIED_LABEL
            }
            val toAccount = when {
                inTx != null && inTx.destinationAccount.isNotBlank() -> inTx.destinationAccount
                inAcct != null && inAcct.maskedAccountNumber.isNotBlank() -> inAcct.maskedAccountNumber
                outTx != null && outTx.destinationAccount.isNotBlank() -> outTx.destinationAccount
                else -> NOT_IDENTIFIED_LABEL
            }

            val ref = listOfNotNull(
                outTx?.referenceNumber?.takeIf { it.isNotBlank() },
                inTx?.referenceNumber?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(" / ")

            val smsRecords = listOfNotNull(
                outTx?.debugSmsRedacted?.takeIf { it.isNotBlank() }?.let { "OUT ($fromInstitution): $it" },
                inTx?.debugSmsRedacted?.takeIf { it.isNotBlank() }?.let { "IN ($toInstitution): $it" }
            )

            val matchMethod = when {
                outTx != null && inTx != null &&
                    outTx.referenceNumber.isNotBlank() &&
                    outTx.referenceNumber.equals(inTx.referenceNumber, ignoreCase = true) -> "Reference Match"
                outTx != null && inTx != null -> "Matched Transfer"
                else -> "Internal (Single Leg)"
            }

            results += InternalTransferRecord(
                primaryId = anchor.id,
                outgoingTx = outTx,
                incomingTx = inTx,
                fromInstitution = fromInstitution,
                fromAccount = fromAccount,
                toInstitution = toInstitution,
                toAccount = toAccount,
                amount = outTx?.baseAmount?.takeIf { it > 0.0 } ?: anchor.amount,
                currency = anchor.currency.ifBlank { "ETB" },
                timestampMillis = anchor.timestampEpochMillis,
                dateString = anchor.dateString,
                timeString = anchor.timeString,
                referenceNumber = ref.ifBlank { "-" },
                status = if (outTx != null && inTx != null) "CONFIRMED" else "SINGLE_LEG",
                associatedSmsRecords = smsRecords,
                matchMethod = matchMethod
            )
        }

        return results.sortedByDescending { it.timestampMillis }
    }

    /**
     * Resolves clean statement fields for any single transaction row without inventing
     * counterparties or institutions.
     */
    fun resolveDirection(
        tx: TransactionEntity,
        accounts: List<AccountEntity>,
        txById: Map<Long, TransactionEntity>
    ): StatementDirectionInfo {
        val accountById = accounts.associateBy { it.id }
        val ownAcct = tx.accountId?.let { accountById[it] }
        val ownInstitution = resolveInstitutionDisplayName(tx.institutionId, tx.bankName, ownAcct)
        val ownAccountNum = when {
            tx.type == TransactionType.EXPENSE && tx.sourceAccount.isNotBlank() -> tx.sourceAccount
            tx.type == TransactionType.INCOME && tx.destinationAccount.isNotBlank() -> tx.destinationAccount
            ownAcct != null && ownAcct.maskedAccountNumber.isNotBlank() -> ownAcct.maskedAccountNumber
            else -> NOT_IDENTIFIED_LABEL
        }

        if (tx.isInternalTransfer) {
            val counterpart = tx.linkedTransferId?.let { txById[it] }
            val otherAcct = counterpart?.accountId?.let { accountById[it] }
            val (fromInst, fromAcct, toInst, toAcct) = if (tx.type == TransactionType.EXPENSE) {
                val destInst = if (counterpart != null) {
                    resolveInstitutionDisplayName(counterpart.institutionId, counterpart.bankName, otherAcct)
                } else {
                    inferInstitutionFromText(tx.counterpartyName, tx.institutionId, tx.bankName)
                        ?: inferCounterpartyFromSms(tx.debugSmsRedacted, tx.institutionId, tx.bankName)
                        ?: OTHER_BANK_LABEL
                }
                val destAcct = counterpart?.destinationAccount?.takeIf { it.isNotBlank() }
                    ?: otherAcct?.maskedAccountNumber?.takeIf { it.isNotBlank() }
                    ?: tx.destinationAccount.takeIf { it.isNotBlank() }
                    ?: NOT_IDENTIFIED_LABEL
                Quad(ownInstitution, ownAccountNum, destInst, destAcct)
            } else {
                val srcInst = if (counterpart != null) {
                    resolveInstitutionDisplayName(counterpart.institutionId, counterpart.bankName, otherAcct)
                } else {
                    inferInstitutionFromText(tx.counterpartyName, tx.institutionId, tx.bankName)
                        ?: inferCounterpartyFromSms(tx.debugSmsRedacted, tx.institutionId, tx.bankName)
                        ?: OTHER_BANK_LABEL
                }
                val srcAcct = counterpart?.sourceAccount?.takeIf { it.isNotBlank() }
                    ?: otherAcct?.maskedAccountNumber?.takeIf { it.isNotBlank() }
                    ?: tx.sourceAccount.takeIf { it.isNotBlank() }
                    ?: NOT_IDENTIFIED_LABEL
                Quad(srcInst, srcAcct, ownInstitution, ownAccountNum)
            }

            val ref = listOfNotNull(
                tx.referenceNumber.takeIf { it.isNotBlank() },
                counterpart?.referenceNumber?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(" / ").ifBlank { "-" }

            return StatementDirectionInfo(
                isInternalTransfer = true,
                sendingInstitution = fromInst,
                sendingAccount = fromAcct,
                receivingInstitution = toInst,
                receivingAccount = toAcct,
                transactionTypeLabel = "INTERNAL TRANSFER",
                description = formatRouteLabel(fromInst, toInst),
                reasonOrCategory = tx.reasonText.ifBlank { "Internal Transfer" },
                reference = ref
            )
        }

        val identifiedCounterparty = tx.counterpartyName.trim()
            .takeIf { !isUnidentifiedInstitutionName(it) }
            ?: inferCounterpartyFromSms(tx.debugSmsRedacted, tx.institutionId, tx.bankName)
        val isIncome = tx.type == TransactionType.INCOME
        val categoryPart = if (isIncome) {
            tx.categoryNameSnapshot.ifBlank { "" }
        } else {
            DefaultFinanceCatalog.normalizeExpenseCategoryName(tx.categoryNameSnapshot)
        }
        val reasonOrCat = listOf(categoryPart, tx.reasonText.trim())
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
            .joinToString(" • ")
            .ifBlank {
                if (tx.isSkippedReason) "Skipped"
                else if (tx.needsReason) "Pending Reason"
                else "Uncategorized"
            }

        return if (isIncome) {
            val senderLabel = identifiedCounterparty ?: OTHER_BANK_LABEL
            StatementDirectionInfo(
                isInternalTransfer = false,
                sendingInstitution = senderLabel,
                sendingAccount = tx.sourceAccount.ifBlank { NOT_IDENTIFIED_LABEL },
                receivingInstitution = ownInstitution,
                receivingAccount = ownAccountNum,
                transactionTypeLabel = "INCOME",
                description = if (identifiedCounterparty != null) {
                    "Received from $identifiedCounterparty"
                } else {
                    formatRouteLabel(OTHER_BANK_LABEL, ownInstitution)
                },
                reasonOrCategory = reasonOrCat,
                reference = tx.referenceNumber.ifBlank { "-" }
            )
        } else {
            val receiverLabel = identifiedCounterparty ?: OTHER_BANK_LABEL
            StatementDirectionInfo(
                isInternalTransfer = false,
                sendingInstitution = ownInstitution,
                sendingAccount = ownAccountNum,
                receivingInstitution = receiverLabel,
                receivingAccount = tx.destinationAccount.ifBlank { NOT_IDENTIFIED_LABEL },
                transactionTypeLabel = "EXPENSE",
                description = if (identifiedCounterparty != null) {
                    "Paid to $identifiedCounterparty"
                } else {
                    formatRouteLabel(ownInstitution, OTHER_BANK_LABEL)
                },
                reasonOrCategory = reasonOrCat,
                reference = tx.referenceNumber.ifBlank { "-" }
            )
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
