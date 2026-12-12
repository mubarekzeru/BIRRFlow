package com.example.sms

import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.FinancialInstitution
import com.example.data.catalog.InstitutionKind
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import java.util.Locale

/**
 * High-precision, 100% on-device detector that automatically discovers Ethiopian banks and
 * digital wallets from real transactional SMS messages (English & Amharic) while strictly
 * avoiding false positives from ordinary personal SMS conversations.
 *
 * Detection rules:
 * 1. Verified parsers in [MultiBankSmsRegistry] always take priority (CBE, CBE Birr, Telebirr,
 *    M-PESA Ethiopia, Awash Bank, Dashen Bank, Bank of Abyssinia).
 * 2. Additional NBE-registered banks & Ethiopian digital wallets are discovered ONLY when a
 *    message has BOTH strong institutional identity evidence (known bank/wallet sender ID or
 *    official alert phrasing) AND strong financial transaction evidence (credit/debit/transfer
 *    keywords + currency amount or explicit account balance).
 * 3. Personal phone numbers (+2519..., 09..., +2517..., 07...) are rejected unless the body
 *    contains unmistakable official bank/wallet header structure.
 * 4. OTPs, verification codes, login alerts, promotional SMS, and casual mentions of bank names
 *    ("send me 500 birr on Telebirr", "meet near Dashen Bank") are rejected cleanly.
 */
object SmsInstitutionDetector {

    private data class InstitutionSignature(
        val institutionId: String,
        val senderTokens: List<String>,
        val bodyTokens: List<String>,
        val excludedTokens: List<String> = emptyList()
    )

