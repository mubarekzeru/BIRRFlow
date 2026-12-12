package com.example

import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.InstitutionKind
import com.example.data.catalog.OperatingStatus
import com.example.data.catalog.SmsSupportLevel
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import com.example.sms.MultiBankParseResult
import com.example.sms.MultiBankSmsRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBankSmsParserUnitTest {

    @Test
    fun `NBE bank directory has 32 deduplicated banks with renamed former names searchable as aliases only`() {
        val banks = EthiopianInstitutionDirectory.BANKS
        assertEquals(32, banks.size)
        assertEquals(banks.size, banks.map { it.id }.distinct().size)
        assertTrue(banks.all { it.kind == InstitutionKind.BANK })

        // Former names must NOT appear as duplicate top-level bank entries
        assertFalse(banks.any { it.officialName.equals("United Bank", ignoreCase = true) })
        assertFalse(banks.any { it.officialName.equals("Debub Global Bank", ignoreCase = true) })
        assertFalse(banks.any { it.officialName.equals("Oromia International Bank", ignoreCase = true) })
        assertFalse(banks.any { it.officialName.equals("Anbesa Bank", ignoreCase = true) })

        // Former names MUST remain searchable and resolve to their canonical renamed bank
        val hibretMatches = EthiopianInstitutionDirectory.searchBanks("United Bank")
        assertEquals(1, hibretMatches.size)
        assertEquals("hibret", hibretMatches.first().id)

        val globalMatches = EthiopianInstitutionDirectory.searchBanks("Debub Global")
        assertEquals(1, globalMatches.size)
        assertEquals("global", globalMatches.first().id)

        val oromiaMatches = EthiopianInstitutionDirectory.searchBanks("Oromia International Bank")
        assertEquals(1, oromiaMatches.size)
        assertEquals("oromia", oromiaMatches.first().id)

        val lionMatches = EthiopianInstitutionDirectory.searchBanks("Anbesa")
        assertEquals(1, lionMatches.size)
        assertEquals("lion", lionMatches.first().id)
    }

    @Test
    fun `digital wallets directory separates commercialized, pilot, and legacy wallets and excludes national switches`() {
        val wallets = EthiopianInstitutionDirectory.WALLETS
        assertEquals(12, wallets.size)
        assertEquals(wallets.size, wallets.map { it.id }.distinct().size)
        assertTrue(wallets.all { it.kind == InstitutionKind.WALLET })

        assertTrue(wallets.any { it.operatingStatus == OperatingStatus.COMMERCIALIZED && it.id == "telebirr" })
        assertTrue(wallets.any { it.operatingStatus == OperatingStatus.COMMERCIALIZED && it.id == "cbe_birr" })
        assertTrue(wallets.any { it.operatingStatus == OperatingStatus.COMMERCIALIZED && it.id == "mpesa" })
        assertTrue(wallets.any { it.operatingStatus == OperatingStatus.PILOT })
        assertTrue(wallets.any { it.operatingStatus == OperatingStatus.LEGACY })

        // Switches / payment gateways should not be listed as personal wallets
        assertFalse(wallets.any { it.officialName.contains("EthSwitch", ignoreCase = true) })
        assertFalse(wallets.any { it.officialName.contains("Premier Switch", ignoreCase = true) })
    }

    @Test
    fun `every SMS parser aligns with EthiopianInstitutionDirectory and every verified SMS institution has a parser`() {
        val parserIds = MultiBankSmsRegistry.parsers.map { it.institutionId }.toSet()
        for (parser in MultiBankSmsRegistry.parsers) {
            val directoryEntry = EthiopianInstitutionDirectory.findById(parser.institutionId)
            assertNotNull("Parser ${parser.institutionId} missing in EthiopianInstitutionDirectory", directoryEntry)
            assertEquals(SmsSupportLevel.VERIFIED_AUTO, directoryEntry!!.smsSupport)
            assertEquals(directoryEntry.kind, parser.institutionKind)
        }

        val verifiedIds = EthiopianInstitutionDirectory.verifiedSmsInstitutions().map { it.id }.toSet()
        assertEquals(verifiedIds, parserIds)
    }

    @Test
    fun `parses Telebirr English incoming, outgoing, and Amharic SMS with explicit E-Money balance`() {
        val incomingSms =
            "Dear customer, You have received ETB 2,500.00 from Dawit Bekele (251911223344) on 12/04/2026 10:15:00. Your transaction number is BL84X92K10. Your current E-Money Account balance is ETB 3,750.50. Thank you for using telebirr."
        val incRes = MultiBankSmsRegistry.parse("127", incomingSms, 1_765_000_000_000L)
        assertTrue("Expected Success, got $incRes", incRes is MultiBankParseResult.Success)
        val inc = (incRes as MultiBankParseResult.Success).result
        assertEquals("telebirr", inc.institutionId)
        assertEquals(InstitutionKind.WALLET, inc.institutionKind)
        assertEquals(TransactionType.INCOME, inc.parsed.type)
        assertEquals(2500.00, inc.parsed.amount, 0.001)
        assertEquals("Dawit Bekele", inc.parsed.counterpartyName)
        assertEquals("BL84X92K10", inc.parsed.referenceNumber)
        assertEquals(3750.50, inc.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val outgoingSms =
            "Dear customer, You have transferred ETB 450.00 to Selamawit Tadesse (251922334455). Service fee of ETB 3.00 and VAT(15%) of ETB 0.45. Transaction number: TB99887766. Your current E-Money Account balance is ETB 3,297.05. telebirr"
        val outRes = MultiBankSmsRegistry.parse("127", outgoingSms, 1_765_000_060_000L)
        assertTrue("Expected Success, got $outRes", outRes is MultiBankParseResult.Success)
        val out = (outRes as MultiBankParseResult.Success).result
        assertEquals("telebirr", out.institutionId)
        assertEquals(TransactionType.EXPENSE, out.parsed.type)
        assertEquals(450.00, out.parsed.amount, 0.001)
        assertEquals(3.00, out.parsed.serviceCharge, 0.001)
        assertEquals(0.45, out.parsed.vat, 0.001)
        assertEquals(453.45, out.parsed.totalAmount, 0.001)
        assertEquals("Selamawit Tadesse", out.parsed.counterpartyName)
        assertEquals(3297.05, out.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val amharicSms =
            "ቴሌብር፡ ብር 600.00 ተቀብለዋል። ቀሪ ሂሳብዎ ብር 1,850.00 ነው።"
        val amRes = MultiBankSmsRegistry.parse("127", amharicSms, 1_765_000_120_000L)
        assertTrue("Expected Success for Amharic Telebirr, got $amRes", amRes is MultiBankParseResult.Success)
        val am = (amRes as MultiBankParseResult.Success).result
        assertEquals("telebirr", am.institutionId)
        assertEquals(TransactionType.INCOME, am.parsed.type)
        assertEquals(600.00, am.parsed.amount, 0.001)
        assertEquals(1850.00, am.parsed.accountBalanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun `routes CBE Birr wallet alerts strictly to cbe_birr and never collides with CBE Bank`() {
        val cbeBirrSms =
            "Dear Customer, You have paid ETB 320.00 to Shoa Supermarket via CBE Birr. Service charge of ETB 2.00. Ref No: CB20261234. Your CBE Birr balance is ETB 1,480.00."
        val res = MultiBankSmsRegistry.parse("CBEBirr", cbeBirrSms, 1_765_001_000_000L)
        assertTrue("Expected Success, got $res", res is MultiBankParseResult.Success)
        val ok = (res as MultiBankParseResult.Success).result
        assertEquals("cbe_birr", ok.institutionId)
        assertEquals(InstitutionKind.WALLET, ok.institutionKind)
        assertEquals("CBE Birr", ok.parsed.bank)
        assertEquals(TransactionType.EXPENSE, ok.parsed.type)
        assertEquals(320.00, ok.parsed.amount, 0.001)
        assertEquals(322.00, ok.parsed.totalAmount, 0.001)
        assertEquals("Shoa Supermarket", ok.parsed.counterpartyName)
        assertEquals(1480.00, ok.parsed.accountBalanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun `parses M-PESA Ethiopia incoming and outgoing alerts with confirmation code and explicit balance`() {
        val mpesaOut =
            "RKL89X23AB Confirmed. ETB 1,200.00 sent to Hana Girma 0712345678 on 12/04/26. Transaction cost ETB 5.00. New M-PESA balance is ETB 4,310.25."
        val outRes = MultiBankSmsRegistry.parse("M-PESA", mpesaOut, 1_765_002_000_000L)
        assertTrue("Expected Success, got $outRes", outRes is MultiBankParseResult.Success)
        val out = (outRes as MultiBankParseResult.Success).result
        assertEquals("mpesa", out.institutionId)
        assertEquals(InstitutionKind.WALLET, out.institutionKind)
        assertEquals(TransactionType.EXPENSE, out.parsed.type)
        assertEquals(1200.00, out.parsed.amount, 0.001)
        assertEquals(5.00, out.parsed.serviceCharge, 0.001)
        assertEquals(1205.00, out.parsed.totalAmount, 0.001)
        assertEquals("Hana Girma", out.parsed.counterpartyName)
        assertEquals("RKL89X23AB", out.parsed.referenceNumber)
        assertEquals(4310.25, out.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val mpesaIn =
            "RKL89X99ZZ Confirmed. You have received ETB 800.00 from Yonatan Kebede 251711223344 on 12/04/26. New M-PESA balance is ETB 5,110.25."
        val inRes = MultiBankSmsRegistry.parse("M-PESA", mpesaIn, 1_765_002_060_000L)
        assertTrue("Expected Success, got $inRes", inRes is MultiBankParseResult.Success)
        val inc = (inRes as MultiBankParseResult.Success).result
        assertEquals("mpesa", inc.institutionId)
        assertEquals(TransactionType.INCOME, inc.parsed.type)
        assertEquals(800.00, inc.parsed.amount, 0.001)
        assertEquals("Yonatan Kebede", inc.parsed.counterpartyName)
        assertEquals(5110.25, inc.parsed.accountBalanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun `parses Awash Bank, Dashen Bank, and Bank of Abyssinia alerts with account mask and explicit balance`() {
        val awashSms =
            "Dear Customer, Your Awash Bank account 0132****7890 has been credited with ETB 15,000.00 from Ethio Tech PLC. Available balance is ETB 42,500.00. Ref: AW88776655."
        val awashRes = MultiBankSmsRegistry.parse("AwashBank", awashSms, 1_765_003_000_000L)
        assertTrue("Expected Success, got $awashRes", awashRes is MultiBankParseResult.Success)
        val awash = (awashRes as MultiBankParseResult.Success).result
        assertEquals("awash", awash.institutionId)
        assertEquals(InstitutionKind.BANK, awash.institutionKind)
        assertEquals(TransactionType.INCOME, awash.parsed.type)
        assertEquals(15000.00, awash.parsed.amount, 0.001)
        assertEquals("0132****7890", awash.parsed.destinationAccount)
        assertEquals(42500.00, awash.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val dashenSms =
            "Dashen Bank: Your account 5012****4411 has been debited with ETB 2,400.00 to Kaldis Coffee. Service charge ETB 10.00. Current balance is ETB 18,900.50. Ref: DB77665544."
        val dashenRes = MultiBankSmsRegistry.parse("DashenBank", dashenSms, 1_765_003_060_000L)
        assertTrue("Expected Success, got $dashenRes", dashenRes is MultiBankParseResult.Success)
        val dashen = (dashenRes as MultiBankParseResult.Success).result
        assertEquals("dashen", dashen.institutionId)
        assertEquals(TransactionType.EXPENSE, dashen.parsed.type)
        assertEquals(2400.00, dashen.parsed.amount, 0.001)
        assertEquals(2410.00, dashen.parsed.totalAmount, 0.001)
        assertEquals("5012****4411", dashen.parsed.sourceAccount)
        assertEquals(18900.50, dashen.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val boaSms =
            "Bank of Abyssinia: Account 1099****3322 debited with ETB 750.00. Available balance: ETB 9,120.00. Ref: BOA55443322."
        val boaRes = MultiBankSmsRegistry.parse("Abyssinia", boaSms, 1_765_003_120_000L)
        assertTrue("Expected Success, got $boaRes", boaRes is MultiBankParseResult.Success)
        val boa = (boaRes as MultiBankParseResult.Success).result
        assertEquals("boa", boa.institutionId)
        assertEquals(TransactionType.EXPENSE, boa.parsed.type)
        assertEquals(TransactionSubtype.DEBIT, boa.parsed.transactionSubtype)
        assertEquals(750.00, boa.parsed.amount, 0.001)
        assertEquals("1099****3322", boa.parsed.sourceAccount)
        assertEquals(9120.00, boa.parsed.accountBalanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun `preserves all three real CBE SMS formats via MultiBankSmsRegistry`() {
        val f1 =
            "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE."
        val r1 = MultiBankSmsRegistry.parse("CBE", f1, 1_765_004_000_000L)
        assertTrue(r1 is MultiBankParseResult.Success)
        val p1 = (r1 as MultiBankParseResult.Success).result
        assertEquals("cbe", p1.institutionId)
        assertEquals(TransactionType.EXPENSE, p1.parsed.type)
        assertEquals(3000.00, p1.parsed.totalAmount, 0.001)
        assertEquals(266.70, p1.parsed.accountBalanceAfter ?: -1.0, 0.001)
        assertEquals("Medina Humed Mohammed", p1.parsed.counterpartyName)

        val f2 =
            "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."
        val r2 = MultiBankSmsRegistry.parse("CBE", f2, 1_765_004_060_000L)
        assertTrue(r2 is MultiBankParseResult.Success)
        val p2 = (r2 as MultiBankParseResult.Success).result
        assertEquals("cbe", p2.institutionId)
        assertEquals(TransactionType.INCOME, p2.parsed.type)
        assertEquals(2200.00, p2.parsed.amount, 0.001)
        assertEquals(3795.70, p2.parsed.accountBalanceAfter ?: -1.0, 0.001)

        val f3 =
            "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 56.70. Thanks for Banking with CBE."
        val r3 = MultiBankSmsRegistry.parse("CBE", f3, 1_765_004_120_000L)
        assertTrue(r3 is MultiBankParseResult.Success)
        val p3 = (r3 as MultiBankParseResult.Success).result
        assertEquals("cbe", p3.institutionId)
        assertEquals(TransactionType.EXPENSE, p3.parsed.type)
        assertEquals(TransactionSubtype.DEBIT, p3.parsed.transactionSubtype)
        assertEquals(50.00, p3.parsed.totalAmount, 0.001)
        assertEquals(56.70, p3.parsed.accountBalanceAfter ?: -1.0, 0.001)
        assertNull(p3.parsed.recipientName)
    }

    @Test
    fun `rejects failed transactions and OTP security alerts across all institutions`() {
        val telebirrFailed =
            "Dear customer, Your transfer of ETB 500.00 via telebirr failed due to insufficient balance."
        assertTrue(MultiBankSmsRegistry.parse("127", telebirrFailed) is MultiBankParseResult.FailedTransaction)

        val mpesaOtp =
            "Your M-PESA OTP verification code is 482910. Do not share this secret code with anyone."
        assertTrue(MultiBankSmsRegistry.parse("M-PESA", mpesaOtp) is MultiBankParseResult.Unrecognized)

        val awashOtp =
            "Awash Bank: Your one time password is 991204. Do not share."
        assertTrue(MultiBankSmsRegistry.parse("AwashBank", awashOtp) is MultiBankParseResult.Unrecognized)
    }
}
