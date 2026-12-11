package com.example.sms

import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToLong

data class ParsedCbeTransaction(
    val type: String, // INCOME or EXPENSE
    val transactionSubtype: String = TransactionSubtype.TRANSFER, // TRANSFER or DEBIT
    val amount: Double, // Base transaction amount (excluding fees if fees are itemized)
    val counterpartyName: String, // Empty when no real sender/recipient is present in the SMS
    val timestampMillis: Long,
    val referenceNumber: String,
    val accountBalanceAfter: Double?,
    val smsSender: String,
    val smsHash: String,
    val rawSummary: String,
    val status: String = "SUCCESS",
    val totalAmount: Double = amount,
    val serviceCharge: Double = 0.0,
    val vat: Double = 0.0,
    val disasterRecoveryCharge: Double = 0.0,
    val sourceAccount: String = "",
    val destinationAccount: String = "",
    val bank: String = "CBE",
    val redactedSmsForDebug: String = "",
    val recipientName: String? = null,
    val senderName: String? = null
) {
    val transactionType: String get() = type
    val currentBalance: Double? get() = accountBalanceAfter
    val displayCounterpartyName: String
        get() = counterpartyName.trim().ifEmpty {
            when {
                type == TransactionType.EXPENSE && transactionSubtype == TransactionSubtype.DEBIT ->
                    "CBE Debit Transaction"
                type == TransactionType.EXPENSE -> "CBE Outgoing Transfer"
                else -> "CBE Incoming Transfer"
            }
        }
}

sealed class ParsedSmsResult {
    data class Success(val transaction: ParsedCbeTransaction) : ParsedSmsResult()
    data class FailedTransaction(val reason: String, val referenceNumber: String = "") : ParsedSmsResult()
    data class Unrecognized(val reason: String) : ParsedSmsResult()
}

data class AnonymizedSmsSample(
    val label: String,
    val sender: String,
    val body: String,
    val expectedOutcome: String
)

/**
 * Dedicated Commercial Bank of Ethiopia (CBE) SMS Transaction Parser.
 *
 * Explicitly classifies and parses all three real-world CBE SMS formats in strict priority order:
 * - FORMAT 1 (Outgoing Transfer): "You have successfully transferred ETB..."
 * - FORMAT 2 (Incoming Transfer): "You have received ETB..."
 * - FORMAT 3 (Outgoing Debit):    "A debit transaction of ETB... has occurred on your account..."
 * Plus legacy CBE Mobile Banking, Account Alerts, CBE Birr, ATM/POS debits, and failed alerts.
 *
 * Privacy guarantee: Purely local parsing; never logs raw SMS bodies or transmits data.
 * Integrity guarantee: Never invents missing recipient/sender names, never double-counts fees,
 * and never registers failed or malformed transactions.
 */
object CbeSmsParser {

    // Matches comma-grouped numbers (e.g. 3,000.00, 1,234,567.89) OR plain numbers (e.g. 50.00, 266.70, 0.00)
    private const val MONEY_NUM = """([0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)(?!\d)"""
    private const val ACCOUNT_TOKEN = """([0-9*xX]{4,24})"""

    private val urlRegex = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")
    private val footerThankYouRegex = Regex("""(?:thanks|thank\s+you)\s+for\s+banking.*$""", RegexOption.IGNORE_CASE)

    private val cbeSenderKeywords = listOf(
        "cbe", "cbebirr", "commercial bank", "cbe-alert", "cbealert", "855", "844", "951"
    )

    private val failedKeywords = listOf(
        "failed", "unsuccessful", "not successful", "not successfully", "declined",
        "insufficient", "rejected", "not completed", "could not be processed",
        "could not complete", "reversed", "cancelled", "canceled", "invalid pin",
        "error occurred", "unable to process", "transaction error",
        "አልተሳካም", "በቂ ሂሳብ የለም"
    )

    private val otpOrPromoKeywords = listOf(
        "otp", "one time password", "verification code", "secret code",
        "do not share", "login alert", "welcome to cbe", "dear customer, your code"
    )

    // Explicit top-priority classification phrases (evaluated BEFORE extracting amounts)
    private const val FORMAT_1_OUTGOING_TRANSFER_PHRASE = "you have successfully transferred"
    private const val FORMAT_2_INCOMING_TRANSFER_PHRASE = "you have received"
    private const val FORMAT_3_OUTGOING_DEBIT_PHRASE = "a debit transaction of"

