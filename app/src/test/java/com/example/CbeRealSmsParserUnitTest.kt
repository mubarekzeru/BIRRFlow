package com.example

import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import com.example.sms.CbeSmsParser
import com.example.sms.ParsedSmsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CbeRealSmsParserUnitTest {

    // ---- FORMAT 1: OUTGOING TRANSFER ----

    @Test
    fun `format 1 - parses real outgoing CBE transfer SMS with masked accounts accurately`() {
        val sms = "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals("SUCCESS", tx.status)
        assertEquals(3000.00, tx.amount, 0.001)
        assertEquals("Medina Humed Mohammed", tx.recipientName)
        assertEquals("Medina Humed Mohammed", tx.counterpartyName)
        assertNull(tx.senderName)
        assertEquals("1********6587", tx.sourceAccount)
        assertEquals("1********1668", tx.destinationAccount)
        assertEquals(0.00, tx.serviceCharge, 0.001)
        assertEquals(0.00, tx.vat, 0.001)
        assertEquals(0.00, tx.disasterRecoveryCharge, 0.001)
        assertEquals(3000.00, tx.totalAmount, 0.001)
        assertEquals(266.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("CBE", tx.bank)
    }

    @Test
    fun `format 1 - parses outgoing CBE SMS with shortened accounts verbatim`() {
        val sms = "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 16587 to account 11668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals("SUCCESS", tx.status)
        assertEquals(3000.00, tx.amount, 0.001)
        assertEquals("Medina Humed Mohammed", tx.recipientName)
        assertEquals("16587", tx.sourceAccount)
        assertEquals("11668", tx.destinationAccount)
        assertEquals(0.00, tx.serviceCharge, 0.001)
        assertEquals(0.00, tx.vat, 0.001)
        assertEquals(0.00, tx.disasterRecoveryCharge, 0.001)
        assertEquals(3000.00, tx.totalAmount, 0.001)
        assertEquals(266.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("CBE", tx.bank)
    }

    // ---- FORMAT 2: INCOMING TRANSFER ----

    @Test
    fun `format 2 - parses real incoming CBE transfer SMS with masked accounts accurately`() {
        val sms = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.INCOME, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals("SUCCESS", tx.status)
        assertEquals(2200.00, tx.amount, 0.001)
        assertEquals(2200.00, tx.totalAmount, 0.001)
        assertEquals("Mohamed Awol Ahmed", tx.senderName)
        assertEquals("Mohamed Awol Ahmed", tx.counterpartyName)
        assertNull(tx.recipientName)
        assertEquals("1********1937", tx.sourceAccount)
        assertEquals("1********6587", tx.destinationAccount)
        assertEquals(3795.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("CBE", tx.bank)
    }

    @Test
    fun `format 2 - parses incoming CBE SMS with shortened accounts verbatim`() {
        val sms = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 11937 (Mohamed Awol Ahmed) to your account 16587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.INCOME, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals("SUCCESS", tx.status)
        assertEquals(2200.00, tx.amount, 0.001)
        assertEquals("Mohamed Awol Ahmed", tx.senderName)
        assertEquals("11937", tx.sourceAccount)
        assertEquals("16587", tx.destinationAccount)
        assertEquals(3795.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("CBE", tx.bank)
    }

    // ---- FORMAT 3: DEBIT TRANSACTION ----

    @Test
    fun `format 3 - parses real CBE debit transaction SMS accurately without fabricating recipient or sender`() {
        val sms = "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 56.70. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.DEBIT, tx.transactionSubtype)
        assertEquals("SUCCESS", tx.status)
        assertEquals(50.00, tx.amount, 0.001)
        assertEquals("1********6587", tx.sourceAccount)
        assertEquals("", tx.destinationAccount)
        assertNull("Debit transaction must NOT fabricate a recipientName", tx.recipientName)
        assertNull("Debit transaction must NOT fabricate a senderName", tx.senderName)
        assertEquals("", tx.counterpartyName)
        assertEquals("CBE Debit Transaction", tx.displayCounterpartyName)
        assertEquals(0.00, tx.serviceCharge, 0.001)
        assertEquals(0.00, tx.vat, 0.001)
        assertEquals(0.00, tx.disasterRecoveryCharge, 0.001)
        assertEquals(50.00, tx.totalAmount, 0.001)
        assertEquals(56.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("CBE", tx.bank)

        // Debug redaction strips customer greeting cleanly for Format 3 too
        assertFalse(tx.redactedSmsForDebug.contains("Mubarek Zeru"))
    }

    @Test
    fun `format 3 - dynamically parses arbitrary debit amounts, non-zero fees, accounts, and line breaks`() {
        val sms = """
            Dear Account Holder
            A debit transaction of   ETB 1,250.50 has occurred on your account 1********9012.
            Service charge of ETB 10.00 and VAT(15%) of ETB 1.50 and Disaster Recovery(5%) of ETB 0.50
            with total of ETB 1,262.50.
            Your current balance is ETB 8,737.50.
            https://apps.cbe.com.et:100/?id=FT26342DEB99
            Thanks for Banking with CBE.
        """.trimIndent()

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.DEBIT, tx.transactionSubtype)
        assertEquals(1250.50, tx.amount, 0.001)
        assertEquals(10.00, tx.serviceCharge, 0.001)
        assertEquals(1.50, tx.vat, 0.001)
        assertEquals(0.50, tx.disasterRecoveryCharge, 0.001)
        assertEquals(1262.50, tx.totalAmount, 0.001)
        assertEquals(8737.50, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("1********9012", tx.sourceAccount)
        assertEquals("FT26342DEB99", tx.referenceNumber)
        assertNull(tx.recipientName)
        assertNull(tx.senderName)
        assertEquals("CBE Debit Transaction", tx.displayCounterpartyName)
    }

    // ---- CROSS-FORMAT PRIORITY, FEES, URLS & EDGE CASES ----

    @Test
    fun `extracts non-zero service charge, VAT, disaster recovery, and total without adding fees twice`() {
        val sms = "Dear Account Holder You have successfully transferred ETB 1,000.00 from account 1********4411 to account 1********9922 (Selamawit Bekele). Service charge of ETB 5.00 and VAT(15%) of ETB 0.75 and Disaster Recovery(5%) of ETB 0.25 with total of ETB 1,006.00. Your current balance is ETB 14,500.50. Thanks for Banking with CBE."

        val result = CbeSmsParser.parse(sender = "CBE", body = sms)
        assertTrue(result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals(1000.00, tx.amount, 0.001)
        assertEquals(5.00, tx.serviceCharge, 0.001)
        assertEquals(0.75, tx.vat, 0.001)
        assertEquals(0.25, tx.disasterRecoveryCharge, 0.001)
        // Must equal 1006.00, never 1012.00
        assertEquals(1006.00, tx.totalAmount, 0.001)
        assertEquals(14500.50, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("Selamawit Bekele", tx.recipientName)
    }

    @Test
    fun `handles extra spaces, line breaks, and ignores receipt or feedback URLs for financial values`() {
        val smsWithUrlsAndBreaks = """
            Dear Mubarek Zeru
            You have successfully transferred   ETB 3,000.00
            from account   1********6587
            to account 1********1668 (  Medina Humed Mohammed  ).
            Service charge of ETB 0.00 and VAT(15%) of ETB 0.00
            and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00.
            Your current balance is ETB 266.70.
            View receipt: https://apps.cbe.com.et:100/?id=FT26342REAL88
            Feedback: https://feedback.cbe.com.et/survey?score=500&ref=9999
            Thanks for Banking with CBE.
        """.trimIndent()

        val result = CbeSmsParser.parse(sender = "CBE", body = smsWithUrlsAndBreaks)
        assertTrue("Expected Success but got $result", result is ParsedSmsResult.Success)
        val tx = (result as ParsedSmsResult.Success).transaction

        assertEquals(TransactionType.EXPENSE, tx.transactionType)
        assertEquals(TransactionSubtype.TRANSFER, tx.transactionSubtype)
        assertEquals(3000.00, tx.amount, 0.001)
        assertEquals(3000.00, tx.totalAmount, 0.001)
        assertEquals(266.70, tx.currentBalance ?: -1.0, 0.001)
        assertEquals("Medina Humed Mohammed", tx.recipientName)
        assertEquals("1********6587", tx.sourceAccount)
        assertEquals("1********1668", tx.destinationAccount)
        assertEquals("FT26342REAL88", tx.referenceNumber)

        // Privacy-conscious debug string redacts customer greeting and URLs
        assertFalse(tx.redactedSmsForDebug.contains("Mubarek Zeru"))
        assertFalse(tx.redactedSmsForDebug.contains("apps.cbe.com.et"))
        assertTrue(tx.redactedSmsForDebug.contains("[URL]"))
    }

    @Test
    fun `rejects malformed, unrecognized, and unsuccessful CBE messages safely`() {
        val unsuccessfulCases = listOf(
            "Dear Customer Your transfer of ETB 3,000.00 from account 1********6587 to account 1********1668 (Test User) was unsuccessful due to insufficient balance.",
            "Dear Customer You have not successfully transferred ETB 500.00 from account 1********6587. Transaction failed.",
            "Dear Customer A debit transaction of ETB 50.00 on your account 1********6587 failed due to insufficient balance.",
            "Dear Customer, your transfer of ETB 1,200.00 was declined. Ref FT26342FAIL1."
        )
        for (msg in unsuccessfulCases) {
            val res = CbeSmsParser.parse("CBE", msg)
            assertTrue("Expected FailedTransaction for: $msg, got $res", res is ParsedSmsResult.FailedTransaction)
        }

        val malformedOrNonTxCases = listOf(
            "",
            "   \n  ",
            "Hello, please call me back at 5pm",
            "Dear Customer You have successfully transferred from account 1********6587 to account 1********1668 (No Amount).",
            "Dear Customer A debit transaction has occurred on your account 1********6587.",
            "Dear Customer Your current balance is ETB 2,500.00. Thanks for Banking with CBE.",
            "Dear Customer Your CBE OTP verification code is 619204. Do not share with anyone.",
            "Dear Customer You have successfully transferred ETB 0.00 from account 1********6587 to account 1********1668 (Zero)."
        )
        for (msg in malformedOrNonTxCases) {
            val res = CbeSmsParser.parse("CBE", msg)
            assertTrue("Expected Unrecognized for: $msg, got $res", res is ParsedSmsResult.Unrecognized)
        }
    }

    @Test
    fun `computes identical duplicate hash regardless of extra whitespace, line breaks, or appended URLs`() {
        val compact = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."
        val formattedWithUrl = "Dear Mubarek Zeru\n  You have received   ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed)\nto your account 1********6587. Your current balance is ETB 3,795.70.\nhttps://feedback.cbe.com.et/rate\nThanks for Banking with CBE."

        val hash1 = CbeSmsParser.computeSmsHash("CBE", compact)
        val hash2 = CbeSmsParser.computeSmsHash("cbe", formattedWithUrl)
        assertEquals(hash1, hash2)
    }

    @Test
    fun `parses English available and remaining balance variants with exact decimal precision`() {
        val availSms = "Dear Mubarek Zeru You have successfully transferred ETB 500.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Available balance: ETB 296.70. Thanks for Banking with CBE."
        val res1 = CbeSmsParser.parse("CBE", availSms)
        assertTrue("Expected Success, got $res1", res1 is ParsedSmsResult.Success)
        val tx1 = (res1 as ParsedSmsResult.Success).transaction
        assertEquals(500.00, tx1.amount, 0.001)
        assertEquals(296.70, tx1.currentBalance ?: -1.0, 0.001)

        val remSms = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Remaining balance is ETB 3,795.70. Thanks for Banking with CBE."
        val res2 = CbeSmsParser.parse("CBE", remSms)
        assertTrue("Expected Success, got $res2", res2 is ParsedSmsResult.Success)
        val tx2 = (res2 as ParsedSmsResult.Success).transaction
        assertEquals(2200.00, tx2.amount, 0.001)
        assertEquals(3795.70, tx2.currentBalance ?: -1.0, 0.001)
    }

    @Test
    fun `parses Amharic CBE incoming and outgoing SMS balances accurately`() {
        val amharicOutgoing = "ውድ ደንበኛችን ከሂሳብ ቁጥር 1********6587 ብር 3,000.00 ወደ 1********1668 ተላልፏል። አሁን ያለዎት ቀሪ ሂሳብዎ ብር 296.70 ነው። CBE"
        val resOut = CbeSmsParser.parse("CBE", amharicOutgoing)
        assertTrue("Expected Success for Amharic outgoing SMS, got $resOut", resOut is ParsedSmsResult.Success)
        val txOut = (resOut as ParsedSmsResult.Success).transaction
        assertEquals(TransactionType.EXPENSE, txOut.transactionType)
        assertEquals(3000.00, txOut.amount, 0.001)
        assertEquals(296.70, txOut.currentBalance ?: -1.0, 0.001)

        val amharicIncoming = "ውድ ደንበኛችን ወደ ሂሳብ ቁጥር 1********6587 ብር 2,200.00 ገቢ ሆኗል። ቀሪ ሂሳብ 3,795.70 ብር። CBE"
        val resIn = CbeSmsParser.parse("CBE", amharicIncoming)
        assertTrue("Expected Success for Amharic incoming SMS, got $resIn", resIn is ParsedSmsResult.Success)
        val txIn = (resIn as ParsedSmsResult.Success).transaction
        assertEquals(TransactionType.INCOME, txIn.transactionType)
        assertEquals(2200.00, txIn.amount, 0.001)
        assertEquals(3795.70, txIn.currentBalance ?: -1.0, 0.001)
    }

    @Test
    fun `sms without explicit balance leaves accountBalanceAfter null and never treats transaction amount as balance`() {
        val noBalanceSms = "Dear Mubarek Zeru You have successfully transferred ETB 500.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Thanks for Banking with CBE."
        val res = CbeSmsParser.parse("CBE", noBalanceSms)
        assertTrue("Expected Success, got $res", res is ParsedSmsResult.Success)
        val tx = (res as ParsedSmsResult.Success).transaction
        assertEquals(500.00, tx.amount, 0.001)
        assertNull("Transaction amount must never be treated as account balance", tx.accountBalanceAfter)
        assertNull("currentBalance must be null when SMS omits balance", tx.currentBalance)
    }

    @Test
    fun `same-day date-only text in SMS preserves exact SMS receive timestamp ordering`() {
        val t1 = 1_765_000_100_000L // e.g. same calendar day, earlier minute
        val t2 = t1 + 60_000L       // 1 minute later on the exact same calendar day
        val sdf = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US)
        val dateStr = sdf.format(java.util.Date(t1))

        val sms1 = "Dear Customer You have received ETB 2,200.00 on $dateStr from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."
        val sms2 = "Dear Customer You have successfully transferred ETB 3,000.00 on $dateStr from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Your current balance is ETB 266.70. Thanks for Banking with CBE."

        val parsed1 = (CbeSmsParser.parse("CBE", sms1, receivedTimestampMillis = t1) as ParsedSmsResult.Success).transaction
        val parsed2 = (CbeSmsParser.parse("CBE", sms2, receivedTimestampMillis = t2) as ParsedSmsResult.Success).transaction

        assertEquals(t1, parsed1.timestampMillis)
        assertEquals(t2, parsed2.timestampMillis)
        assertTrue("Newer same-day SMS must retain strictly greater timestamp", parsed2.timestampMillis > parsed1.timestampMillis)
    }
}