    private val signatures: List<InstitutionSignature> = listOf(
        // Digital Wallets (evaluated BEFORE parent banks so bank-led wallets never collide with parent banks)
        InstitutionSignature("cbe_birr", listOf("cbebirr", "844"), listOf("cbe birr", "cbebirr", "cbe-birr", "ሲቢኢ ብር")),
        InstitutionSignature("telebirr", listOf("127", "telebirr"), listOf("telebirr", "e-money account", "ቴሌብር")),
        InstitutionSignature("mpesa", listOf("mpesa", "m-pesa"), listOf("m-pesa", "mpesa", "ኤም-ፔሳ")),
        InstitutionSignature("awash_birr", listOf("awashbirr"), listOf("awashbirr", "awash birr", "አዋሽ ብር")),
        InstitutionSignature("coopay_ebirr", listOf("coopay", "ebirr"), listOf("coopay", "e-birr", "ebirr", "ኩፔይ")),
        InstitutionSignature("amole", listOf("amole"), listOf("amole", "አሞሌ")),
        InstitutionSignature("apollo", listOf("apollo"), listOf("apollo digital", "apollo banking", "boa apollo")),
        InstitutionSignature("kacha", listOf("kacha"), listOf("kacha wallet", "kacha digital", "ካቻ")),
        InstitutionSignature("yaya", listOf("yayawallet", "yaya"), listOf("yaya wallet", "ያያ ዋሌት")),
        InstitutionSignature("tolopay", listOf("tolopay"), listOf("tolopay", "ቶሎፔይ")),
        InstitutionSignature("hellocash", listOf("hellocash"), listOf("hellocash", "hello cash", "ሄሎካሽ")),
        InstitutionSignature("mbirr", listOf("mbirr", "m-birr"), listOf("m-birr", "mbirr", "ኤም-ብር")),

        // Commercial & Specialized Ethiopian Banks
        InstitutionSignature("cbe", listOf("cbe", "combank"), listOf("commercial bank of ethiopia", "banking with cbe", "የኢትዮጵያ ንግድ ባንክ"), excludedTokens = listOf("cbe birr", "cbebirr")),
        InstitutionSignature("awash", listOf("awashbank", "awash"), listOf("awash bank", "awash international bank", "አዋሽ ባንክ"), excludedTokens = listOf("awashbirr", "awash birr")),
        InstitutionSignature("dashen", listOf("dashenbank", "dashen"), listOf("dashen bank", "ዳሸን ባንክ"), excludedTokens = listOf("amole")),
        InstitutionSignature("boa", listOf("abyssinia", "boabank", "boa"), listOf("bank of abyssinia", "abyssinia bank", "አቢሲኒያ ባንክ"), excludedTokens = listOf("apollo")),
        InstitutionSignature("wegagen", listOf("wegagen"), listOf("wegagen bank", "ወጋገን ባንክ")),
        InstitutionSignature("hibret", listOf("hibret", "unitedbank"), listOf("hibret bank", "united bank", "ህብረት ባንክ")),
        InstitutionSignature("nib", listOf("nibbank", "nibint"), listOf("nib international bank", "nib bank", "ንብ ባንክ", "ንብ ኢንተርናሽናል")),
        InstitutionSignature("coop", listOf("coopbank", "cbo"), listOf("cooperative bank of oromia", "coop bank", "የኦሮሚያ ኅብረት ሥራ ባንክ"), excludedTokens = listOf("coopay", "ebirr", "e-birr")),
        InstitutionSignature("lion", listOf("lionbank", "anbesa", "anbessa"), listOf("lion international bank", "anbesa bank", "anbessa bank", "አንበሳ ኢንተርናሽናል ባንክ")),
        InstitutionSignature("zemen", listOf("zemenbank", "zemen"), listOf("zemen bank", "ዘመን ባንክ")),
        InstitutionSignature("oromia", listOf("oromiabank", "oib"), listOf("oromia bank", "oromia international bank", "ኦሮሚያ ባንክ")),
        InstitutionSignature("berhan", listOf("berhanbank", "berhan"), listOf("berhan bank", "berhan international bank", "ብርሃን ባንክ")),
        InstitutionSignature("bunna", listOf("bunnabank", "bunna"), listOf("bunna bank", "bunna international bank", "ቡና ባንክ")),
        InstitutionSignature("abay", listOf("abaybank", "abay"), listOf("abay bank", "አባይ ባንክ")),
        InstitutionSignature("addis", listOf("addisbank", "adib"), listOf("addis international bank", "አዲስ ኢንተርናሽናል ባንክ")),
        InstitutionSignature("global", listOf("globalbank", "debubglobal"), listOf("global bank ethiopia", "debub global bank", "ግሎባል ባንክ")),
        InstitutionSignature("enat", listOf("enatbank", "enat"), listOf("enat bank", "እናት ባንክ")),
        InstitutionSignature("zamzam", listOf("zamzam"), listOf("zamzam bank", "ዘምዘም ባንክ")),
        InstitutionSignature("hijra", listOf("hijrabank", "hijra"), listOf("hijra bank", "ሂጅራ ባንክ")),
        InstitutionSignature("siinqee", listOf("siinqee", "sinqee"), listOf("siinqee bank", "sinqee bank", "ሲንቄ ባንክ")),
        InstitutionSignature("shabelle", listOf("shabelle"), listOf("shabelle bank", "ሸበሌ ባንክ")),
        InstitutionSignature("amhara", listOf("amharabank", "amhara"), listOf("amhara bank", "አማራ ባንክ")),
        InstitutionSignature("ahadu", listOf("ahadubank", "ahadu"), listOf("ahadu bank", "አሐዱ ባንክ")),
        InstitutionSignature("goh_betoch", listOf("gohbetoch", "gohbank"), listOf("goh betoch bank", "ጎህ ቤቶች ባንክ")),
        InstitutionSignature("tsehay", listOf("tsehaybank", "tsehay"), listOf("tsehay bank", "ፀሐይ ባንክ")),
        InstitutionSignature("tsedey", listOf("tsedeybank", "tsedey"), listOf("tsedey bank", "ፀደይ ባንክ")),
        InstitutionSignature("gadaa", listOf("gadaabank", "gadaa"), listOf("gadaa bank", "ገዳ ባንክ")),
        InstitutionSignature("rammis", listOf("rammisbank", "rammis"), listOf("rammis bank", "ራሚስ ባንክ")),
        InstitutionSignature("sidama", listOf("sidamabank", "sidama"), listOf("sidama bank", "ሲዳማ ባንክ")),
        InstitutionSignature("omo", listOf("omobank"), listOf("omo bank", "ኦሞ ባንክ")),
        InstitutionSignature("siket", listOf("siketbank", "siket"), listOf("siket bank", "ስኬት ባንክ")),
        InstitutionSignature("dbe", listOf("dbebank"), listOf("development bank of ethiopia", "የኢትዮጵያ ልማት ባንክ"))
    )

    private val personalPhoneRegex = Regex("""^(?:\+?251|0)[79]\d{8}$""")