    private val creditIndicators = listOf(
        FORMAT_2_INCOMING_TRANSFER_PHRASE,
        "credited with", "has been credited", "credited by", "received etb",
        "deposited", "credit alert", "transfer received",
        "inward transfer", "ገቢ ሆኗል", "ገቢ ተደርጓል", "ተቀብለዋል", "ተጨምሯል", "ተላከልዎ"
    )

    private val debitIndicators = listOf(
        FORMAT_1_OUTGOING_TRANSFER_PHRASE,
        FORMAT_3_OUTGOING_DEBIT_PHRASE,
        "debited with", "has been debited", "debited by", "transferred etb",
        "you have transferred", "you have sent", "sent etb", "paid etb",
        "debit alert", "withdrawn", "purchase of", "payment of", "deducted",
        "ወጪ ሆኗል", "ወጪ ተደርጓል", "ልከዋል", "ተላልፏል", "አስተላልፈዋል",
        "ተቀንሷል", "ተከፍሏል", "ከፍለዋል", "ወስደዋል"
    )

    private val balancePatterns = listOf(
        // English CBE balance phrases (current, available, remaining, new, closing, account balance)
        Regex("""(?:your\s+)?(?:current\s+account\s+balance|current\s+balance|avail(?:able)?\.?\s*bal(?:ance)?|remaining\s+balance|new\s+balance|closing\s+balance|ending\s+balance|present\s+balance|account\s+balance|your\s+balance|balance)\s*(?:is|[:=-])?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:bal\.?)\s*(?:is|[:=-])?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""", RegexOption.IGNORE_CASE),
        // Amharic CBE balance phrases (ቀሪ ሂሳብዎ / ቀሪ ሒሳብዎ / ቀሪ ሂሳብ / አሁን ያለዎት ቀሪ ሂሳብ / የሂሳብዎ ቀሪ)
        Regex("""(?:አሁን\s+ያለዎት\s+|ያለዎት\s+|የአሁኑ\s+)?(?:ቀሪ\s+ሂሳብዎ|ቀሪ\s+ሒሳብዎ|ቀሪ\s+ሂሳብ|ቀሪ\s+ሒሳብ|የሂሳብዎ\s+ቀሪ|የሒሳብዎ\s+ቀሪ)\s*(?:[:=-]|ነው)?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""", RegexOption.IGNORE_CASE)
    )

    private val serviceChargePattern = Regex(
        """service\s+charge(?:\s+of)?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""",
        RegexOption.IGNORE_CASE
    )

    private val vatPattern = Regex(
        """\bVAT(?:\s*\([^)]*\))?(?:\s+of)?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""",
        RegexOption.IGNORE_CASE
    )

    private val disasterRecoveryPattern = Regex(
        """disaster\s+recovery(?:\s+(?:charge|fee))?(?:\s*\([^)]*\))?(?:\s+of)?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""",
        RegexOption.IGNORE_CASE
    )

    private val explicitTotalPattern = Regex(
        """(?:with\s+)?total(?:\s+(?:amount|debited|charge))?(?:\s+of)?\s*(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM(?:\s*(?:ETB|Birr|Br\.?|ብር))?""",
        RegexOption.IGNORE_CASE
    )

    private val verbAnchoredAmountPattern = Regex(
        """(?:a\s+debit\s+transaction\s+of|debit\s+transaction\s+of|successfully\s+transferred|transferred|received|credited\s+with|debited\s+with|paid|sent|withdrawn|deposited)\s*(?:of\s*)?(?:ETB|Birr|Br\.?|ብር)?\s*$MONEY_NUM""",
        RegexOption.IGNORE_CASE
    )

    private val amountPatterns = listOf(
        verbAnchoredAmountPattern,
        Regex("""(?:ETB|Birr|Br\.?|ብር)\s*$MONEY_NUM""", RegexOption.IGNORE_CASE),
        Regex("""$MONEY_NUM\s*(?:ETB|Birr|Br\.?|ብር)""", RegexOption.IGNORE_CASE)
    )

    private val referencePatterns = listOf(
        Regex("""\b(FT[0-9A-Z]{8,16})\b"""),
        Regex("""(?:Ref(?:erence)?\.?\s*(?:No\.?|Number|#|:)?|Txn\.?\s*(?:ID|No\.?|:)?|Transaction\s*(?:ID|Ref\.?|:)?)\s*([A-Z0-9\-]{6,24})""", RegexOption.IGNORE_CASE),
        Regex("""[?&]id=(FT[0-9A-Z]{6,20}|[A-Z0-9]{8,24})""", RegexOption.IGNORE_CASE)
    )

