package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AccountStatus
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.repository.FinanceRepository
import com.example.domain.PortfolioCalculator
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import com.example.sms.SmsInstitutionDetector
import com.example.sms.SmsProcessingOutcome
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmsInstitutionDiscoveryRobolectricTest {

    data class FakeSmsRow(val address: String, val body: String, val date: Long)

    class FakeSmsInboxProvider : ContentProvider() {
        companion object {
            val messages = mutableListOf<FakeSmsRow>()
            var lastSelection: String? = null
            var lastSelectionArgs: Array<String>? = null
            var queryCount = 0
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            queryCount++
            lastSelection = selection
            lastSelectionArgs = selectionArgs?.map { it }?.toTypedArray()

            val minDate = if (selection?.contains("${Telephony.Sms.DATE} > ?") == true && !selectionArgs.isNullOrEmpty()) {
                selectionArgs[0].toLongOrNull() ?: 0L
            } else {
                0L
            }
            val cursor = MatrixCursor(arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE))
            messages
                .filter { it.date > minDate }
                .sortedByDescending { it.date }
                .forEach { msg ->
                    cursor.addRow(arrayOf<Any>(msg.address, msg.body, msg.date))
                }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var processor: CbeSmsProcessor

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        FakeSmsInboxProvider.messages.clear()
        FakeSmsInboxProvider.lastSelection = null
        FakeSmsInboxProvider.lastSelectionArgs = null
        FakeSmsInboxProvider.queryCount = 0

        Robolectric.buildContentProvider(FakeSmsInboxProvider::class.java)
            .create("sms")
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        db = AppDatabase.createInMemory(context)
        repo = FinanceRepository(db)
        processor = CbeSmsProcessor(context, repo, ExpenseNotificationManager(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `discovers only institutions present in device SMS, rejects personal messages and OTPs, and never invents balances`() = runTest {
        repo.ensureDefaultsSeeded()
        val baseTs = 1_765_000_000_000L

        FakeSmsInboxProvider.messages.addAll(
            listOf(
                // 1. CBE real outgoing SMS with explicit balance
                FakeSmsRow(
                    address = "CBE",
                    body = "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE.",
                    date = baseTs + 10_000L
                ),
                // 2. Telebirr incoming SMS with explicit balance
                FakeSmsRow(
                    address = "127",
                    body = "Dear customer, You have received ETB 2,500.00 from Dawit Bekele (251911223344) on 12/04/2026 10:15:00. Your transaction number is BL84X92K10. Your current E-Money Account balance is ETB 3,750.50. Thank you for using telebirr.",
                    date = baseTs + 20_000L
                ),
                // 3. Dashen Bank debit SMS with explicit balance
                FakeSmsRow(
                    address = "DashenBank",
                    body = "Dashen Bank: Your account 5012****4411 has been debited with ETB 1,200.00 to Kaldis Coffee. Current balance is ETB 18,900.50. Ref: DB99887766.",
                    date = baseTs + 30_000L
                ),
                // 4. Wegagen Bank credit SMS (discovered dynamically beyond the 7 dedicated parsers!)
                FakeSmsRow(
                    address = "Wegagen",
                    body = "Dear Customer, Your Wegagen Bank account 0411****2233 has been credited with ETB 7,500.00 from Abebe Kebede. Available balance is ETB 14,200.00. Ref: WG11223344.",
                    date = baseTs + 40_000L
                ),
                // 5. Hibret Bank Amharic SMS WITHOUT explicit balance -> must show Balance unavailable (null, NOT 0!)
                FakeSmsRow(
                    address = "Hibret",
                    body = "ህብረት ባንክ፡ ብር 1,500.00 ተቀብለዋል። Ref: HB55667788",
                    date = baseTs + 50_000L
                ),
                // NOISE 1: Personal phone asking for Telebirr transfer -> MUST BE IGNORED
                FakeSmsRow(
                    address = "0911223344",
                    body = "Hey bro please send me ETB 500 on Telebirr when you can",
                    date = baseTs + 60_000L
                ),
                // NOISE 2: Personal phone mentioning Dashen Bank location -> MUST BE IGNORED
                FakeSmsRow(
                    address = "+251922334455",
                    body = "Meet me near Dashen Bank Bole branch at 3pm",
                    date = baseTs + 70_000L
                ),
                // NOISE 3: Awash Bank OTP only (no transaction) -> MUST NOT create an Awash account
                FakeSmsRow(
                    address = "AwashBank",
                    body = "Awash Bank: Your OTP verification code is 492018. Do not share with anyone.",
                    date = baseTs + 80_000L
                )
            )
        )

        val summary = processor.scanSmsInbox(forceFullScan = true)
        assertTrue(summary.permissionGranted)
        assertFalse(summary.incremental)
        assertEquals(5, summary.importedCount)
        assertEquals(5, summary.discoveredInstitutions.size)

        val accounts = repo.getAllAccountsOnce()
        val instIds = accounts.map { it.institutionId }.toSet()
        // ONLY the 5 real transactional institutions exist — NOT Awash (OTP) and NOT the other 39 banks!
        assertEquals(setOf("cbe", "telebirr", "dashen", "wegagen", "hibret"), instIds)

        // Verify exact balances for accounts with explicit balances
        assertEquals(266.70, accounts.first { it.institutionId == "cbe" }.currentBalance ?: -1.0, 0.001)
        assertEquals(3750.50, accounts.first { it.institutionId == "telebirr" }.currentBalance ?: -1.0, 0.001)
        assertEquals(18900.50, accounts.first { it.institutionId == "dashen" }.currentBalance ?: -1.0, 0.001)
        assertEquals(14200.00, accounts.first { it.institutionId == "wegagen" }.currentBalance ?: -1.0, 0.001)

        // Hibret Bank had NO balance in SMS -> currentBalance MUST be null (Balance unavailable), NOT 0.0!
        val hibret = accounts.first { it.institutionId == "hibret" }
        assertNull("Must not invent a zero or fake balance", hibret.currentBalance)
        assertEquals(BalanceSource.UNKNOWN, hibret.balanceSource)
        assertEquals(baseTs + 50_000L, hibret.lastSyncedAt)

        // Consolidated ETB total sums ONLY the 4 accounts with verified balances (266.70 + 3750.50 + 18900.50 + 14200.00 = 37117.70)
        val portfolio = PortfolioCalculator.calculate(accounts, repo.getAllTransactionsOnce(), repo.getPreferencesOnce())
        assertEquals(37_117.70, portfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)

        // Re-scanning does NOT create duplicate accounts or duplicate transactions
        val rescan = processor.scanSmsInbox(forceFullScan = true)
        assertEquals(0, rescan.importedCount)
        assertEquals(5, rescan.duplicateCount)
        assertTrue(rescan.discoveredInstitutions.isEmpty())
        assertEquals(5, repo.getAllAccountsOnce().size)
        assertEquals(5, repo.getAllTransactionsOnce().size)
    }

    @Test
    fun `incremental scan uses date watermark and avoids rescanning old inbox messages while discovering newly arrived institutions`() = runTest {
        repo.ensureDefaultsSeeded()
        val oldTs = 1_765_000_000_000L
        FakeSmsInboxProvider.messages.add(
            FakeSmsRow(
                address = "CBE",
                body = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE.",
                date = oldTs
            )
        )

        // Initial scan
        val initial = processor.scanSmsInbox(forceFullScan = false)
        assertFalse(initial.incremental)
        assertEquals(1, initial.importedCount)
        assertEquals(setOf("cbe"), repo.getAllAccountsOnce().map { it.institutionId }.toSet())

        // Subsequent automatic incremental scan with NO new SMS -> must pass date > ? watermark and inspect 0 old messages
        val quietIncremental = processor.scanSmsInbox(forceFullScan = false)
        assertTrue(quietIncremental.incremental)
        assertTrue(FakeSmsInboxProvider.lastSelection?.contains("${Telephony.Sms.DATE} > ?") == true)
        assertEquals(0, quietIncremental.scannedCount)
        assertEquals(0, quietIncremental.importedCount)

        // Now a brand-new Bank of Abyssinia SMS arrives later
        val newerTs = System.currentTimeMillis() + 120_000L
        FakeSmsInboxProvider.messages.add(
            FakeSmsRow(
                address = "Abyssinia",
                body = "Bank of Abyssinia: Account 1099****3322 credited with ETB 4,500.00 from Yohannes Tesfaye. Available balance: ETB 11,450.00. Ref: BOA99112233.",
                date = newerTs
            )
        )

        val discoveryScan = processor.scanSmsInbox(forceFullScan = false)
        assertTrue(discoveryScan.incremental)
        assertEquals(1, discoveryScan.importedCount)
        assertEquals(listOf("Bank of Abyssinia"), discoveryScan.discoveredInstitutions)
        assertEquals(setOf("cbe", "boa"), repo.getAllAccountsOnce().map { it.institutionId }.toSet())
    }

    @Test
    fun `future incoming SMS automatically adds newly discovered institution, updates total balance, and skips duplicates`() = runTest {
        repo.ensureDefaultsSeeded()

        val cbeOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 1,000.00. Thanks for Banking with CBE.",
            receivedTimestampMillis = 1_765_100_000_000L,
            requireCbeSender = true
        )
        assertTrue(cbeOutcome is SmsProcessingOutcome.Recorded)
        assertEquals(1, repo.getAllAccountsOnce().size)

        // Future incoming M-PESA Ethiopia SMS arrives -> automatically adds M-PESA and refreshes total balance
        val mpesaSms =
            "RKL89X99ZZ Confirmed. You have received ETB 800.00 from Yonatan Kebede 251711223344 on 12/04/26. New M-PESA balance is ETB 2,500.00."
        val mpesaOutcome = processor.processIncomingSms(
            sender = "M-PESA",
            body = mpesaSms,
            receivedTimestampMillis = 1_765_200_000_000L,
            requireCbeSender = true
        )
        assertTrue(mpesaOutcome is SmsProcessingOutcome.Recorded)

        val accounts = repo.getAllAccountsOnce()
        assertEquals(setOf("cbe", "mpesa"), accounts.map { it.institutionId }.toSet())

        val portfolio = PortfolioCalculator.calculate(accounts, repo.getAllTransactionsOnce(), repo.getPreferencesOnce())
        assertEquals(3_500.00, portfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)

        // Duplicate delivery of same M-PESA SMS is cleanly skipped
        val dup = processor.processIncomingSms("M-PESA", mpesaSms, 1_765_205_000_000L, requireCbeSender = true)
        assertTrue(dup is SmsProcessingOutcome.DuplicateSkipped)
        assertEquals(2, repo.getAllAccountsOnce().size)
        assertEquals(2, repo.getAllTransactionsOnce().size)
    }

    @Test
    fun `user can manually hide and restore a discovered institution without losing transaction history`() = runTest {
        repo.ensureDefaultsSeeded()
        processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE.",
            receivedTimestampMillis = 1_765_100_000_000L,
            requireCbeSender = true
        )
        processor.processIncomingSms(
            sender = "127",
            body = "Dear customer, You have received ETB 1,000.00 from Hanna Tesfaye. Transaction number: TB11112222. Your current E-Money Account balance is ETB 1,250.00. telebirr",
            receivedTimestampMillis = 1_765_200_000_000L,
            requireCbeSender = true
        )

        val telebirr = repo.getAllAccountsOnce().first { it.institutionId == "telebirr" }
        // Hide Telebirr
        repo.setAccountStatus(telebirr.id, AccountStatus.HIDDEN)
        val hiddenPortfolio = PortfolioCalculator.calculate(repo.getAllAccountsOnce(), repo.getAllTransactionsOnce(), repo.getPreferencesOnce())
        assertEquals(1, hiddenPortfolio.activeAccounts.size)
        assertEquals(3_795.70, hiddenPortfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)
        assertEquals(2, repo.getAllTransactionsOnce().size)

        // Restore Telebirr
        repo.setAccountStatus(telebirr.id, AccountStatus.ACTIVE)
        val restoredPortfolio = PortfolioCalculator.calculate(repo.getAllAccountsOnce(), repo.getAllTransactionsOnce(), repo.getPreferencesOnce())
        assertEquals(2, restoredPortfolio.activeAccounts.size)
        assertEquals(5_045.70, restoredPortfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)
    }

    @Test
    fun `rejects personal phone numbers and casual bank mentions without creating false discoveries`() {
        assertFalse(SmsInstitutionDetector.isLikelyFinancialTransactionSms("0911223344", "Please send me 500 birr on Telebirr"))
        assertFalse(SmsInstitutionDetector.isLikelyFinancialTransactionSms("+251911223344", "I transferred 1000 ETB to your CBE account"))
        assertFalse(SmsInstitutionDetector.isLikelyFinancialTransactionSms("DashenBank", "Your Dashen Bank OTP verification code is 123456. Do not share."))
        assertFalse(SmsInstitutionDetector.isLikelyFinancialTransactionSms("Telebirr", "Welcome to Telebirr! Enjoy fast mobile payments across Ethiopia."))
        assertTrue(SmsInstitutionDetector.isLikelyFinancialTransactionSms("Wegagen", "Dear Customer, Your Wegagen Bank account 0411****2233 has been debited with ETB 500.00. Available balance is ETB 9,000.00."))
    }

    @Test
    fun `gracefully handles missing READ_SMS permission without crashing or creating fake accounts`() = runTest {
        repo.ensureDefaultsSeeded()
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)

        val summary = processor.scanSmsInbox(forceFullScan = true)
        assertFalse(summary.permissionGranted)
        assertEquals(0, summary.scannedCount)
        assertEquals(0, repo.getAllAccountsOnce().size)
    }
}