    private val creditKeywords = listOf(
        "credited", "you have received", "received etb", "received birr", "has been credited",
        "deposited", "cash in", "inward transfer", "credit alert",
        "ተቀብለዋል", "ገቢ ሆኗል", "ገቢ ተደርጓል", "ተጨምሯል"
    )

    private val debitKeywords = listOf(
        "debited", "debit transaction", "has been debited", "you have transferred",
        "successfully transferred", "transferred", "transfer of",
        "you have sent", "you have paid", "sent to", "paid to", "withdrawn", "cash out",
        "deducted", "debit alert", "payment of",
        "አስተላልፈዋል", "ከፍለዋል", "ልከዋል", "ወጪ ሆኗል", "ተቀንሷል"
    )

    private val conversationalNoiseKeywords = listOf(
        "please send", "can you send", "send me", "transfer me", "meet me", "near ",
        "branch near", "call me", "did you receive", "let me know", "how much"
    )

    private val institutionalAlertCues = listOf(
        "dear ", "your account", "account no", "account number", "account 1", "account 0",
        "current balance", "available balance", "new balance", "e-money account",
        "transaction number", "transaction id", "ref no", "reference", "confirmed.",
        "thank you for banking", "thanks for banking", "thank you for using",
        "service charge", "service fee", "ቀሪ ሂሳብ", "የሂሳብዎ", "ውድ ደንበኛ"
    )

    private val currencyAmountRegex = Regex(
        """(?:(?:etb|birr|br\.?|usd|eur|gbp|ብር)\s*${SmsParsingUtils.MONEY_NUM}|${SmsParsingUtils.MONEY_NUM}\s*(?:etb|birr|br\.?|usd|eur|gbp|ብር))""",
        RegexOption.IGNORE_CASE
    )

    private val accountMaskRegex = Regex(
        """account\s*(?:no\.?|number|#)?\s*${SmsParsingUtils.ACCOUNT_TOKEN}""",
        RegexOption.IGNORE_CASE
    )

    private val toPartyRegex = Regex(
        """\bto\s+([A-Za-z][A-Za-z\s.'-]{2,55}?)(?:\s+via\b|\s+on\b|\s*\(|\.|,|;|\s+ref|\s+avail|\s+bal|\s+your\b|$)""",
        RegexOption.IGNORE_CASE
    )

    private val fromPartyRegex = Regex(
        """\bfrom\s+([A-Za-z][A-Za-z\s.'-]{2,55}?)(?:\s+via\b|\s+on\b|\s*\(|\.|,|;|\s+ref|\s+avail|\s+bal|\s+your\b|$)""",
        RegexOption.IGNORE_CASE
    )

    fun isPersonalPhoneNumber(sender: String): Boolean {
        val compact = sender.replace(Regex("""[\s()-]"""), "")
        return personalPhoneRegex.matches(compact)
    }

    /**
     * Fast pre-filter used by BroadcastReceiver and inbox scanner to skip ordinary personal SMS
     * immediately without allocating regex matches or hitting Room.
     */
    private fun isBalanceInquiryOnly(lowerBody: String): Boolean {
        val hasMovement = creditKeywords.any { lowerBody.contains(it) } ||
            debitKeywords.any { lowerBody.contains(it) }
        if (hasMovement) return false
        return lowerBody.contains("balance inquiry") ||
            lowerBody.contains("balance enquiry") ||
            lowerBody.contains("your current balance") ||
            lowerBody.contains("available balance") ||
            lowerBody.contains("ቀሪ ሂሳብ")
    }

    fun isLikelyFinancialTransactionSms(sender: String, body: String): Boolean {
        if (body.isBlank()) return false
        if (isPersonalPhoneNumber(sender)) return false
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (SmsParsingUtils.isOtpOrPromo(normalized)) return false
        val lower = normalized.lowercase(Locale.US)
        if (conversationalNoiseKeywords.any { lower.contains(it) }) return false
        if (isBalanceInquiryOnly(lower)) return false

        val hasMovementKeyword = creditKeywords.any { lower.contains(it) } ||
            debitKeywords.any { lower.contains(it) }
        if (!hasMovementKeyword) return false

        if (MultiBankSmsRegistry.isSupportedSms(sender, normalized)) return true
        val inst = identifyInstitution(sender, normalized) ?: return false
        return hasSufficientTransactionEvidence(sender, normalized, inst)
    }