    // Account + counterparty extraction patterns for all 3 CBE formats + legacy formats
    private val outgoingFromAccountPattern = Regex(
        """from\s+(?:your\s+)?(?:account|acct\.?)\s+$ACCOUNT_TOKEN""",
        RegexOption.IGNORE_CASE
    )
    private val outgoingToAccountWithNamePattern = Regex(
        """to\s+(?:account|acct\.?)\s+$ACCOUNT_TOKEN(?:\s*\(\s*([^)]+?)\s*\))?""",
        RegexOption.IGNORE_CASE
    )
    private val debitOnAccountPattern = Regex(
        """(?:occurred\s+)?on\s+(?:your\s+)?(?:account|acct\.?)\s+$ACCOUNT_TOKEN""",
        RegexOption.IGNORE_CASE
    )
    private val legacyDebitedAccountPattern = Regex(
        """(?:your\s+)?(?:account|acct\.?)\s+$ACCOUNT_TOKEN\s+(?:has\s+been\s+)?debited""",
        RegexOption.IGNORE_CASE
    )

    private val incomingFromAccountWithNamePattern = Regex(
        """from\s+(?:account|acct\.?)\s+$ACCOUNT_TOKEN(?:\s*\(\s*([^)]+?)\s*\))?""",
        RegexOption.IGNORE_CASE
    )
    private val incomingToAccountPattern = Regex(
        """to\s+(?:your\s+)?(?:account|acct\.?)\s+$ACCOUNT_TOKEN""",
        RegexOption.IGNORE_CASE
    )
    private val legacyCreditedAccountPattern = Regex(
        """(?:your\s+)?(?:account|acct\.?)\s+$ACCOUNT_TOKEN\s+(?:has\s+been\s+)?credited""",
        RegexOption.IGNORE_CASE
    )

    private val explicitLabelledMerchantPattern = Regex(
        """(?:recipient|merchant|receiver|beneficiary)\s*[:=-]\s*([A-Za-z\u1200-\u137F][A-Za-z0-9\u1200-\u137F .'-]{1,48}?)(?=\s*(?:,|\.|\n|ref|etb|$))""",
        RegexOption.IGNORE_CASE
    )

    private val incomingSenderPatterns = listOf(
        Regex("""(?:from|by)\s+([A-Za-z\u1200-\u137F][A-Za-z0-9\u1200-\u137F .'-]{1,48}?)(?=\s+(?:on|at|with|ref|via|account|acct|your|current|balance|etb|birr|to|,|\.|\n)|$)""", RegexOption.IGNORE_CASE),
        Regex("""(?:sender|payer)\s*[:=-]\s*([A-Za-z\u1200-\u137F][A-Za-z0-9\u1200-\u137F .'-]{1,48}?)(?=\s*(?:,|\.|\n|ref|etb|$))""", RegexOption.IGNORE_CASE)
    )

    private val outgoingRecipientPatterns = listOf(
        Regex("""(?:to|paid to|transfer(?:red)? to|sent to|beneficiary\s*[:=-]?)\s+([A-Za-z\u1200-\u137F][A-Za-z0-9\u1200-\u137F .'-]{1,48}?)(?=\s+(?:on|at|with|ref|via|account|acct|your|current|balance|etb|birr|from|,|\.|\n)|$)""", RegexOption.IGNORE_CASE),
        explicitLabelledMerchantPattern
    )

