package com.example.sms

import com.example.data.catalog.InstitutionKind
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToLong

data class MultiBankParsedTransaction(
    val institutionId: String,
    val institutionKind: String,
    val currency: String = "ETB",
    val parsed: ParsedCbeTransaction
)

sealed class MultiBankParseResult {
    data class Success(val result: MultiBankParsedTransaction) : MultiBankParseResult()
    data class FailedTransaction(
        val institutionId: String,
        val reason: String,
        val referenceNumber: String = ""
    ) : MultiBankParseResult()
    data class Unrecognized(val reason: String) : MultiBankParseResult()
}

interface InstitutionSmsParser {
    val institutionId: String
    val institutionName: String
    val institutionKind: String
    val priority: Int

    fun matchesSenderOrBody(sender: String, body: String): Boolean

    fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long = System.currentTimeMillis(),
        requireKnownSender: Boolean = false
    ): MultiBankParseResult
}

internal object SmsParsingUtils {
    const val MONEY_NUM = """([0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)(?!\d)"""
    const val ACCOUNT_TOKEN = """([0-9*xX]{4,24})"""

    private val urlRegex = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")

    private val failedKeywords = listOf(
        "failed", "unsuccessful", "not successful", "declined", "insufficient",
        "rejected", "not completed", "could not be processed", "reversed",
        "cancelled", "canceled", "invalid pin", "unable to process",
        "አልተሳካም", "በቂ ሂሳብ የለም"
    )

    private val otpOrPromoKeywords = listOf(
        "otp", "one time password", "verification code", "secret code",
        "do not share", "login alert", "security code", "activation code"
    )

    private val balancePatterns = listOf(
        Regex("""(?:your\s+)?(?:new\s+|current\s+|available\s+|remaining\s+)?(?:e-?money\s+account\s+|m-?pesa\s+|cbe\s*birr\s+|wallet\s+|account\s+)?bal(?:ance)?\s*(?:is|:|=|now)?\s*(?:etb|birr|br\.?|usd)?\s*$MONEY_NUM""", RegexOption.IGNORE_CASE),
        Regex("""(?:your\s+)?(?:new\s+|current\s+|available\s+|remaining\s+)?(?:e-?money\s+account\s+|m-?pesa\s+|wallet\s+|account\s+)?bal(?:ance)?\s*(?:is|:|=)?\s*$MONEY_NUM\s*(?:etb|birr|br\.?|usd)""", RegexOption.IGNORE_CASE),
        Regex("""(?:ቀሪ\s*ሂሳብዎ?|የሂሳብዎ?\s*ቀሪ|ያለዎት\s*ቀሪ\s*ሂሳብ)\s*(?:ብር|ETB)?\s*:?\s*$MONEY_NUM""", RegexOption.IGNORE_CASE),
        Regex("""$MONEY_NUM\s*(?:ብር|ETB)\s*(?:ቀሪ\s*ሂሳብ|ነው)""", RegexOption.IGNORE_CASE)
    )

    private val feePatterns = listOf(
        Regex("""(?:service\s*(?:charge|fee)|transaction\s*(?:cost|fee)|commission|fee)\s*(?:of|:|,|is)?\s*(?:etb|birr|br\.?)?\s*$MONEY_NUM""", RegexOption.IGNORE_CASE),
        Regex("""(?:የአገልግሎት\s*ክፍያ|ክፍያ)\s*(?:ብር|ETB)?\s*$MONEY_NUM""", RegexOption.IGNORE_CASE)
    )

    private val vatPatterns = listOf(
        Regex("""vat\s*(?:\(\s*15%?\s*\))?\s*(?:of|:|is)?\s*(?:etb|birr|br\.?)?\s*$MONEY_NUM""", RegexOption.IGNORE_CASE)
    )

    private val referencePatterns = listOf(
        Regex("""(?:transaction\s*(?:number|id|no\.?)|txn\.?\s*(?:id|no\.?)|ref(?:erence)?\s*(?:no\.?|number|id)?)\s*(?:is|:|#)?\s*([A-Z0-9]{6,24})""", RegexOption.IGNORE_CASE),
        Regex("""^([A-Z0-9]{8,14})\s+Confirmed\b""")
    )

    fun normalizeWhitespace(raw: String): String =
        raw.replace('\u00A0', ' ').replace(multiSpaceRegex, " ").trim()