    /**
     * Identifies the canonical Ethiopian bank or wallet matching the SMS sender/body, or null
     * if the message cannot be reliably attributed to a real Ethiopian financial institution.
     */
    fun identifyInstitution(sender: String, body: String): FinancialInstitution? {
        val cleanSender = sender.trim().lowercase(Locale.US).replace(Regex("""[\s_-]"""), "")
        val cleanBody = body.lowercase(Locale.US)
        if (isPersonalPhoneNumber(sender)) return null

        for (sig in signatures) {
            if (sig.excludedTokens.any { cleanBody.contains(it) || cleanSender.contains(it.replace(" ", "")) }) {
                continue
            }
            val senderMatch = cleanSender.isNotEmpty() && sig.senderTokens.any { tok ->
                cleanSender == tok || (tok.length >= 4 && cleanSender.contains(tok))
            }
            val bodyMatch = sig.bodyTokens.any { tok -> cleanBody.contains(tok) }
            if (senderMatch || bodyMatch) {
                return EthiopianInstitutionDirectory.findById(sig.institutionId)
            }
        }
        return null
    }

    private fun hasSufficientTransactionEvidence(
        sender: String,
        body: String,
        institution: FinancialInstitution
    ): Boolean {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (SmsParsingUtils.isOtpOrPromo(normalized)) return false
        val lower = normalized.lowercase(Locale.US)

        // Reject conversational personal chatter mentioning a bank name
        if (conversationalNoiseKeywords.any { lower.contains(it) }) return false

        val hasCredit = creditKeywords.any { lower.contains(it) }
        val hasDebit = debitKeywords.any { lower.contains(it) }
        if (!hasCredit && !hasDebit) return false

        val hasAmount = currencyAmountRegex.containsMatchIn(normalized)
        val hasBalance = SmsParsingUtils.extractExplicitBalance(normalized) != null
        if (!hasAmount && !hasBalance) return false

        // Require either a verified sender token OR explicit institutional alert phrasing
        val cleanSender = sender.trim().lowercase(Locale.US).replace(Regex("""[\s_-]"""), "")
        val sig = signatures.firstOrNull { it.institutionId == institution.id }
        val senderVerified = cleanSender.isNotEmpty() && (sig?.senderTokens?.any { tok ->
            cleanSender == tok || (tok.length >= 4 && cleanSender.contains(tok))
        } == true)

        val hasAlertCue = institutionalAlertCues.any { lower.contains(it) } || hasBalance
        return senderVerified || hasAlertCue
    }