    private val dateTimePatterns = listOf(
        Pair(Regex("""(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2}(?::\d{2})?)"""), listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")),
        Pair(Regex("""(\d{2}/\d{2}/\d{4})\s+(?:at\s+)?(\d{1,2}:\d{2}(?::\d{2})?\s*(?:AM|PM)?)""", RegexOption.IGNORE_CASE), listOf("dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm", "dd/MM/yyyy hh:mm a")),
        Pair(Regex("""(\d{2}-\d{2}-\d{4})\s+(?:at\s+)?(\d{1,2}:\d{2}(?::\d{2})?)"""), listOf("dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm")),
        Pair(Regex("""(\d{2}/\d{2}/\d{2})\s+(\d{1,2}:\d{2})"""), listOf("dd/MM/yy HH:mm"))
    )

    private val dateOnlyPatterns = listOf(
        Pair(Regex("""\b(\d{4}-\d{2}-\d{2})\b"""), "yyyy-MM-dd"),
        Pair(Regex("""\b(\d{2}/\d{2}/\d{4})\b"""), "dd/MM/yyyy"),
        Pair(Regex("""\b(\d{2}-\d{2}-\d{4})\b"""), "dd-MM-yyyy")
    )

    private data class SmsClassification(
        val type: String, // INCOME or EXPENSE
        val subtype: String, // TRANSFER or DEBIT
        val isFormat3ExplicitDebit: Boolean = false
    )

    fun isLikelyCbeSender(sender: String): Boolean {
        val lower = sender.trim().lowercase(Locale.US)
        return cbeSenderKeywords.any { lower.contains(it) }
    }

    fun containsCbeBankIdentifier(body: String): Boolean {
        val lower = body.lowercase(Locale.US)
        return lower.contains("cbe") ||
            lower.contains("commercial bank of ethiopia") ||
            body.contains("ንግድ ባንክ")
    }

    fun isLikelyCbeBody(body: String): Boolean {
        val lower = body.lowercase(Locale.US)
        return containsCbeBankIdentifier(body) ||
            lower.contains("etb") ||
            lower.contains("birr") ||
            lower.contains("acct") ||
            lower.contains("account") ||
            body.contains("ብር") ||
            body.contains("ቀሪ ሂሳብ") ||
            body.contains("ቀሪ ሒሳብ")
    }

    fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long = System.currentTimeMillis(),
        requireCbeSender: Boolean = false
    ): ParsedSmsResult {
        val rawTrimmed = body.trim()
        if (rawTrimmed.isEmpty()) {
            return ParsedSmsResult.Unrecognized("Empty SMS body")
        }

        // Extract reference BEFORE removing receipt/feedback URLs (e.g. ?id=FT...)
        val refNumber = extractReference(rawTrimmed)

        // Strip feedback/receipt URLs and normalize line breaks and repeated whitespace
        val cleanBody = normalizeSmsText(rawTrimmed)
        if (cleanBody.isEmpty()) {
            return ParsedSmsResult.Unrecognized("SMS body contains no parsable text")
        }

        val senderOk = isLikelyCbeSender(sender)
        val bodyOk = isLikelyCbeBody(cleanBody)
        if (requireCbeSender && !senderOk && !containsCbeBankIdentifier(cleanBody)) {
            return ParsedSmsResult.Unrecognized("Not a CBE sender")
        }
        if (!senderOk && !bodyOk) {
            return ParsedSmsResult.Unrecognized("Not recognized as a CBE banking message")
        }

        val lower = cleanBody.lowercase(Locale.US)

        // Reject failed / declined / unsuccessful / insufficient-balance alerts before classification
        if (failedKeywords.any { lower.contains(it) }) {
            return ParsedSmsResult.FailedTransaction(
                reason = "Failed or unsuccessful CBE transaction ignored",
                referenceNumber = refNumber
            )
        }

        // Never treat OTPs, security codes, or promos as transactions
        if (otpOrPromoKeywords.any { lower.contains(it) } &&
            !lower.contains("credited") &&
            !lower.contains("debited") &&
            !lower.contains("transferred") &&
            !lower.contains("received") &&
            !lower.contains(FORMAT_3_OUTGOING_DEBIT_PHRASE)
        ) {
            return ParsedSmsResult.Unrecognized("Security/OTP or promotional message ignored")
        }

        // Step 0: Explicit transaction classification BEFORE extracting amounts
        val classification = classifyTransaction(lower)
            ?: return ParsedSmsResult.Unrecognized("Could not classify CBE transaction format")
        val type = classification.type
        val subtype = classification.subtype

        // Step 1: Extract current balance first and mask its range so it is never confused with transaction amount
        val balanceMatch = extractBalanceWithRange(cleanBody)
        val rangesToMask = mutableListOf<IntRange>()
        if (balanceMatch != null) {
            rangesToMask += balanceMatch.second
        }

        // Step 2: Extract itemized fees and explicit total for outgoing transactions and mask their ranges
        var serviceCharge = 0.0
        var vat = 0.0
        var disasterRecoveryCharge = 0.0
        var explicitTotal: Double? = null

        if (type == TransactionType.EXPENSE) {
            extractMoneyWithRange(serviceChargePattern, cleanBody)?.let { (v, r) ->
                serviceCharge = v
                rangesToMask += r
            }
            extractMoneyWithRange(vatPattern, cleanBody)?.let { (v, r) ->
                vat = v
                rangesToMask += r
            }
            extractMoneyWithRange(disasterRecoveryPattern, cleanBody)?.let { (v, r) ->
                disasterRecoveryCharge = v
                rangesToMask += r
            }
            extractMoneyWithRange(explicitTotalPattern, cleanBody)?.let { (v, r) ->
                explicitTotal = v
                rangesToMask += r
            }
        }

        // Step 3: Build core body with balance, fees, and explicit total masked out
        val coreBody = maskRanges(cleanBody, rangesToMask)

        // Step 4: Extract base transaction amount dynamically from the core transaction clause
        val baseAmount = extractAmount(coreBody)
            ?: return ParsedSmsResult.Unrecognized("No valid transaction amount found")

        if (baseAmount <= 0.0) {
            return ParsedSmsResult.Unrecognized("Non-positive transaction amount")
        }

        // Step 5: Compute totalAmount without ever double-adding fees
        val totalAmount = if (type == TransactionType.EXPENSE) {
            val itemizedFeeSum = roundMoney(serviceCharge + vat + disasterRecoveryCharge)
            val explicit = explicitTotal
            when {
                explicit != null && explicit > 0.0 -> roundMoney(explicit)
                itemizedFeeSum > 0.0 -> roundMoney(baseAmount + itemizedFeeSum)
                else -> roundMoney(baseAmount)
            }
        } else {
            roundMoney(baseAmount)
        }

        // Step 6: Extract masked/verbatim accounts and real sender/recipient names dynamically (never fabricate names)
        val accountAndParty = extractAccountsAndCounterparty(coreBody, classification)
        val parsedTimestamp = extractTimestamp(cleanBody, receivedTimestampMillis)
        val effectiveSender = sender.trim().ifEmpty { "CBE" }
        val hash = computeSmsHash(effectiveSender, rawTrimmed)
        val redactedDebug = redactSmsForDebug(rawTrimmed)
        val bankName = detectBankName(effectiveSender, cleanBody)

        val actualRecipientName = if (type == TransactionType.EXPENSE) accountAndParty.extractedName else null
        val actualSenderName = if (type == TransactionType.INCOME) accountAndParty.extractedName else null
        val storedCounterparty = accountAndParty.extractedName.orEmpty()

        val displayParty = storedCounterparty.ifBlank {
            when {
                type == TransactionType.EXPENSE && subtype == TransactionSubtype.DEBIT -> "CBE Debit Transaction"
                type == TransactionType.EXPENSE -> "CBE Outgoing Transfer"
                else -> "CBE Incoming Transfer"
            }
        }
        val summaryText = when {
            type == TransactionType.INCOME && actualSenderName != null -> "Incoming $totalAmount ETB from $actualSenderName"
            type == TransactionType.INCOME -> "Incoming $totalAmount ETB"
            subtype == TransactionSubtype.DEBIT && actualRecipientName == null -> "CBE Debit Transaction: $totalAmount ETB"
            actualRecipientName != null -> "Outgoing $totalAmount ETB to $actualRecipientName"
            else -> "Outgoing $totalAmount ETB ($displayParty)"
        }

        return ParsedSmsResult.Success(
            ParsedCbeTransaction(
                type = type,
                transactionSubtype = subtype,
                amount = roundMoney(baseAmount),
                counterpartyName = storedCounterparty,
                timestampMillis = parsedTimestamp,
                referenceNumber = refNumber,
                accountBalanceAfter = balanceMatch?.first?.let { roundMoney(it) },
                smsSender = effectiveSender,
                smsHash = hash,
                rawSummary = summaryText,
                status = "SUCCESS",
                totalAmount = totalAmount,
                serviceCharge = roundMoney(serviceCharge),
                vat = roundMoney(vat),
                disasterRecoveryCharge = roundMoney(disasterRecoveryCharge),
                sourceAccount = accountAndParty.sourceAccount,
                destinationAccount = accountAndParty.destinationAccount,
                bank = bankName,
                redactedSmsForDebug = redactedDebug,
                recipientName = actualRecipientName,
                senderName = actualSenderName
            )
        )
    }