    fun stripUrls(raw: String): String =
        urlRegex.replace(raw, " ").replace(multiSpaceRegex, " ").trim()

    fun isFailedMessage(body: String): Boolean {
        val lower = body.lowercase(Locale.US)
        return failedKeywords.any { lower.contains(it) }
    }

    fun isOtpOrPromo(body: String): Boolean {
        val lower = body.lowercase(Locale.US)
        return otpOrPromoKeywords.any { lower.contains(it) }
    }

    fun parseMoney(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(",", "").trim()
        val parsed = cleaned.toDoubleOrNull() ?: return null
        if (parsed.isNaN() || parsed.isInfinite() || parsed < 0.0) return null
        return (parsed * 100.0).roundToLong() / 100.0
    }

    fun extractExplicitBalance(text: String): Double? {
        for (regex in balancePatterns) {
            val m = regex.find(text)
            if (m != null) {
                val parsed = parseMoney(m.groupValues[1])
                if (parsed != null) return parsed
            }
        }
        return null
    }

    fun extractFee(text: String): Double {
        for (regex in feePatterns) {
            val m = regex.find(text)
            if (m != null) {
                return parseMoney(m.groupValues[1]) ?: 0.0
            }
        }
        return 0.0
    }

    fun extractVat(text: String): Double {
        for (regex in vatPatterns) {
            val m = regex.find(text)
            if (m != null) {
                return parseMoney(m.groupValues[1]) ?: 0.0
            }
        }
        return 0.0
    }

    fun extractReference(text: String): String {
        for (regex in referencePatterns) {
            val m = regex.find(text)
            if (m != null) {
                val candidate = m.groupValues[1].trim()
                if (candidate.length >= 6 && candidate.any { it.isDigit() }) {
                    return candidate.uppercase(Locale.US)
                }
            }
        }
        return ""
    }

    fun extractCurrency(text: String): String {
        val upper = text.uppercase(Locale.US)
        return when {
            upper.contains("USD ") || upper.contains(" USD") -> "USD"
            upper.contains("EUR ") || upper.contains(" EUR") -> "EUR"
            upper.contains("GBP ") || upper.contains(" GBP") -> "GBP"
            else -> "ETB"
        }
    }

    fun redactForDebug(rawBody: String): String {
        var redacted = stripUrls(normalizeWhitespace(rawBody))
        redacted = Regex("""\b\d{9,16}\b""").replace(redacted) { m ->
            val v = m.value
            "${v.take(2)}****${v.takeLast(4)}"
        }
        return redacted.take(240)
    }

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun cleanCounterparty(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(Regex("""\s*\(\+?251\d{8,10}\)\s*"""), "")
            .replace(Regex("""\s*\+?251\d{8,10}\s*"""), "")
            .replace(Regex("""\s*0[79]\d{8}\s*"""), "")
            .replace(Regex("""[\s.,;:-]+$"""), "")
            .trim()
            .take(64)
    }
}

/**
 * Verified parser for CBE Birr mobile wallet SMS alerts.
 * Runs BEFORE CBE Bank parser so CBE Birr wallet alerts never mix with CBE Bank accounts.
 */
object CbeBirrSmsParser : InstitutionSmsParser {
    override val institutionId: String = "cbe_birr"
    override val institutionName: String = "CBE Birr"
    override val institutionKind: String = InstitutionKind.WALLET
    override val priority: Int = 10

    private val amountRegex = Regex(
        """(?:(?:etb|birr|br\.?|ብር)\s*${SmsParsingUtils.MONEY_NUM}|${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr|br\.?|ብር))""",
        RegexOption.IGNORE_CASE
    )
    private val receivedFromRegex = Regex(
        """(?:received|credited|deposited)\s+(?:etb|birr|br\.?)?\s*${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr|br\.?)?\s+from\s+([A-Za-z0-9\s.'-]{2,60}?)(?:\s+via\b|\s+on\b|\s*\(|\.|,|;|\s+your\b|\s+ref\b|\s+txn\b|$)""",
        RegexOption.IGNORE_CASE
    )
    private val sentToRegex = Regex(
        """(?:transferred|sent|paid|withdrawn)\s+(?:etb|birr|br\.?)?\s*${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr|br\.?)?\s+(?:to|for)\s+([A-Za-z0-9\s.'-]{2,60}?)(?:\s+via\b|\s+on\b|\s*\(|\.|,|;|\s+your\b|\s+service\b|\s+fee\b|\s+ref\b|\s+txn\b|$)""",
        RegexOption.IGNORE_CASE
    )