    /**
     * Unified parser entry point:
     * 1. First delegates to [MultiBankSmsRegistry] (preserving 100% of CBE Format 1/2/3 and all
     *    verified Ethiopian bank/wallet parsers).
     * 2. If unrecognized by a dedicated parser, evaluates [SmsInstitutionDetector] so any other
     *    Ethiopian bank or wallet present in the user's SMS inbox is automatically discovered
     *    with strict evidence validation and without inventing balances.
     */
    fun parseOrDiscover(
        sender: String,
        body: String,
        receivedTimestampMillis: Long = System.currentTimeMillis(),
        requireKnownSender: Boolean = false
    ): MultiBankParseResult {
        val normalized = SmsParsingUtils.normalizeWhitespace(body)
        if (normalized.isBlank()) {
            return MultiBankParseResult.Unrecognized("Empty SMS body")
        }
        if (requireKnownSender && isPersonalPhoneNumber(sender)) {
            return MultiBankParseResult.Unrecognized("Ignored personal phone number SMS")
        }
        if (SmsParsingUtils.isOtpOrPromo(normalized)) {
            return MultiBankParseResult.Unrecognized("OTP or promotional alert ignored")
        }

        // Reject casual personal messages and balance-inquiry-only alerts before running any parser
        val lower = normalized.lowercase(Locale.US)
        if (conversationalNoiseKeywords.any { lower.contains(it) }) {
            return MultiBankParseResult.Unrecognized("Conversational message ignored")
        }
        if (isBalanceInquiryOnly(lower)) {
            return MultiBankParseResult.Unrecognized("Balance inquiry SMS ignored")
        }

        // 1. Dedicated verified parsers take top priority (preserves all CBE / Telebirr / CBE Birr / M-PESA / Awash / Dashen / BoA accuracy)
        val primaryResult = MultiBankSmsRegistry.parse(
            sender = sender,
            body = normalized,
            receivedTimestampMillis = receivedTimestampMillis,
            requireKnownSender = requireKnownSender
        )
        if (primaryResult !is MultiBankParseResult.Unrecognized) {
            return primaryResult
        }

        // 2. Dynamic discovery for any other Ethiopian bank or wallet present in device SMS
        val institution = identifyInstitution(sender, normalized)
            ?: return MultiBankParseResult.Unrecognized("No Ethiopian financial institution identified")

        val clean = SmsParsingUtils.stripUrls(normalized)
        val ref = SmsParsingUtils.extractReference(clean)
        if (SmsParsingUtils.isFailedMessage(clean)) {
            return MultiBankParseResult.FailedTransaction(
                institutionId = institution.id,
                reason = "Failed ${institution.shortName} transaction ignored",
                referenceNumber = ref
            )
        }

        if (!hasSufficientTransactionEvidence(sender, clean, institution)) {
            return MultiBankParseResult.Unrecognized("Insufficient transactional evidence for ${institution.shortName}")
        }

        val cleanLower = clean.lowercase(Locale.US)
        val isCredit = creditKeywords.any { cleanLower.contains(it) }
        val isDebit = debitKeywords.any { cleanLower.contains(it) }
        val type = if (isCredit && !isDebit) TransactionType.INCOME else TransactionType.EXPENSE

        val amountMatch = currencyAmountRegex.find(clean)
        val amount = amountMatch?.let { m ->
            SmsParsingUtils.parseMoney(m.groupValues[1].ifBlank { m.groupValues[2] })
        } ?: return MultiBankParseResult.Unrecognized("No transaction amount found for ${institution.shortName}")

        val explicitBalance = SmsParsingUtils.extractExplicitBalance(clean)
        val fee = SmsParsingUtils.extractFee(clean)
        val vat = SmsParsingUtils.extractVat(clean)
        val total = if (type == TransactionType.EXPENSE) SmsParsingUtils.round2(amount + fee + vat) else amount
        val currency = SmsParsingUtils.extractCurrency(clean)
        val accountMask = accountMaskRegex.find(clean)?.groupValues?.getOrNull(1).orEmpty()

        val rawParty = if (type == TransactionType.INCOME) {
            fromPartyRegex.find(clean)?.groupValues?.getOrNull(1)
        } else {
            toPartyRegex.find(clean)?.groupValues?.getOrNull(1)
        }
        val counterparty = SmsParsingUtils.cleanCounterparty(rawParty).let { name ->
            if (name.lowercase(Locale.US).startsWith("account")) "" else name
        }

        val parsed = ParsedCbeTransaction(
            type = type,
            transactionSubtype = if (counterparty.isBlank() && type == TransactionType.EXPENSE) {
                TransactionSubtype.DEBIT
            } else {
                TransactionSubtype.TRANSFER
            },
            amount = amount,
            counterpartyName = counterparty,
            timestampMillis = receivedTimestampMillis,
            referenceNumber = ref,
            accountBalanceAfter = explicitBalance, // Strictly null if no explicit balance — NEVER invented!
            smsSender = sender.ifBlank { institution.shortName },
            smsHash = SmsParsingUtils.sha256("${sender.trim().lowercase(Locale.US)}|$normalized"),
            rawSummary = "${institution.shortName} ${if (type == TransactionType.INCOME) "Credit" else "Debit"} $currency $total",
            totalAmount = total,
            serviceCharge = fee,
            vat = vat,
            sourceAccount = if (type == TransactionType.EXPENSE) accountMask else "",
            destinationAccount = if (type == TransactionType.INCOME) accountMask else "",
            bank = institution.shortName,
            redactedSmsForDebug = SmsParsingUtils.redactForDebug(normalized),
            recipientName = if (type == TransactionType.EXPENSE) counterparty.ifBlank { null } else null,
            senderName = if (type == TransactionType.INCOME) counterparty.ifBlank { null } else null
        )

        return MultiBankParseResult.Success(
            MultiBankParsedTransaction(
                institutionId = institution.id,
                institutionKind = institution.kind,
                currency = currency,
                parsed = parsed
            )
        )
    }
}
