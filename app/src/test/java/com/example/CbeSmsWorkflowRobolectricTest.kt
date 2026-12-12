package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportType
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionSubtype
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.excel.XlsxWorkbookWriter
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import com.example.sms.SmsProcessingOutcome
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CbeSmsWorkflowRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var notificationManager: ExpenseNotificationManager
    private lateinit var processor: CbeSmsProcessor
    private lateinit var systemNotificationManager: NotificationManager

    private val testCase1OutgoingSms =
        "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE."

    private val testCase2IncomingSms =
        "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."

    private val testCase3DebitSms =
        "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 56.70. Thanks for Banking with CBE."

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context = app
        db = AppDatabase.createInMemory(context)
        repo = FinanceRepository(db)
        notificationManager = ExpenseNotificationManager(context)
        processor = CbeSmsProcessor(context, repo, notificationManager)
        systemNotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        systemNotificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `format 1 outgoing CBE SMS saves transaction, triggers expense reason notification, assigns category, and remembers reason`() = runTest {
        repo.ensureDefaultsSeeded()

        val outcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase1OutgoingSms,
            receivedTimestampMillis = 1_765_000_000_000L,
            showNotificationForOutgoing = true
        )

        assertTrue("Expected Recorded but got $outcome", outcome is SmsProcessingOutcome.Recorded)
        val saved = (outcome as SmsProcessingOutcome.Recorded).transaction

        assertEquals(TransactionType.EXPENSE, saved.type)
        assertEquals(TransactionSubtype.TRANSFER, saved.transactionSubtype)
        assertEquals(TransactionStatus.PENDING_REASON, saved.status)
        assertEquals(3000.00, saved.amount, 0.001)
        assertEquals(3000.00, saved.baseAmount, 0.001)
        assertEquals(3000.00, saved.totalAmount, 0.001)
        assertEquals(0.00, saved.serviceCharge, 0.001)
        assertEquals(0.00, saved.vatAmount, 0.001)
        assertEquals(0.00, saved.disasterRecoveryCharge, 0.001)
        assertEquals("Medina Humed Mohammed", saved.counterpartyName)
        assertEquals("1********6587", saved.sourceAccount)
        assertEquals("1********1668", saved.destinationAccount)
        assertEquals(266.70, saved.accountBalanceAfter ?: -1.0, 0.001)
        assertEquals("CBE", saved.bankName)

        // Verify outgoing expense reason notification was posted with recipient name and total amount
        val posted = Shadows.shadowOf(systemNotificationManager).allNotifications
        assertEquals(1, posted.size)
        val extras = posted.first().extras
        val notifTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val notifText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val notifBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        assertTrue("Title should include 3,000.00: $notifTitle", notifTitle.contains("3,000.00"))
        assertTrue(
            "Body should include recipient name: $notifText | $notifBigText",
            notifText.contains("Medina Humed Mohammed") || notifBigText.contains("Medina Humed Mohammed")
        )

        // User selects expense category & confirms reason
        val groceryCat = repo.getAllExpenseCategoriesOnce().first { it.name == "ለመዲ የአስቤዛ" }
        repo.confirmExpenseReason(
            transactionId = saved.id,
            categoryId = groceryCat.id,
            subcategoryId = null,
            reasonText = "ለመዲ የአስቤዛ"
        )

        val updated = repo.getTransactionById(saved.id)!!
        assertEquals(TransactionStatus.CONFIRMED, updated.status)
        assertEquals(groceryCat.id, updated.categoryId)
        assertEquals("ለመዲ የአስቤዛ", updated.categoryNameSnapshot)

        // Verify Smart Reason Memory remembers confirmed reason for future transfers to same recipient
        val suggestions = repo.getSuggestedReasonsForRecipient("Medina Humed Mohammed")
        assertEquals(1, suggestions.size)
        assertEquals("ለመዲ የአስቤዛ", suggestions.first().categoryName)

        // Subsequent outgoing transfer to same recipient should include remembered suggestion in notification
        systemNotificationManager.cancelAll()
        val followUpSms =
            "Dear Mubarek Zeru You have successfully transferred ETB 1,500.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 1,500.00. Your current balance is ETB 1,200.00. Thanks for Banking with CBE."
        val secondOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = followUpSms,
            receivedTimestampMillis = 1_765_005_000_000L,
            showNotificationForOutgoing = true
        )
        assertTrue(secondOutcome is SmsProcessingOutcome.Recorded)
        val secondNotif = Shadows.shadowOf(systemNotificationManager).allNotifications.single()
        val secondBigText = secondNotif.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        assertTrue("Second notification should suggest remembered reason: $secondBigText", secondBigText.contains("ለመዲ የአስቤዛ"))
    }

    @Test
    fun `format 2 incoming CBE SMS saves cleanly, queues for incoming reason with distinguishable notification, and preserves details when categorized`() = runTest {
        repo.ensureDefaultsSeeded()

        val outcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase2IncomingSms,
            receivedTimestampMillis = 1_765_010_000_000L,
            showNotificationForOutgoing = true
        )

        assertTrue("Expected Recorded but got $outcome", outcome is SmsProcessingOutcome.Recorded)
        val saved = (outcome as SmsProcessingOutcome.Recorded).transaction

        assertEquals(TransactionType.INCOME, saved.type)
        assertEquals(TransactionSubtype.TRANSFER, saved.transactionSubtype)
        assertEquals(TransactionStatus.PENDING_REASON, saved.status)
        assertEquals(2200.00, saved.amount, 0.001)
        assertEquals(2200.00, saved.totalAmount, 0.001)
        assertEquals("Mohamed Awol Ahmed", saved.counterpartyName)
        assertEquals("1********1937", saved.sourceAccount)
        assertEquals("1********6587", saved.destinationAccount)
        assertEquals(3795.70, saved.accountBalanceAfter ?: -1.0, 0.001)
        assertEquals("CBE", saved.bankName)
        assertNull(saved.categoryId)

        // Incoming transaction triggers a clearly distinguishable INCOMING reason notification (not outgoing)
        val posted = Shadows.shadowOf(systemNotificationManager).allNotifications
        assertEquals(1, posted.size)
        val extras = posted.first().extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("Title should clearly identify Incoming transaction: $title", title.contains("Incoming") && title.contains("2,200.00"))
        assertTrue("Title must not say Outgoing: $title", !title.contains("Outgoing"))
        assertTrue("Body should display sender name: $body", body.contains("Mohamed Awol Ahmed"))

        // User confirms an income category later while preserving sender name and details
        val rentIncomeCat = repo.getAllIncomeCategoriesOnce().first { it.name == "የቤት ኪራይ" }
        repo.confirmTransactionReason(
            transactionId = saved.id,
            categoryId = rentIncomeCat.id,
            subcategoryId = null,
            reasonText = "Monthly house rent",
            notes = ""
        )
        val updated = repo.getTransactionById(saved.id)!!
        assertEquals(TransactionStatus.CONFIRMED, updated.status)
        assertEquals(rentIncomeCat.id, updated.categoryId)
        assertEquals("የቤት ኪራይ", updated.categoryNameSnapshot)
        assertEquals("Monthly house rent", updated.reasonText)
        assertEquals("Mohamed Awol Ahmed", updated.counterpartyName)
        assertEquals("1********1937", updated.sourceAccount)
        assertEquals("1********6587", updated.destinationAccount)
        assertEquals(3795.70, updated.accountBalanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun `format 3 debit CBE SMS saves without fabricated recipient, displays CBE Debit Transaction, triggers 50 ETB notification, and supports optional manual merchant`() = runTest {
        repo.ensureDefaultsSeeded()

        val outcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase3DebitSms,
            receivedTimestampMillis = 1_765_015_000_000L,
            showNotificationForOutgoing = true
        )

        assertTrue("Expected Recorded but got $outcome", outcome is SmsProcessingOutcome.Recorded)
        val saved = (outcome as SmsProcessingOutcome.Recorded).transaction

        assertEquals(TransactionType.EXPENSE, saved.type)
        assertEquals(TransactionSubtype.DEBIT, saved.transactionSubtype)
        assertEquals(TransactionStatus.PENDING_REASON, saved.status)
        assertEquals(50.00, saved.amount, 0.001)
        assertEquals(50.00, saved.baseAmount, 0.001)
        assertEquals(50.00, saved.totalAmount, 0.001)
        assertEquals(0.00, saved.serviceCharge, 0.001)
        assertEquals(0.00, saved.vatAmount, 0.001)
        assertEquals(0.00, saved.disasterRecoveryCharge, 0.001)
        assertEquals("1********6587", saved.sourceAccount)
        assertEquals("", saved.destinationAccount)
        assertEquals(56.70, saved.accountBalanceAfter ?: -1.0, 0.001)
        assertEquals("CBE", saved.bankName)

        // No fabricated recipient name stored; displays as "CBE Debit Transaction"
        assertEquals("", saved.counterpartyName)
        assertEquals("CBE Debit Transaction", saved.displayCounterpartyName)

        // Verify expense reason notification triggered immediately showing 50.00 ETB and CBE Debit Transaction
        val posted = Shadows.shadowOf(systemNotificationManager).allNotifications
        assertEquals(1, posted.size)
        val extras = posted.first().extras
        val notifTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val notifText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val notifBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        assertTrue("Title should include 50.00 ETB: $notifTitle", notifTitle.contains("50.00 ETB"))
        assertTrue(
            "Body should display CBE Debit Transaction: $notifText | $notifBigText",
            notifText.contains("CBE Debit Transaction") && notifBigText.contains("CBE Debit Transaction")
        )

        // Confirm category & reason with optional manual merchant entry
        val voiceCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የ ቮይስ" }
        repo.confirmExpenseReason(
            transactionId = saved.id,
            categoryId = voiceCat.id,
            subcategoryId = null,
            reasonText = "Airtime purchase",
            manualRecipient = "Ethio Telecom"
        )

        val updated = repo.getTransactionById(saved.id)!!
        assertEquals(TransactionStatus.CONFIRMED, updated.status)
        assertEquals(voiceCat.id, updated.categoryId)
        assertEquals("የ ቮይስ", updated.categoryNameSnapshot)
        assertEquals("Airtime purchase", updated.reasonText)
        assertEquals("Ethio Telecom", updated.counterpartyName)
        assertEquals("Ethio Telecom", updated.displayCounterpartyName)

        // Reason memory remembers confirmed category & reason for the manually entered merchant
        val merchantSuggestions = repo.getSuggestedReasonsForRecipient("Ethio Telecom")
        assertEquals(1, merchantSuggestions.size)
        assertEquals("የ ቮይስ", merchantSuggestions.first().categoryName)
        assertEquals("Airtime purchase", merchantSuggestions.first().reasonText)

        // Also test confirming a second debit transaction WITHOUT entering a manual merchant
        val secondDebitSms =
            "Dear Mubarek Zeru A debit transaction of ETB 75.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 75.00. Your current balance is ETB 120.00. Thanks for Banking with CBE."
        val secondDebit = (processor.processIncomingSms("CBE", secondDebitSms, 1_765_018_000_000L) as SmsProcessingOutcome.Recorded).transaction
        val internetCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የኢንተርኔት" }
        repo.confirmExpenseReason(
            transactionId = secondDebit.id,
            categoryId = internetCat.id,
            subcategoryId = null,
            reasonText = "Mobile data package",
            manualRecipient = null
        )
        val secondUpdated = repo.getTransactionById(secondDebit.id)!!
        assertEquals("", secondUpdated.counterpartyName) // Still no fabricated recipient
        assertEquals("CBE Debit Transaction", secondUpdated.displayCounterpartyName)
        assertEquals("የኢንተርኔት", secondUpdated.categoryNameSnapshot)
        val debitSuggestions = repo.getSuggestedReasonsForRecipient("CBE Debit Transaction")
        assertEquals(1, debitSuggestions.size)
        assertEquals("የኢንተርኔት", debitSuggestions.first().categoryName)
    }

    @Test
    fun `prevents duplicate transactions across all three real CBE SMS formats and rejects failed or malformed SMS`() = runTest {
        repo.ensureDefaultsSeeded()

        // All 3 real formats succeed once without confusing one another
        val out1 = processor.processIncomingSms("CBE", testCase1OutgoingSms, 1_765_020_000_000L)
        val inc2 = processor.processIncomingSms("CBE", testCase2IncomingSms, 1_765_020_010_000L)
        val deb3 = processor.processIncomingSms("CBE", testCase3DebitSms, 1_765_020_020_000L)
        assertTrue(out1 is SmsProcessingOutcome.Recorded)
        assertTrue(inc2 is SmsProcessingOutcome.Recorded)
        assertTrue(deb3 is SmsProcessingOutcome.Recorded)

        // Exact duplicates and whitespace/line-break variants for all 3 formats must be skipped
        val dupOutgoing = processor.processIncomingSms(
            sender = "CBE",
            body = testCase1OutgoingSms.replace(". ", ".\n  "),
            receivedTimestampMillis = 1_765_025_000_000L
        )
        assertTrue("Expected DuplicateSkipped, got $dupOutgoing", dupOutgoing is SmsProcessingOutcome.DuplicateSkipped)

        val dupIncoming = processor.processIncomingSms(
            sender = "CBE",
            body = testCase2IncomingSms.replace(" ", "   "),
            receivedTimestampMillis = 1_765_026_000_000L
        )
        assertTrue("Expected DuplicateSkipped, got $dupIncoming", dupIncoming is SmsProcessingOutcome.DuplicateSkipped)

        val dupDebit = processor.processIncomingSms(
            sender = "CBE",
            body = testCase3DebitSms.replace(". ", ".\n"),
            receivedTimestampMillis = 1_765_027_000_000L
        )
        assertTrue("Expected DuplicateSkipped, got $dupDebit", dupDebit is SmsProcessingOutcome.DuplicateSkipped)

        // Failed & malformed messages must never create rows
        val failedOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru Your transfer of ETB 3,000.00 to account 1********1668 (Medina Humed Mohammed) was unsuccessful due to insufficient balance."
        )
        assertTrue(failedOutcome is SmsProcessingOutcome.FailedIgnored)

        val malformedOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru Thank you for using CBE mobile banking."
        )
        assertTrue(malformedOutcome is SmsProcessingOutcome.Unrecognized)

        // Total stored rows must still be strictly 3 (Format 1, Format 2, Format 3)
        assertEquals(3, repo.getAllTransactionsOnce().size)
    }

    @Test
    fun `authoritative balance comes strictly from newest CBE SMS, never income minus expenses, and matches Excel export`() = runTest {
        repo.ensureDefaultsSeeded()

        // Incoming 2,200.00 ETB -> reported CBE balance 3,795.70
        val incOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase2IncomingSms,
            receivedTimestampMillis = 1_765_100_000_000L
        )
        assertTrue(incOutcome is SmsProcessingOutcome.Recorded)
        assertEquals(3795.70, repo.getPreferencesOnce().latestCbeBalance ?: -1.0, 0.001)

        // Outgoing 3,000.00 ETB -> reported CBE balance 266.70
        val outOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase1OutgoingSms,
            receivedTimestampMillis = 1_765_200_000_000L
        )
        assertTrue(outOutcome is SmsProcessingOutcome.Recorded)

        // Add large manual income (5,000 ETB) — must NEVER alter authoritative CBE balance
        repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 5000.00,
            counterpartyName = "Cash Deposit",
            timestampMillis = 1_765_300_000_000L,
            source = TransactionSource.MANUAL,
            status = TransactionStatus.CONFIRMED
        )

        val prefs = repo.getPreferencesOnce()
        val allTx = repo.getAllTransactionsOnce()
        // Income - Expenses = 7200 - 3000 = 4200, but authoritative CBE balance MUST remain 266.70
        assertEquals(266.70, prefs.latestCbeBalance ?: -1.0, 0.001)
        assertEquals(266.70, FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx) ?: -1.0, 0.001)
        assertEquals(3, allTx.size)

        // Excel report Financial Summary must export the exact same authoritative CBE balance (266.70)
        val baos = ByteArrayOutputStream()
        XlsxWorkbookWriter.writeReport(
            outputStream = baos,
            reportType = ReportType.COMPLETE,
            calendarSystem = CalendarSystem.GREGORIAN,
            periodLabel = "All Time",
            openingTrackedBalance = prefs.openingTrackedBalance,
            transactions = allTx,
            tenants = emptyList(),
            rentalPayments = emptyList(),
            latestCbeBalance = FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx)
        )
        var summaryXml = ""
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "xl/worksheets/sheet4.xml") {
                    summaryXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue("Excel summary should include Current CBE Account Balance", summaryXml.contains("Current CBE Account Balance"))
        assertTrue("Excel summary should contain exact balance 266.70", summaryXml.contains("<v>266.70</v>"))
    }

    @Test
    fun `older SMS arriving out of chronological order never overwrites newer CBE balance`() = runTest {
        repo.ensureDefaultsSeeded()

        // Newer SMS arrives FIRST (t = 2000, balance = 266.70)
        val newerOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase1OutgoingSms,
            receivedTimestampMillis = 1_765_200_000_000L
        )
        assertTrue(newerOutcome is SmsProcessingOutcome.Recorded)
        assertEquals(266.70, repo.getPreferencesOnce().latestCbeBalance ?: -1.0, 0.001)

        // Older SMS arrives SECOND (t = 1000, balance = 3,795.70)
        val olderOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = testCase2IncomingSms,
            receivedTimestampMillis = 1_765_100_000_000L
        )
        assertTrue(olderOutcome is SmsProcessingOutcome.Recorded)

        // Both historical transactions are saved, and authoritative balance MUST stay 266.70
        val allTx = repo.getAllTransactionsOnce()
        val prefs = repo.getPreferencesOnce()
        assertEquals(2, allTx.size)
        assertEquals(266.70, prefs.latestCbeBalance ?: -1.0, 0.001)
        assertEquals(1_765_200_000_000L, prefs.latestCbeBalanceTimestamp)
        assertEquals(266.70, FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx) ?: -1.0, 0.001)
    }

    @Test
    fun `duplicate SMS does not change authoritative balance or create duplicate rows`() = runTest {
        repo.ensureDefaultsSeeded()

        processor.processIncomingSms("CBE", testCase1OutgoingSms, 1_765_100_000_000L)
        processor.processIncomingSms("CBE", testCase2IncomingSms, 1_765_200_000_000L)
        assertEquals(3795.70, repo.getPreferencesOnce().latestCbeBalance ?: -1.0, 0.001)

        // Re-deliver the older outgoing SMS with a newer delivery timestamp — duplicate detection must skip it
        val dup = processor.processIncomingSms(
            sender = "CBE",
            body = testCase1OutgoingSms.replace(". ", ".\n"),
            receivedTimestampMillis = 1_765_300_000_000L
        )
        assertTrue("Expected DuplicateSkipped, got $dup", dup is SmsProcessingOutcome.DuplicateSkipped)

        val prefs = repo.getPreferencesOnce()
        val allTx = repo.getAllTransactionsOnce()
        assertEquals(2, allTx.size)
        assertEquals(3795.70, prefs.latestCbeBalance ?: -1.0, 0.001)
        assertEquals(3795.70, FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx) ?: -1.0, 0.001)
    }

    @Test
    fun `sms without explicit balance records transaction but never replaces last known balance`() = runTest {
        repo.ensureDefaultsSeeded()

        // Known balance 266.70 at t = 1000
        processor.processIncomingSms("CBE", testCase1OutgoingSms, 1_765_100_000_000L)
        assertEquals(266.70, repo.getPreferencesOnce().latestCbeBalance ?: -1.0, 0.001)

        // Newer CBE SMS at t = 2000 containing an amount (ETB 150.00) but NO balance phrase
        val noBalanceSms =
            "Dear Mubarek Zeru You have successfully transferred ETB 150.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Thanks for Banking with CBE."
        val noBalOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = noBalanceSms,
            receivedTimestampMillis = 1_765_200_000_000L
        )
        assertTrue("Expected Recorded, got $noBalOutcome", noBalOutcome is SmsProcessingOutcome.Recorded)
        val savedNoBal = (noBalOutcome as SmsProcessingOutcome.Recorded).transaction
        assertNull(savedNoBal.accountBalanceAfter)

        // Last known authoritative balance MUST remain 266.70 (never 150.00, 116.70, or null)
        val prefs = repo.getPreferencesOnce()
        val allTx = repo.getAllTransactionsOnce()
        assertEquals(2, allTx.size)
        assertEquals(266.70, prefs.latestCbeBalance ?: -1.0, 0.001)
        assertEquals(266.70, FinanceRepository.resolveAuthoritativeCbeBalance(prefs, allTx) ?: -1.0, 0.001)
    }

    @Test
    fun `database reconciliation restores and persists newest CBE balance across app restarts without altering history`() = runTest {
        repo.ensureDefaultsSeeded()

        val latestSms =
            "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 296.70. Thanks for Banking with CBE."
        processor.processIncomingSms("CBE", testCase2IncomingSms, 1_765_100_000_000L) // bal 3795.70
        processor.processIncomingSms("CBE", testCase1OutgoingSms, 1_765_200_000_000L) // bal 266.70
        processor.processIncomingSms("CBE", latestSms, 1_765_300_000_000L)            // bal 296.70

        // Simulate stale/empty preference state prior to fix
        repo.updatePreferences { it.copy(latestCbeBalance = null, latestCbeBalanceTimestamp = 0L) }
        assertNull(repo.getPreferencesOnce().latestCbeBalance)

        // Simulate fresh app restart with new repository instance calling ensureDefaultsSeeded()
        val restartedRepo = FinanceRepository(db)
        restartedRepo.ensureDefaultsSeeded()

        val restoredPrefs = restartedRepo.getPreferencesOnce()
        val allTx = restartedRepo.getAllTransactionsOnce()
        assertEquals(3, allTx.size)
        assertEquals(296.70, restoredPrefs.latestCbeBalance ?: -1.0, 0.001)
        assertEquals(1_765_300_000_000L, restoredPrefs.latestCbeBalanceTimestamp)
        assertEquals(296.70, FinanceRepository.resolveAuthoritativeCbeBalance(restoredPrefs, allTx) ?: -1.0, 0.001)
    }
}