    override fun matchesSenderOrBody(sender: String, body: String): Boolean {
        val s = sender.lowercase(Locale.US).replace(" ", "")
        val b = body.lowercase(Locale.US)
        return s.contains("cbebirr") || s == "844" ||
            b.contains("cbe birr") || b.contains("cbebirr") || b.contains("cbe-birr")
    }

    override fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long,
        requireKnownSender: Boolean
    ): MultiBankParseResult {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (normalized.isBlank()) return MultiBankParseResult.Unrecognized("Empty SMS body")
        if (!matchesSenderOrBody(sender, normalized)) {
            return MultiBankParseResult.Unrecognized("Not a CBE Birr SMS")
        }
        if (SmsParsingUtils.isOtpOrPromo(normalized)) {
            return MultiBankParseResult.Unrecognized("OTP or promotional alert ignored")
        }
        val clean = SmsParsingUtils.stripUrls(normalized)
        val ref = SmsParsingUtils.extractReference(clean)
        if (SmsParsingUtils.isFailedMessage(clean)) {
            return MultiBankParseResult.FailedTransaction(institutionId, "Failed CBE Birr transaction ignored", ref)
        }

        val lower = clean.lowercase(Locale.US)
        val isIncome = listOf("received", "credited", "cash in", "deposited", "ተቀብለዋል", "ገቢ").any { lower.contains(it) }
        val isExpense = listOf("sent", "transferred", "paid", "bought", "withdrawn", "cash out", "debited", "ከፍለዋል", "ልከዋል", "ወጪ").any { lower.contains(it) }
        if (!isIncome && !isExpense) {
            return MultiBankParseResult.Unrecognized("Could not classify CBE Birr transaction direction")
        }
        val type = if (isIncome && !isExpense) TransactionType.INCOME else TransactionType.EXPENSE

        val counterMatch = if (type == TransactionType.INCOME) receivedFromRegex.find(clean) else sentToRegex.find(clean)
        val amount = counterMatch?.let { SmsParsingUtils.parseMoney(it.groupValues[1]) }
            ?: amountRegex.find(clean)?.let {
                SmsParsingUtils.parseMoney(it.groupValues[1].ifBlank { it.groupValues[2] })
            }
            ?: return MultiBankParseResult.Unrecognized("No CBE Birr transaction amount found")

        val counterparty = SmsParsingUtils.cleanCounterparty(counterMatch?.groupValues?.getOrNull(2))
        val fee = SmsParsingUtils.extractFee(clean)
        val vat = SmsParsingUtils.extractVat(clean)
        val total = if (type == TransactionType.EXPENSE) SmsParsingUtils.round2(amount + fee + vat) else amount
        val balance = SmsParsingUtils.extractExplicitBalance(clean)
        val currency = SmsParsingUtils.extractCurrency(clean)

        val parsed = ParsedCbeTransaction(
            type = type,
            transactionSubtype = if (counterparty.isBlank() && type == TransactionType.EXPENSE) TransactionSubtype.DEBIT else TransactionSubtype.TRANSFER,
            amount = amount,
            counterpartyName = counterparty,
            timestampMillis = receivedTimestampMillis,
            referenceNumber = ref,
            accountBalanceAfter = balance,
            smsSender = sender.ifBlank { "CBEBirr" },
            smsHash = SmsParsingUtils.sha256("${sender.trim().lowercase(Locale.US)}|$normalized"),
            rawSummary = "CBE Birr ${if (type == TransactionType.INCOME) "Incoming" else "Outgoing"} $currency $total",
            totalAmount = total,
            serviceCharge = fee,
            vat = vat,
            bank = "CBE Birr",
            redactedSmsForDebug = SmsParsingUtils.redactForDebug(normalized),
            recipientName = if (type == TransactionType.EXPENSE) counterparty.ifBlank { null } else null,
            senderName = if (type == TransactionType.INCOME) counterparty.ifBlank { null } else null
        )
        return MultiBankParseResult.Success(
            MultiBankParsedTransaction(
                institutionId = institutionId,
                institutionKind = institutionKind,
                currency = currency,
                parsed = parsed
            )
        )
    }
}

/**
 * Verified parser for Ethio Telecom Telebirr SMS alerts (English and Amharic).
 */