    /**
     * Explicit transaction classification with strict priority across the 3 CBE formats:
     * 1. "You have successfully transferred" -> EXPENSE / TRANSFER
     * 2. "You have received"                 -> INCOME  / TRANSFER
     * 3. "A debit transaction of"            -> EXPENSE / DEBIT
     * 4. Legacy CBE credit/debit fallback indicators
     */
    private fun classifyTransaction(lower: String): SmsClassification? {
        if (lower.contains(FORMAT_1_OUTGOING_TRANSFER_PHRASE)) {
            return SmsClassification(
                type = TransactionType.EXPENSE,
                subtype = TransactionSubtype.TRANSFER
            )
        }
        if (lower.contains(FORMAT_2_INCOMING_TRANSFER_PHRASE)) {
            return SmsClassification(
                type = TransactionType.INCOME,
                subtype = TransactionSubtype.TRANSFER
            )
        }
        if (lower.contains(FORMAT_3_OUTGOING_DEBIT_PHRASE)) {
            return SmsClassification(
                type = TransactionType.EXPENSE,
                subtype = TransactionSubtype.DEBIT,
                isFormat3ExplicitDebit = true
            )
        }

        val hasCredit = creditIndicators.any { lower.contains(it) }
        val hasDebit = debitIndicators.any { lower.contains(it) }
        val resolvedType = when {
            hasCredit && !hasDebit -> TransactionType.INCOME
            hasDebit && !hasCredit -> TransactionType.EXPENSE
            hasCredit && hasDebit -> {
                val firstCredit = creditIndicators.mapNotNull { lower.indexOf(it).takeIf { idx -> idx >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                val firstDebit = debitIndicators.mapNotNull { lower.indexOf(it).takeIf { idx -> idx >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                if (firstCredit < firstDebit) TransactionType.INCOME else TransactionType.EXPENSE
            }
            else -> return null
        }

        val resolvedSubtype = if (resolvedType == TransactionType.EXPENSE &&
            (lower.contains("debit alert") || lower.contains("deducted") || lower.contains("withdrawn")) &&
            !lower.contains("transferred") &&
            !lower.contains("sent")
        ) {
            TransactionSubtype.DEBIT
        } else {
            TransactionSubtype.TRANSFER
        }

        return SmsClassification(type = resolvedType, subtype = resolvedSubtype)
    }

    private fun normalizeSmsText(raw: String): String {
        val withoutUrls = urlRegex.replace(raw, " ")
        return multiSpaceRegex.replace(withoutUrls, " ").trim()
    }

    private fun maskRanges(text: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return text
        val chars = text.toCharArray()
        for (range in ranges) {
            val start = range.first.coerceAtLeast(0)
            val end = range.last.coerceAtMost(chars.lastIndex)
            for (i in start..end) {
                chars[i] = ' '
            }
        }
        return String(chars).replace(Regex("""\s{2,}"""), " ").trim()
    }

    private fun extractMoneyWithRange(pattern: Regex, text: String): Pair<Double, IntRange>? {
        val match = pattern.find(text) ?: return null
        val rawNum = match.groupValues.getOrNull(1)?.replace(",", "") ?: return null
        val value = rawNum.toDoubleOrNull() ?: return null
        if (value < 0.0) return null
        return value to match.range
    }

    private fun extractAmount(text: String): Double? {
        for (pattern in amountPatterns) {
            val match = pattern.find(text) ?: continue
            val rawNum = match.groupValues.getOrNull(1)?.replace(",", "") ?: continue
            val value = rawNum.toDoubleOrNull()
            if (value != null && value > 0.0) return value
        }
        return null
    }

    private fun extractBalanceWithRange(text: String): Pair<Double, IntRange>? {
        for (pattern in balancePatterns) {
            val match = pattern.find(text) ?: continue
            val rawNum = match.groupValues.getOrNull(1)?.replace(",", "") ?: continue
            val value = rawNum.toDoubleOrNull()
            if (value != null && value >= 0.0) {
                return value to match.range
            }
        }
        return null
    }

    private fun extractReference(text: String): String {
        for (pattern in referencePatterns) {
            val match = pattern.find(text) ?: continue
            val candidate = match.groupValues.getOrNull(1)?.trim()?.trimEnd('.', ',', ';') ?: continue
            if (candidate.length >= 6 && candidate.any { it.isDigit() }) {
                return candidate
            }
        }
        return ""
    }

    private data class AccountAndParty(
        val sourceAccount: String,
        val destinationAccount: String,
        val extractedName: String? // Strictly null when no real sender/recipient name exists in the SMS
    )

    private fun extractAccountsAndCounterparty(
        text: String,
        classification: SmsClassification
    ): AccountAndParty {
        val cleanForParty = footerThankYouRegex.replace(text, "").trim()
        var sourceAccount = ""
        var destinationAccount = ""
        var extractedName: String? = null

        if (classification.type == TransactionType.EXPENSE) {
            if (classification.isFormat3ExplicitDebit) {
                // Format 3: "A debit transaction of ETB ... has occurred on your account 1********6587."
                debitOnAccountPattern.find(cleanForParty)?.let { match ->
                    sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                }
                if (sourceAccount.isEmpty()) {
                    outgoingFromAccountPattern.find(cleanForParty)?.let { match ->
                        sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                    }
                }
                // Only extract recipient if explicitly labelled (never invent a name for debit alerts)
                explicitLabelledMerchantPattern.find(cleanForParty)?.let { match ->
                    val candidate = cleanCounterpartyName(match.groupValues.getOrNull(1).orEmpty())
                    if (candidate.isNotEmpty() && !isNoiseCounterparty(candidate)) {
                        extractedName = candidate
                    }
                }
                return AccountAndParty(
                    sourceAccount = sourceAccount,
                    destinationAccount = "",
                    extractedName = extractedName
                )
            }

            // Format 1 & legacy outgoing debits/transfers
            outgoingFromAccountPattern.find(cleanForParty)?.let { match ->
                sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
            }
            if (sourceAccount.isEmpty()) {
                legacyDebitedAccountPattern.find(cleanForParty)?.let { match ->
                    sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                }
            }
            if (sourceAccount.isEmpty()) {
                debitOnAccountPattern.find(cleanForParty)?.let { match ->
                    sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                }
            }
            outgoingToAccountWithNamePattern.find(cleanForParty)?.let { match ->
                destinationAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                val parenName = cleanCounterpartyName(match.groupValues.getOrNull(2).orEmpty())
                if (parenName.isNotEmpty() && !isNoiseCounterparty(parenName)) {
                    extractedName = parenName
                }
            }
        } else {
            // Format 2 & legacy incoming credits/transfers
            incomingFromAccountWithNamePattern.find(cleanForParty)?.let { match ->
                sourceAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                val parenName = cleanCounterpartyName(match.groupValues.getOrNull(2).orEmpty())
                if (parenName.isNotEmpty() && !isNoiseCounterparty(parenName)) {
                    extractedName = parenName
                }
            }
            incomingToAccountPattern.find(cleanForParty)?.let { match ->
                destinationAccount = match.groupValues.getOrNull(1).orEmpty().trim()
            }
            if (destinationAccount.isEmpty()) {
                legacyCreditedAccountPattern.find(cleanForParty)?.let { match ->
                    destinationAccount = match.groupValues.getOrNull(1).orEmpty().trim()
                }
            }
        }

        if (extractedName == null) {
            val patterns = if (classification.type == TransactionType.INCOME) {
                incomingSenderPatterns
            } else {
                outgoingRecipientPatterns
            }
            for (pattern in patterns) {
                for (match in pattern.findAll(cleanForParty)) {
                    val candidate = cleanCounterpartyName(match.groupValues.getOrNull(1).orEmpty())
                    if (candidate.isNotEmpty() && !isNoiseCounterparty(candidate)) {
                        extractedName = candidate
                        break
                    }
                }
                if (extractedName != null) break
            }
        }

        return AccountAndParty(
            sourceAccount = sourceAccount,
            destinationAccount = destinationAccount,
            extractedName = extractedName
        )
    }

    private fun cleanCounterpartyName(raw: String): String {
        return raw.trim()
            .replace(Regex("""^(?:Mr\.?|Mrs\.?|Ms\.?|Dr\.?|Ato|W/ro|Account|Acct\.?)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trimEnd('.', ',', '-', ':', ';')
            .trim()
    }

    private fun isNoiseCounterparty(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower in setOf(
            "your", "your account", "account", "acct", "cbe", "etb", "birr", "the", "a", "an",
            "branch", "mobile banking", "cbe mobile", "thanks", "banking", "banking with cbe"
        ) || lower.all { it.isDigit() || it == '*' || it == 'x' }
    }

    private fun detectBankName(sender: String, body: String): String {
        val combined = "$sender $body".lowercase(Locale.US)
        return when {
            combined.contains("cbebirr") || combined.contains("cbe birr") -> "CBE"
            combined.contains("cbe") || combined.contains("commercial bank of ethiopia") -> "CBE"
            else -> "CBE"
        }
    }

    /**
     * Produces a privacy-conscious redacted debug representation of the SMS:
     * - Replaces feedback/receipt URLs with [URL]
     * - Redacts the account holder's name after "Dear ..."
     * - Masks any unmasked numeric account tokens (>= 5 digits) keeping only the last 4 digits
     */
    fun redactSmsForDebug(rawBody: String): String {
        val urlsRedacted = urlRegex.replace(rawBody, "[URL]")
        val normalized = multiSpaceRegex.replace(urlsRedacted, " ").trim()
        val greetingRedacted = normalized.replace(
            Regex("""(?i)\bDear\s+[A-Za-z\u1200-\u137F .'-]{2,48}?(?=\s+(?:You\s+have|your\s+account|your\s+transfer|A\s+debit\s+transaction)|,|\n)"""),
            "Dear [CUSTOMER]"
        )
        val accountsRedacted = greetingRedacted.replace(
            Regex("""(?i)(\b(?:account|acct\.?)\s+)([0-9]{5,20})\b""")
        ) { m ->
            val digits = m.groupValues[2]
            "${m.groupValues[1]}****${digits.takeLast(4)}"
        }
        return accountsRedacted.take(420)
    }

    private fun extractTimestamp(text: String, fallbackMillis: Long): Long {
        for ((regex, formats) in dateTimePatterns) {
            val match = regex.find(text) ?: continue
            val combined = "${match.groupValues[1]} ${match.groupValues[2].trim()}"
            for (fmt in formats) {
                try {
                    val sdf = SimpleDateFormat(fmt, Locale.US).apply { isLenient = false }
                    val parsed = sdf.parse(combined)
                    if (parsed != null) return parsed.time
                } catch (_: Exception) {
                }
            }
        }
        for ((regex, fmt) in dateOnlyPatterns) {
            val match = regex.find(text) ?: continue
            try {
                val sdf = SimpleDateFormat(fmt, Locale.US).apply { isLenient = false }
                val parsed = sdf.parse(match.groupValues[1])
                if (parsed != null) {
                    // Preserve exact SMS receive time when the inline date-only string is the same calendar day
                    val diffMs = kotlin.math.abs(fallbackMillis - parsed.time)
                    return if (diffMs < 86_400_000L) fallbackMillis else parsed.time
                }
            } catch (_: Exception) {
            }
        }
        return fallbackMillis
    }

    private fun roundMoney(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun computeSmsHash(sender: String, body: String): String {
        val cleanSender = sender.trim().ifEmpty { "CBE" }.lowercase(Locale.US)
        val cleanBody = normalizeSmsText(body)
        val normalized = "$cleanSender|$cleanBody"
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    val ANONYMIZED_TEST_SAMPLES: List<AnonymizedSmsSample> = listOf(
        AnonymizedSmsSample(
            label = "Format 1: Outgoing Transfer (Abebe - 3,000 ETB)",
            sender = "CBE",
            body = "Dear Customer You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Abebe Kebede). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE.",
            expectedOutcome = "Expense/Transfer (3,000 ETB -> Abebe Kebede, bal 266.70) + Smart Reason Notification"
        ),
        AnonymizedSmsSample(
            label = "Format 2: Incoming Transfer (Dawit - 2,200 ETB)",
            sender = "CBE",
            body = "Dear Customer You have received ETB 2,200.00 from account 1********1937 (Dawit Tesfaye) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE.",
            expectedOutcome = "Income/Transfer (2,200 ETB from Dawit Tesfaye, bal 3,795.70) — no expense prompt"
        ),
        AnonymizedSmsSample(
            label = "Format 3: Debit Transaction (50 ETB, No Recipient)",
            sender = "CBE",
            body = "Dear Customer A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 56.70. Thanks for Banking with CBE.",
            expectedOutcome = "Expense/Debit (50.00 ETB, CBE Debit Transaction, bal 56.70) + Expense Reason Notification"
        ),
        AnonymizedSmsSample(
            label = "Outgoing Repeat Transfer with Fees (Abebe - 506 ETB)",
            sender = "CBE",
            body = "Dear Customer You have successfully transferred ETB 500.00 from account 1********6587 to account 1********1668 (Abebe Kebede). Service charge of ETB 5.00 and VAT(15%) of ETB 0.75 and Disaster Recovery(5%) of ETB 0.25 with total of ETB 506.00. Your current balance is ETB 18,150.75. Thanks for Banking with CBE.",
            expectedOutcome = "Expense (Total 506.00 ETB -> Abebe Kebede) + suggests previously confirmed reason"
        ),
        AnonymizedSmsSample(
            label = "Failed / Declined Transfer (Must Ignore)",
            sender = "CBE",
            body = "Dear Customer, your transfer of ETB 2,500.00 to Hanna Girma failed due to insufficient balance on 2026-12-08 16:00. Ref FT26342FAIL9.",
            expectedOutcome = "Rejected safely — never saved as a completed transaction"
        ),
        AnonymizedSmsSample(
            label = "CBE Birr Merchant Payment (420 ETB)",
            sender = "CBEBirr",
            body = "You have paid ETB 420.00 to Ethio Telecom on 2026-12-07 18:10. Txn ID: FT26341ETH77. New balance is ETB 17,730.75.",
            expectedOutcome = "Expense (420 ETB -> Ethio Telecom)"
        )
    )
}