object TelebirrSmsParser : InstitutionSmsParser {
    override val institutionId: String = "telebirr"
    override val institutionName: String = "Telebirr"
    override val institutionKind: String = InstitutionKind.WALLET
    override val priority: Int = 15

    private val enTransferOut = Regex(
        """you\s+have\s+(?:transferred|sent|paid)\s+(?:etb|birr)?\s*${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr)?\s+(?:to|for)\s+([A-Za-z0-9\s.'-]{2,64}?)(?:\s*\(|\s+on\b|\.|,|;|\s+your\b|\s+the\b|\s+service\b|$)""",
        RegexOption.IGNORE_CASE
    )
    private val enTransferIn = Regex(
        """you\s+have\s+received\s+(?:etb|birr)?\s*${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr)?\s+from\s+([A-Za-z0-9\s.'-]{2,64}?)(?:\s*\(|\s+on\b|\.|,|;|\s+your\b|\s+the\b|$)""",
        RegexOption.IGNORE_CASE
    )
    private val genericAmount = Regex(
        """(?:(?:etb|birr|ብር)\s*${SmsParsingUtils.MONEY_NUM}|${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr|ብር))""",
        RegexOption.IGNORE_CASE
    )

    override fun matchesSenderOrBody(sender: String, body: String): Boolean {
        val s = sender.trim().lowercase(Locale.US)
        val b = body.lowercase(Locale.US)
        return s == "127" || s.contains("telebirr") ||
            b.contains("telebirr") || b.contains("e-money account") || b.contains("ቴሌብር")
    }

    override fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long,
        requireKnownSender: Boolean
    ): MultiBankParseResult {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (normalized.isBlank()) return MultiBankParseResult.Unrecognized("Empty SMS body")
        if (!matchesSenderOrBody(sender, normalized)) {
            return MultiBankParseResult.Unrecognized("Not a Telebirr SMS")
        }
        if (SmsParsingUtils.isOtpOrPromo(normalized)) {
            return MultiBankParseResult.Unrecognized("Telebirr OTP or promo ignored")
        }
        val clean = SmsParsingUtils.stripUrls(normalized)
        val ref = SmsParsingUtils.extractReference(clean)
        if (SmsParsingUtils.isFailedMessage(clean)) {
            return MultiBankParseResult.FailedTransaction(institutionId, "Failed Telebirr transaction ignored", ref)
        }

        val lower = clean.lowercase(Locale.US)
        val inMatch = enTransferIn.find(clean)
        val outMatch = enTransferOut.find(clean)

        val type = when {
            inMatch != null || lower.contains("you have received") || lower.contains("deposited") || lower.contains("ተቀብለዋል") || lower.contains("ገቢ ሆኗል") ->
                TransactionType.INCOME
            outMatch != null || lower.contains("you have transferred") || lower.contains("you have paid") || lower.contains("you have sent") ||
                lower.contains("withdrawn") || lower.contains("bought") || lower.contains("አስተላልፈዋል") || lower.contains("ከፍለዋል") || lower.contains("ወጪ") ->
                TransactionType.EXPENSE
            else -> return MultiBankParseResult.Unrecognized("Could not determine Telebirr transaction direction")
        }

        val baseAmount = when {
            type == TransactionType.INCOME && inMatch != null -> SmsParsingUtils.parseMoney(inMatch.groupValues[1])
            type == TransactionType.EXPENSE && outMatch != null -> SmsParsingUtils.parseMoney(outMatch.groupValues[1])
            else -> genericAmount.find(clean)?.let {
                SmsParsingUtils.parseMoney(it.groupValues[1].ifBlank { it.groupValues[2] })
            }
        } ?: return MultiBankParseResult.Unrecognized("No Telebirr amount found")

        val counterparty = SmsParsingUtils.cleanCounterparty(
            if (type == TransactionType.INCOME) inMatch?.groupValues?.getOrNull(2) else outMatch?.groupValues?.getOrNull(2)
        )
        val fee = SmsParsingUtils.extractFee(clean)
        val vat = SmsParsingUtils.extractVat(clean)
        val total = if (type == TransactionType.EXPENSE) SmsParsingUtils.round2(baseAmount + fee + vat) else baseAmount
        val balance = SmsParsingUtils.extractExplicitBalance(clean)

        val parsed = ParsedCbeTransaction(
            type = type,
            transactionSubtype = if (counterparty.isBlank() && type == TransactionType.EXPENSE) TransactionSubtype.DEBIT else TransactionSubtype.TRANSFER,
            amount = baseAmount,
            counterpartyName = counterparty,
            timestampMillis = receivedTimestampMillis,
            referenceNumber = ref,
            accountBalanceAfter = balance,
            smsSender = sender.ifBlank { "127" },
            smsHash = SmsParsingUtils.sha256("${sender.trim().lowercase(Locale.US)}|$normalized"),
            rawSummary = "Telebirr ${if (type == TransactionType.INCOME) "Incoming" else "Outgoing"} ETB $total",
            totalAmount = total,
            serviceCharge = fee,
            vat = vat,
            bank = "Telebirr",
            redactedSmsForDebug = SmsParsingUtils.redactForDebug(normalized),
            recipientName = if (type == TransactionType.EXPENSE) counterparty.ifBlank { null } else null,
            senderName = if (type == TransactionType.INCOME) counterparty.ifBlank { null } else null
        )
        return MultiBankParseResult.Success(
            MultiBankParsedTransaction(
                institutionId = institutionId,
                institutionKind = institutionKind,
                currency = "ETB",
                parsed = parsed
            )
        )
    }
}

/**
 * Verified parser for Safaricom M-PESA Ethiopia SMS alerts.
 */
object MpesaEthiopiaSmsParser : InstitutionSmsParser {
    override val institutionId: String = "mpesa"
    override val institutionName: String = "M-PESA Ethiopia"
    override val institutionKind: String = InstitutionKind.WALLET
    override val priority: Int = 18

    private val receivedRegex = Regex(
        """received\s+(?:etb|birr)\s*${SmsParsingUtils.MONEY_NUM}\s+from\s+([A-Za-z0-9\s.'-]{2,60}?)(?:\s+251|\s+07|\s+09|\s+on\b|\.|,|;|$)""",
        RegexOption.IGNORE_CASE
    )
    private val sentRegex = Regex(
        """(?:etb|birr)\s*${SmsParsingUtils.MONEY_NUM}\s+(?:sent|paid)\s+to\s+([A-Za-z0-9\s.'-]{2,60}?)(?:\s+251|\s+07|\s+09|\s+on\b|\.|,|;|$)""",
        RegexOption.IGNORE_CASE
    )
    private val genericAmount = Regex("""(?:etb|birr)\s*${SmsParsingUtils.MONEY_NUM}""", RegexOption.IGNORE_CASE)

    override fun matchesSenderOrBody(sender: String, body: String): Boolean {
        val s = sender.lowercase(Locale.US)
        val b = body.lowercase(Locale.US)
        return s.contains("mpesa") || s.contains("m-pesa") ||
            b.contains("m-pesa") || b.contains("mpesa")
    }

    override fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long,
        requireKnownSender: Boolean
    ): MultiBankParseResult {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (normalized.isBlank() || !matchesSenderOrBody(sender, normalized)) {
            return MultiBankParseResult.Unrecognized("Not an M-PESA SMS")
        }
        if (SmsParsingUtils.isOtpOrPromo(normalized)) {
            return MultiBankParseResult.Unrecognized("M-PESA OTP/promo ignored")
        }
        val clean = SmsParsingUtils.stripUrls(normalized)
        val ref = SmsParsingUtils.extractReference(clean)
        if (SmsParsingUtils.isFailedMessage(clean)) {
            return MultiBankParseResult.FailedTransaction(institutionId, "Failed M-PESA transaction ignored", ref)
        }

        val lower = clean.lowercase(Locale.US)
        val recMatch = receivedRegex.find(clean)
        val sentMatch = sentRegex.find(clean)
        val type = when {
            recMatch != null || lower.contains("have received") || lower.contains("deposited") -> TransactionType.INCOME
            sentMatch != null || lower.contains("sent to") || lower.contains("paid to") || lower.contains("withdrawn") || lower.contains("bought") -> TransactionType.EXPENSE
            else -> return MultiBankParseResult.Unrecognized("Could not classify M-PESA direction")
        }

        val baseAmount = when {
            type == TransactionType.INCOME && recMatch != null -> SmsParsingUtils.parseMoney(recMatch.groupValues[1])
            type == TransactionType.EXPENSE && sentMatch != null -> SmsParsingUtils.parseMoney(sentMatch.groupValues[1])
            else -> genericAmount.find(clean)?.let { SmsParsingUtils.parseMoney(it.groupValues[1]) }
        } ?: return MultiBankParseResult.Unrecognized("No M-PESA amount found")

        val counterparty = SmsParsingUtils.cleanCounterparty(
            if (type == TransactionType.INCOME) recMatch?.groupValues?.getOrNull(2) else sentMatch?.groupValues?.getOrNull(2)
        )
        val fee = SmsParsingUtils.extractFee(clean)
        val total = if (type == TransactionType.EXPENSE) SmsParsingUtils.round2(baseAmount + fee) else baseAmount
        val balance = SmsParsingUtils.extractExplicitBalance(clean)

        val parsed = ParsedCbeTransaction(
            type = type,
            transactionSubtype = if (counterparty.isBlank() && type == TransactionType.EXPENSE) TransactionSubtype.DEBIT else TransactionSubtype.TRANSFER,
            amount = baseAmount,
            counterpartyName = counterparty,
            timestampMillis = receivedTimestampMillis,
            referenceNumber = ref,
            accountBalanceAfter = balance,
            smsSender = sender.ifBlank { "M-PESA" },
            smsHash = SmsParsingUtils.sha256("${sender.trim().lowercase(Locale.US)}|$normalized"),
            rawSummary = "M-PESA ${if (type == TransactionType.INCOME) "Incoming" else "Outgoing"} ETB $total",
            totalAmount = total,
            serviceCharge = fee,
            bank = "M-PESA",
            redactedSmsForDebug = SmsParsingUtils.redactForDebug(normalized),
            recipientName = if (type == TransactionType.EXPENSE) counterparty.ifBlank { null } else null,
            senderName = if (type == TransactionType.INCOME) counterparty.ifBlank { null } else null
        )
        return MultiBankParseResult.Success(
            MultiBankParsedTransaction(
                institutionId = institutionId,
                institutionKind = institutionKind,
                currency = "ETB",
                parsed = parsed
            )
        )
    }
}

/**
 * Shared verified SMS parser base for Ethiopian commercial bank credit/debit alert formats
 * (Awash Bank, Dashen Bank, Bank of Abyssinia) that explicitly include account and balance fields.
 */
abstract class StandardEthiopianBankSmsParser(
    override val institutionId: String,
    override val institutionName: String,
    private val shortLabel: String,
    override val priority: Int,
    private val senderTokens: List<String>,
    private val bodyTokens: List<String>,
    private val excludedBodyTokens: List<String> = emptyList()
) : InstitutionSmsParser {

    override val institutionKind: String = InstitutionKind.BANK

    private val accountRegex = Regex(
        """account\s*(?:no\.?|number|#)?\s*${SmsParsingUtils.ACCOUNT_TOKEN}""",
        RegexOption.IGNORE_CASE
    )
    private val amountRegex = Regex(
        """(?:credited|debited|transferred|received|paid|withdrawn|deposited|of|with)\s+(?:with\s+)?(?:etb|birr|usd|eur)?\s*${SmsParsingUtils.MONEY_NUM}""",
        RegexOption.IGNORE_CASE
    )
    private val fallbackAmountRegex = Regex(
        """(?:etb|birr|usd|eur)\s*${SmsParsingUtils.MONEY_NUM}""",
        RegexOption.IGNORE_CASE
    )
    private val counterpartyToRegex = Regex(
        """\bto\s+([A-Za-z][A-Za-z\s.'-]{2,55}?)(?:\s*\(|\s+on\b|\.|,|;|\s+ref|\s+avail|\s+bal|$)""",
        RegexOption.IGNORE_CASE
    )
    private val counterpartyFromRegex = Regex(
        """\bfrom\s+([A-Za-z][A-Za-z\s.'-]{2,55}?)(?:\s*\(|\s+on\b|\.|,|;|\s+ref|\s+avail|\s+bal|$)""",
        RegexOption.IGNORE_CASE
    )

    override fun matchesSenderOrBody(sender: String, body: String): Boolean {
        val s = sender.lowercase(Locale.US)
        val b = body.lowercase(Locale.US)
        if (excludedBodyTokens.any { b.contains(it) || s.contains(it) }) return false
        return senderTokens.any { s.contains(it) } || bodyTokens.any { b.contains(it) }
    }

    override fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long,
        requireKnownSender: Boolean
    ): MultiBankParseResult {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (normalized.isBlank() || !matchesSenderOrBody(sender, normalized)) {
            return MultiBankParseResult.Unrecognized("Not a $institutionName SMS")
        }
        if (SmsParsingUtils.isOtpOrPromo(normalized)) {
            return MultiBankParseResult.Unrecognized("$institutionName OTP/promo ignored")
        }
        val clean = SmsParsingUtils.stripUrls(normalized)
        val ref = SmsParsingUtils.extractReference(clean)
        if (SmsParsingUtils.isFailedMessage(clean)) {
            return MultiBankParseResult.FailedTransaction(institutionId, "Failed $institutionName transaction ignored", ref)
        }

        val lower = clean.lowercase(Locale.US)
        val isCredit = listOf("credited", "received", "deposited", "inward transfer", "ገቢ").any { lower.contains(it) }
        val isDebit = listOf("debited", "debit transaction", "transferred", "withdrawn", "paid", "deducted", "ወጪ").any { lower.contains(it) }
        if (!isCredit && !isDebit) {
            return MultiBankParseResult.Unrecognized("Could not classify $institutionName transaction direction")
        }
        val type = if (isCredit && !isDebit) TransactionType.INCOME else TransactionType.EXPENSE

        val amount = amountRegex.find(clean)?.let { SmsParsingUtils.parseMoney(it.groupValues[1]) }
            ?: fallbackAmountRegex.find(clean)?.let { SmsParsingUtils.parseMoney(it.groupValues[1]) }
            ?: return MultiBankParseResult.Unrecognized("No $institutionName amount found")

        val accountMask = accountRegex.find(clean)?.groupValues?.getOrNull(1).orEmpty()
        val rawParty = if (type == TransactionType.INCOME) {
            counterpartyFromRegex.find(clean)?.groupValues?.getOrNull(1)
        } else {
            counterpartyToRegex.find(clean)?.groupValues?.getOrNull(1)
        }
        val counterparty = SmsParsingUtils.cleanCounterparty(rawParty).let { name ->
            if (name.lowercase(Locale.US).startsWith("account")) "" else name
        }
        val fee = SmsParsingUtils.extractFee(clean)
        val vat = SmsParsingUtils.extractVat(clean)
        val total = if (type == TransactionType.EXPENSE) SmsParsingUtils.round2(amount + fee + vat) else amount
        val balance = SmsParsingUtils.extractExplicitBalance(clean)
        val currency = SmsParsingUtils.extractCurrency(clean)

        val parsed = ParsedCbeTransaction(
            type = type,
            transactionSubtype = if (counterparty.isBlank() && type == TransactionType.EXPENSE) TransactionSubtype.DEBIT else TransactionSubtype.TRANSFER,
            amount = amount,
            counterpartyName = counterparty,
            timestampMillis = receivedTimestampMillis,
            referenceNumber = ref,
            accountBalanceAfter = balance,
            smsSender = sender.ifBlank { shortLabel },
            smsHash = SmsParsingUtils.sha256("${sender.trim().lowercase(Locale.US)}|$normalized"),
            rawSummary = "$shortLabel ${if (type == TransactionType.INCOME) "Credit" else "Debit"} $currency $total",
            totalAmount = total,
            serviceCharge = fee,
            vat = vat,
            sourceAccount = if (type == TransactionType.EXPENSE) accountMask else "",
            destinationAccount = if (type == TransactionType.INCOME) accountMask else "",
            bank = shortLabel,
            redactedSmsForDebug = SmsParsingUtils.redactForDebug(normalized),
            recipientName = if (type == TransactionType.EXPENSE) counterparty.ifBlank { null } else null,
            senderName = if (type == TransactionType.INCOME) counterparty.ifBlank { null } else null
        )
        return MultiBankParseResult.Success(
            MultiBankParsedTransaction(
                institutionId = institutionId,
                institutionKind = institutionKind,
                currency = currency,
                parsed = parsed
            )
        )
    }
}

object AwashBankSmsParser : StandardEthiopianBankSmsParser(
    institutionId = "awash",
    institutionName = "Awash Bank",
    shortLabel = "Awash Bank",
    priority = 25,
    senderTokens = listOf("awashbank", "awash"),
    bodyTokens = listOf("awash bank", "awash international bank"),
    excludedBodyTokens = listOf("awashbirr", "awash birr")
)

object DashenBankSmsParser : StandardEthiopianBankSmsParser(
    institutionId = "dashen",
    institutionName = "Dashen Bank",
    shortLabel = "Dashen Bank",
    priority = 26,
    senderTokens = listOf("dashenbank", "dashen"),
    bodyTokens = listOf("dashen bank"),
    excludedBodyTokens = listOf("amole")
)

object BankOfAbyssiniaSmsParser : StandardEthiopianBankSmsParser(
    institutionId = "boa",
    institutionName = "Bank of Abyssinia",
    shortLabel = "BoA",
    priority = 27,
    senderTokens = listOf("abyssinia", "boabank", "boa"),
    bodyTokens = listOf("bank of abyssinia", "abyssinia bank"),
    excludedBodyTokens = listOf("apollo")
)

/**
 * Wraps the existing dedicated CBE Bank SMS parser without altering any of its battle-tested
 * Format 1, Format 2, Format 3, or Amharic parsing behavior.
 */
object CbeInstitutionSmsParser : InstitutionSmsParser {
    override val institutionId: String = "cbe"
    override val institutionName: String = "Commercial Bank of Ethiopia"
    override val institutionKind: String = InstitutionKind.BANK
    override val priority: Int = 30

    override fun matchesSenderOrBody(sender: String, body: String): Boolean {
        if (CbeBirrSmsParser.matchesSenderOrBody(sender, body)) return false
        return CbeSmsParser.isLikelyCbeSender(sender) || CbeSmsParser.containsCbeBankIdentifier(body)
    }

    override fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long,
        requireKnownSender: Boolean
    ): MultiBankParseResult {
        return when (
            val result = CbeSmsParser.parse(
                sender = sender,
                body = body,
                receivedTimestampMillis = receivedTimestampMillis,
                requireCbeSender = requireKnownSender
            )
        ) {
            is ParsedSmsResult.Success -> MultiBankParseResult.Success(
                MultiBankParsedTransaction(
                    institutionId = institutionId,
                    institutionKind = institutionKind,
                    currency = "ETB",
                    parsed = result.transaction
                )
            )
            is ParsedSmsResult.FailedTransaction -> MultiBankParseResult.FailedTransaction(
                institutionId = institutionId,
                reason = result.reason,
                referenceNumber = result.referenceNumber
            )
            is ParsedSmsResult.Unrecognized -> MultiBankParseResult.Unrecognized(result.reason)
        }
    }
}

/**
 * Central modular registry for Ethiopian Bank & Digital Wallet SMS parsing.
 * Evaluates verified institution parsers in strict priority order so wallets (e.g., CBE Birr,
 * Telebirr, M-PESA) never collide with commercial banks (e.g., CBE, Awash, Dashen, BoA).
 */
object MultiBankSmsRegistry {
    val parsers: List<InstitutionSmsParser> = listOf(
        CbeBirrSmsParser,
        TelebirrSmsParser,
        MpesaEthiopiaSmsParser,
        AwashBankSmsParser,
        DashenBankSmsParser,
        BankOfAbyssiniaSmsParser,
        CbeInstitutionSmsParser
    ).sortedBy { it.priority }

    fun isSupportedSms(sender: String, body: String): Boolean =
        parsers.any { it.matchesSenderOrBody(sender, body) }

    fun parse(
        sender: String,
        body: String,
        receivedTimestampMillis: Long = System.currentTimeMillis(),
        requireKnownSender: Boolean = false
    ): MultiBankParseResult {
        // First try parsers whose sender/body explicitly matches
        for (parser in parsers) {
            if (parser.matchesSenderOrBody(sender, body)) {
                val res = parser.parse(
                    sender = sender,
                    body = body,
                    receivedTimestampMillis = receivedTimestampMillis,
                    requireKnownSender = requireKnownSender
                )
                if (res !is MultiBankParseResult.Unrecognized) {
                    return res
                }
            }
        }
        // Fallback for pasted SMS without sender header (when requireKnownSender == false)
        if (!requireKnownSender) {
            val cbeFallback = CbeInstitutionSmsParser.parse(
                sender = sender,
                body = body,
                receivedTimestampMillis = receivedTimestampMillis,
                requireKnownSender = false
            )
            if (cbeFallback !is MultiBankParseResult.Unrecognized) {
                return cbeFallback
            }
        }
        return MultiBankParseResult.Unrecognized(
            "SMS did not match a verified Ethiopian bank or wallet alert format."
        )
    }
}
