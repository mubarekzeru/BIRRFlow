package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AccountEntity
import com.example.data.db.AccountType
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportType
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.data.repository.SaveTransactionResult
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.excel.ExcelReportBuilder
import com.example.excel.ExportTypeFilter
import com.example.excel.XlsxWorkbookWriter
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.app.NotificationManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BirrFlowUpdateRobolectricTest {

    private lateinit var context: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var processor: CbeSmsProcessor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FinanceRepository(db)
        processor = CbeSmsProcessor(context, repo, ExpenseNotificationManager(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `individual skip and unskip preserve transaction, balance, and counters accurately`() = runTest {
        repo.ensureDefaultsSeeded()
        val foodCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የምግብ" }

        val txCategorized = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 200.0,
            counterpartyName = "Bakery",
            timestampMillis = 1_765_900_000_000L,
            categoryId = foodCat.id,
            reasonText = "Bread",
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.CONFIRMED,
            institutionId = "cbe",
            bankName = "CBE",
            accountBalanceAfter = 5_000.0
        ) as SaveTransactionResult.Inserted).transaction

        val txPending1 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 450.0,
            counterpartyName = "Grocery Store",
            timestampMillis = 1_765_900_010_000L,
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            institutionId = "cbe",
            bankName = "CBE",
            accountBalanceAfter = 4_550.0
        ) as SaveTransactionResult.Inserted).transaction

        val txPending2 = (repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 1_000.0,
            counterpartyName = "Abebe",
            timestampMillis = 1_765_900_020_000L,
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            institutionId = "telebirr",
            bankName = "Telebirr"
        ) as SaveTransactionResult.Inserted).transaction

        // Skip txPending1
        repo.skipTransactionReason(txPending1.id)

        val pendingNow = repo.getPendingReasonsOnce()
        val skippedNow = repo.getSkippedReasonsOnce()
        val allNow = repo.getAllTransactionsOnce()
        val stats = InternalTransferEngine.computeReasonStats(allNow)

        assertEquals(3, stats.totalTransactions)
        assertEquals(1, stats.categorizedTransactions)
        assertEquals(1, stats.pendingReasons)
        assertEquals(1, stats.skippedTransactions)
        assertEquals(listOf(txPending2.id), pendingNow.map { it.id })
        assertEquals(listOf(txPending1.id), skippedNow.map { it.id })
        assertTrue(allNow.any { it.id == txPending1.id && it.amount == 450.0 })
        assertEquals(4_550.0, repo.getTransactionById(txPending1.id)?.accountBalanceAfter ?: 0.0, 0.001)

        // Unskip returns it to active pending queue
        repo.unskipTransactionReason(txPending1.id)
        assertEquals(2, repo.getPendingReasonsOnce().size)
        assertEquals(0, repo.getSkippedReasonsOnce().size)

        // Answering skipped transaction directly clears skip flag & preserves categorized item
        repo.skipTransactionReason(txPending1.id)
        repo.confirmTransactionReason(
            transactionId = txPending1.id,
            categoryId = foodCat.id,
            subcategoryId = null,
            reasonText = "Weekly groceries"
        )
        val afterAnswer = InternalTransferEngine.computeReasonStats(repo.getAllTransactionsOnce())
        assertEquals(2, afterAnswer.categorizedTransactions)
        assertEquals(1, afterAnswer.pendingReasons)
        assertEquals(0, afterAnswer.skippedTransactions)
        assertNotNull(repo.getTransactionById(txCategorized.id))
    }

    @Test
    fun `pass all clears active pending queue without deleting transactions or changing balances or categorized items`() = runTest {
        repo.ensureDefaultsSeeded()
        val cbeId = repo.saveAccount(
            AccountEntity(
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                nickname = "Main",
                currentBalance = 1_234.50,
                balanceSource = BalanceSource.BANK_REPORTED,
                isPrimary = true
            )
        )
        val foodCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የምግብ" }

        val categorized = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 150.0,
            counterpartyName = "Cafe",
            timestampMillis = 1_765_910_000_000L,
            categoryId = foodCat.id,
            reasonText = "Breakfast",
            status = TransactionStatus.CONFIRMED,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE"
        ) as SaveTransactionResult.Inserted).transaction

        val p1 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 300.0,
            counterpartyName = "Shop A",
            timestampMillis = 1_765_910_010_000L,
            status = TransactionStatus.PENDING_REASON,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE"
        ) as SaveTransactionResult.Inserted).transaction

        val p2 = (repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 800.0,
            counterpartyName = "Client B",
            timestampMillis = 1_765_910_020_000L,
            status = TransactionStatus.PENDING_REASON,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE"
        ) as SaveTransactionResult.Inserted).transaction

        val clearedCount = repo.passAllPendingReasons()
        assertEquals(2, clearedCount)

        val allAfter = repo.getAllTransactionsOnce()
        val statsAfter = InternalTransferEngine.computeReasonStats(allAfter)
        assertEquals(3, allAfter.size)
        assertEquals(3, statsAfter.totalTransactions)
        assertEquals(1, statsAfter.categorizedTransactions)
        assertEquals(0, statsAfter.pendingReasons)
        assertEquals(2, statsAfter.skippedTransactions)

        // Verify amounts, dates, account balance, and categorized item untouched
        assertEquals(1_234.50, repo.getAccountById(cbeId)?.currentBalance ?: 0.0, 0.001)
        val catAfter = repo.getTransactionById(categorized.id)!!
        assertEquals(foodCat.id, catAfter.categoryId)
        assertEquals("Breakfast", catAfter.reasonText)
        assertEquals(0L, catAfter.reasonSkippedAt)

        assertEquals(300.0, repo.getTransactionById(p1.id)!!.amount, 0.001)
        assertEquals(1_765_910_010_000L, repo.getTransactionById(p1.id)!!.timestampEpochMillis)
        assertEquals(800.0, repo.getTransactionById(p2.id)!!.amount, 0.001)
        assertEquals(1_765_910_020_000L, repo.getTransactionById(p2.id)!!.timestampEpochMillis)

        // Pass All again is a safe no-op
        assertEquals(0, repo.passAllPendingReasons())
    }

    @Test
    fun `historical SMS scan stays quiet while live incoming SMS asks for reason`() = runTest {
        repo.ensureDefaultsSeeded()
        repo.updatePreferences { it.copy(notificationsEnabled = true, askTransactionReasonEnabled = true) }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        // Process historical batch (showNotificationForOutgoing = false)
        processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru You have successfully transferred ETB 500.00 from account 1********6587 to account 1********1111 (Store). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 500.00. Your current balance is ETB 4,000.00. Thanks for Banking with CBE.",
            receivedTimestampMillis = 1_765_920_000_000L,
            requireCbeSender = true,
            showNotificationForOutgoing = false
        )
        assertEquals("Historical import must not spam notifications", 0, shadowOf(nm).size())

        // Live new SMS asks for reason
        processor.processIncomingSms(
            sender = "CBE",
            body = "Dear Mubarek Zeru You have successfully transferred ETB 250.00 from account 1********6587 to account 1********2222 (Pharmacy). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 250.00. Your current balance is ETB 3,750.00. Thanks for Banking with CBE.",
            receivedTimestampMillis = 1_765_920_100_000L,
            requireCbeSender = true,
            showNotificationForOutgoing = true
        )
        assertTrue("Live new SMS should trigger a reason notification", shadowOf(nm).size() >= 1)
    }

    @Test
    fun `cross-bank internal transfer auto-links by shared reference and prevents double-counting`() = runTest {
        repo.ensureDefaultsSeeded()
        val cbeId = repo.saveAccount(
            AccountEntity(
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                nickname = "Main CBE",
                maskedAccountNumber = "1****6587",
                currentBalance = 8_000.0,
                balanceSource = BalanceSource.BANK_REPORTED,
                isPrimary = true
            )
        )
        val tbId = repo.saveAccount(
            AccountEntity(
                institutionId = "telebirr",
                institutionName = "Telebirr",
                accountType = AccountType.MOBILE_WALLET,
                nickname = "My Telebirr",
                maskedAccountNumber = "2519****5678",
                currentBalance = 2_000.0,
                balanceSource = BalanceSource.BANK_REPORTED
            )
        )

        // CBE outgoing and Telebirr incoming share EXACT SAME reference number!
        val outRes = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 2_000.0,
            counterpartyName = "Telebirr",
            timestampMillis = 1_765_930_000_000L,
            referenceNumber = "FT26123XYZ",
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE",
            sourceAccount = "1****6587"
        ) as SaveTransactionResult.Inserted

        val inRes = repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 2_000.0,
            counterpartyName = "CBE",
            timestampMillis = 1_765_930_060_000L,
            referenceNumber = "FT26123XYZ",
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            accountId = tbId,
            institutionId = "telebirr",
            bankName = "Telebirr",
            destinationAccount = "2519****5678"
        ) as SaveTransactionResult.Inserted

        val outAfter = repo.getTransactionById(outRes.transaction.id)!!
        val inAfter = repo.getTransactionById(inRes.transaction.id)!!
        assertTrue("Outgoing leg should auto-link as internal transfer", outAfter.isInternalTransfer)
        assertTrue("Incoming leg should auto-link as internal transfer", inAfter.isInternalTransfer)
        assertEquals(inAfter.id, outAfter.linkedTransferId)
        assertEquals(outAfter.id, inAfter.linkedTransferId)

        // Neither leg should stay in pending reasons queue
        assertTrue(repo.getPendingReasonsOnce().isEmpty())

        // Consolidated analytics must NOT double-count transfer as income or expense
        val allTx = repo.getAllTransactionsOnce()
        val analytics = AnalyticsEngine.analyze(allTx, AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME), CalendarSystem.GREGORIAN)
        assertEquals(0.0, analytics.totalIncome, 0.001)
        assertEquals(0.0, analytics.totalExpenses, 0.001)

        // Statement direction & transfer record check
        val transfers = InternalTransferEngine.buildInternalTransferRecords(allTx, repo.getAllAccountsOnce())
        assertEquals(1, transfers.size)
        val rec = transfers.first()
        assertEquals("Commercial Bank of Ethiopia", rec.fromInstitution)
        assertEquals("1****6587", rec.fromAccount)
        assertEquals("Telebirr", rec.toInstitution)
        assertEquals("2519****5678", rec.toAccount)
        assertEquals("FT26123XYZ", rec.referenceNumber)
        assertEquals("CONFIRMED", rec.status)
        assertEquals("Reference Match", rec.matchMethod)
    }

    @Test
    fun `ambiguous identical-amount transfers are NOT auto-linked and support manual link and unlink`() = runTest {
        repo.ensureDefaultsSeeded()
        val cbeId = repo.saveAccount(
            AccountEntity(institutionId = "cbe", institutionName = "Commercial Bank of Ethiopia", nickname = "CBE")
        )
        val dashenId = repo.saveAccount(
            AccountEntity(institutionId = "dashen", institutionName = "Dashen Bank", nickname = "Dashen")
        )
        val boaId = repo.saveAccount(
            AccountEntity(institutionId = "boa", institutionName = "Bank of Abyssinia", nickname = "BoA")
        )

        val out1 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 1_500.0,
            counterpartyName = "Unknown",
            timestampMillis = 1_765_940_000_000L,
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE"
        ) as SaveTransactionResult.Inserted).transaction

        val out2 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 1_500.0,
            counterpartyName = "Unknown",
            timestampMillis = 1_765_940_010_000L,
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            accountId = boaId,
            institutionId = "boa",
            bankName = "BoA"
        ) as SaveTransactionResult.Inserted).transaction

        val inAmbiguous = (repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 1_500.0,
            counterpartyName = "Unknown",
            timestampMillis = 1_765_940_020_000L,
            source = TransactionSource.BANK_SMS,
            status = TransactionStatus.PENDING_REASON,
            accountId = dashenId,
            institutionId = "dashen",
            bankName = "Dashen"
        ) as SaveTransactionResult.Inserted).transaction

        // Must NOT auto-match because 2 outgoing transactions have the exact same amount & time with no ref/hint!
        assertFalse(repo.getTransactionById(inAmbiguous.id)!!.isInternalTransfer)
        assertNull(repo.getTransactionById(inAmbiguous.id)!!.linkedTransferId)
        assertFalse(repo.getTransactionById(out1.id)!!.isInternalTransfer)
        assertFalse(repo.getTransactionById(out2.id)!!.isInternalTransfer)

        // Manual link pairs BoA -> Dashen cleanly
        val linked = repo.linkTransactionsAsTransfer(out2.id, inAmbiguous.id)
        assertTrue(linked)
        assertTrue(repo.getTransactionById(out2.id)!!.isInternalTransfer)
        assertTrue(repo.getTransactionById(inAmbiguous.id)!!.isInternalTransfer)
        assertEquals(inAmbiguous.id, repo.getTransactionById(out2.id)!!.linkedTransferId)

        // Unlink reverses cleanly without deleting either record
        repo.unlinkInternalTransfer(out2.id)
        assertFalse(repo.getTransactionById(out2.id)!!.isInternalTransfer)
        assertFalse(repo.getTransactionById(inAmbiguous.id)!!.isInternalTransfer)
        assertEquals(3, repo.getAllTransactionsOnce().size)
    }

    @Test
    fun `unknown institution automatically displays Other Bank while account number stays Not identified`() {
        val singleLeg = TransactionEntity(
            id = 42,
            type = TransactionType.EXPENSE,
            amount = 750.0,
            baseAmount = 750.0,
            counterpartyName = "",
            bankName = "",
            institutionId = "",
            timestampEpochMillis = 1_765_950_000_000L,
            isInternalTransfer = true,
            status = TransactionStatus.CONFIRMED
        )
        val records = InternalTransferEngine.buildInternalTransferRecords(listOf(singleLeg), emptyList())
        assertEquals(1, records.size)
        assertEquals("Other Bank", records.first().fromInstitution)
        assertEquals("Other Bank", records.first().toInstitution)
        assertEquals(InternalTransferEngine.OTHER_BANK_LABEL, records.first().fromInstitution)
        assertEquals(InternalTransferEngine.OTHER_BANK_LABEL, records.first().toInstitution)
        assertEquals(InternalTransferEngine.NOT_IDENTIFIED_LABEL, records.first().fromAccount)
        assertEquals(InternalTransferEngine.NOT_IDENTIFIED_LABEL, records.first().toAccount)

        val dir = InternalTransferEngine.resolveDirection(singleLeg, emptyList(), mapOf(42L to singleLeg))
        assertEquals("Other Bank", dir.sendingInstitution)
        assertEquals("Other Bank", dir.receivingInstitution)
        assertEquals("Other Bank → Other Bank", dir.description)
    }

    @Test
    fun `automatic Other Bank labeling covers unknown senders and receivers across statements, analytics, and Excel without losing audit SMS`() {
        val accounts = listOf(
            AccountEntity(id = 1L, institutionId = "cbe", institutionName = "Commercial Bank of Ethiopia", nickname = "CBE"),
            AccountEntity(id = 2L, institutionId = "telebirr", institutionName = "Telebirr", accountType = AccountType.MOBILE_WALLET, nickname = "Telebirr"),
            AccountEntity(id = 3L, institutionId = "dashen", institutionName = "Dashen Bank", nickname = "Dashen")
        )
        val baseTs = 1_765_955_000_000L
        val telebirrOutUnknown = TransactionEntity(
            id = 101L,
            referenceNumber = "TB9001",
            type = TransactionType.EXPENSE,
            amount = 600.0,
            counterpartyName = "",
            bankName = "Telebirr",
            institutionId = "telebirr",
            accountId = 2L,
            timestampEpochMillis = baseTs,
            isInternalTransfer = true,
            status = TransactionStatus.CONFIRMED,
            debugSmsRedacted = "You transferred ETB 600 via Telebirr to an external account. Ref TB9001."
        )
        val cbeInUnknown = TransactionEntity(
            id = 102L,
            referenceNumber = "FT9002",
            type = TransactionType.INCOME,
            amount = 1_400.0,
            counterpartyName = "Unknown Sender",
            bankName = "CBE",
            institutionId = "cbe",
            accountId = 1L,
            timestampEpochMillis = baseTs + 10_000L,
            isInternalTransfer = true,
            status = TransactionStatus.CONFIRMED,
            debugSmsRedacted = "Your account has been credited with ETB 1,400.00. Thanks for Banking with CBE."
        )
        val dashenOutUnknown = TransactionEntity(
            id = 103L,
            referenceNumber = "DS9003",
            type = TransactionType.EXPENSE,
            amount = 900.0,
            counterpartyName = "",
            bankName = "Dashen Bank",
            institutionId = "dashen",
            accountId = 3L,
            timestampEpochMillis = baseTs + 20_000L,
            isInternalTransfer = false,
            status = TransactionStatus.CONFIRMED,
            debugSmsRedacted = "ETB 900.00 debited from Dashen Bank account. Thank you for banking with Dashen."
        )
        val cbeOutBoilerplate = TransactionEntity(
            id = 104L,
            referenceNumber = "FT9004",
            type = TransactionType.EXPENSE,
            amount = 350.0,
            counterpartyName = "Unknown",
            bankName = "CBE",
            institutionId = "cbe",
            accountId = 1L,
            timestampEpochMillis = baseTs + 30_000L,
            isInternalTransfer = false,
            status = TransactionStatus.CONFIRMED,
            debugSmsRedacted = "Dear Customer, ETB 350.00 transferred to 1****9999. Your current balance is ETB 2,000.00. Thanks for Banking with CBE."
        )

        val allTx = listOf(telebirrOutUnknown, cbeInUnknown, dashenOutUnknown, cbeOutBoilerplate)
        val txById = allTx.associateBy { it.id }

        // 1. Statement directions never self-match boilerplate and always use "Other Bank"
        val dirTb = InternalTransferEngine.resolveDirection(telebirrOutUnknown, accounts, txById)
        assertEquals("Telebirr", dirTb.sendingInstitution)
        assertEquals("Other Bank", dirTb.receivingInstitution)
        assertEquals("Telebirr → Other Bank", dirTb.description)
        assertEquals("TB9001", dirTb.reference)

        val dirCbeIn = InternalTransferEngine.resolveDirection(cbeInUnknown, accounts, txById)
        assertEquals("Other Bank", dirCbeIn.sendingInstitution)
        assertEquals("Commercial Bank of Ethiopia", dirCbeIn.receivingInstitution)
        assertEquals("Other Bank → Commercial Bank of Ethiopia", dirCbeIn.description)
        assertEquals("FT9002", dirCbeIn.reference)

        val dirDashen = InternalTransferEngine.resolveDirection(dashenOutUnknown, accounts, txById)
        assertEquals("Dashen Bank", dirDashen.sendingInstitution)
        assertEquals("Other Bank", dirDashen.receivingInstitution)
        assertEquals("Dashen Bank → Other Bank", dirDashen.description)
        assertEquals("DS9003", dirDashen.reference)

        val dirCbeOut = InternalTransferEngine.resolveDirection(cbeOutBoilerplate, accounts, txById)
        assertEquals("Commercial Bank of Ethiopia", dirCbeOut.sendingInstitution)
        assertEquals("Other Bank", dirCbeOut.receivingInstitution)
        assertEquals("Commercial Bank of Ethiopia → Other Bank", dirCbeOut.description)

        // 2. displayCounterpartyName & audit SMS preservation
        assertEquals("Other Bank", dashenOutUnknown.displayCounterpartyName)
        assertEquals("Other Bank", cbeInUnknown.displayCounterpartyName)
        assertTrue(telebirrOutUnknown.debugSmsRedacted.contains("Ref TB9001"))

        // 3. Analytics labels unidentified counterparties & transfer routes consistently
        val analytics = AnalyticsEngine.analyze(
            allTransactions = allTx,
            filter = AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME),
            calendarSystem = CalendarSystem.GREGORIAN,
            accounts = accounts
        )
        assertEquals(listOf("Other Bank"), analytics.topRecipients.map { it.name })
        assertEquals(1_250.0, analytics.topRecipients.first().amount, 0.001)
        val routes = analytics.transferRouteBreakdown.map { it.name }.toSet()
        assertTrue(routes.contains("Telebirr → Other Bank"))
        assertTrue(routes.contains("Other Bank → Commercial Bank of Ethiopia"))

        // 4. Excel preview snapshot & generated xlsx use "Other Bank" and preserve references
        val snapshot = ExcelReportBuilder.buildSnapshot(
            allTransactions = allTx,
            accounts = accounts,
            reportType = ReportType.COMPLETE,
            period = AnalyticsPeriod.ALL_TIME,
            calendarSystem = CalendarSystem.GREGORIAN,
            typeFilter = ExportTypeFilter.ALL
        )
        val baos = ByteArrayOutputStream()
        XlsxWorkbookWriter.writeSnapshot(baos, snapshot)
        var allTxSheet = ""
        var transfersSheet = ""
        var expensesSheet = ""
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "xl/worksheets/sheet2.xml" -> allTxSheet = zis.readBytes().toString(Charsets.UTF_8)
                    "xl/worksheets/sheet4.xml" -> expensesSheet = zis.readBytes().toString(Charsets.UTF_8)
                    "xl/worksheets/sheet5.xml" -> transfersSheet = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(transfersSheet.contains("Telebirr"))
        assertTrue(transfersSheet.contains("Commercial Bank of Ethiopia"))
        assertTrue(transfersSheet.contains("Other Bank"))
        assertTrue(transfersSheet.contains("TB9001"))
        assertTrue(transfersSheet.contains("FT9002"))
        assertFalse(transfersSheet.contains(">Unknown<"))
        assertTrue(expensesSheet.contains("Other Bank"))
        assertTrue(expensesSheet.contains("Dashen Bank"))
        assertTrue(allTxSheet.contains("DS9003"))
        assertTrue(allTxSheet.contains("FT9004"))
        assertFalse(allTxSheet.contains(">Unknown<"))
    }

    @Test
    fun `excel preview snapshot and generated 6-sheet xlsx workbook match exactly across filters`() = runTest {
        repo.ensureDefaultsSeeded()
        val cbeId = repo.saveAccount(
            AccountEntity(
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                nickname = "Main CBE",
                maskedAccountNumber = "1****6587",
                currentBalance = 12_000.0,
                balanceSource = BalanceSource.BANK_REPORTED,
                isPrimary = true
            )
        )
        val tbId = repo.saveAccount(
            AccountEntity(
                institutionId = "telebirr",
                institutionName = "Telebirr",
                accountType = AccountType.MOBILE_WALLET,
                nickname = "Wallet",
                maskedAccountNumber = "2519****1111",
                currentBalance = 3_000.0,
                balanceSource = BalanceSource.BANK_REPORTED
            )
        )

        val foodCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የምግብ" }
        repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 10_000.0,
            counterpartyName = "Salary Employer",
            timestampMillis = 1_765_960_000_000L,
            referenceNumber = "SAL001",
            reasonText = "Monthly salary",
            status = TransactionStatus.CONFIRMED,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE"
        )
        repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 1_200.0,
            counterpartyName = "Supermarket",
            timestampMillis = 1_765_960_010_000L,
            referenceNumber = "EXP001",
            categoryId = foodCat.id,
            reasonText = "Groceries",
            status = TransactionStatus.CONFIRMED,
            accountId = tbId,
            institutionId = "telebirr",
            bankName = "Telebirr"
        )
        // Cross-bank internal transfer CBE -> Telebirr
        repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 3_000.0,
            counterpartyName = "Telebirr",
            timestampMillis = 1_765_960_020_000L,
            referenceNumber = "XFER777",
            status = TransactionStatus.PENDING_REASON,
            accountId = cbeId,
            institutionId = "cbe",
            bankName = "CBE",
            sourceAccount = "1****6587"
        )
        repo.recordTransaction(
            type = TransactionType.INCOME,
            amount = 3_000.0,
            counterpartyName = "CBE",
            timestampMillis = 1_765_960_040_000L,
            referenceNumber = "XFER777",
            status = TransactionStatus.PENDING_REASON,
            accountId = tbId,
            institutionId = "telebirr",
            bankName = "Telebirr",
            destinationAccount = "2519****1111"
        )

        val allTx = repo.getAllTransactionsOnce()
        val accounts = repo.getAllAccountsOnce()

        // 1. Complete ALL snapshot matches exact totals (excluding internal transfer!)
        val completeSnapshot = ExcelReportBuilder.buildSnapshot(
            allTransactions = allTx,
            accounts = accounts,
            reportType = ReportType.COMPLETE,
            period = AnalyticsPeriod.ALL_TIME,
            calendarSystem = CalendarSystem.GREGORIAN,
            typeFilter = ExportTypeFilter.ALL,
            latestCbeBalance = 12_000.0
        )
        assertEquals(10_000.0, completeSnapshot.totalIncome, 0.001)
        assertEquals(1_200.0, completeSnapshot.totalExpenses, 0.001)
        assertEquals(8_800.0, completeSnapshot.netCashFlow, 0.001)
        assertEquals(4, completeSnapshot.filteredTransactions.size)
        assertEquals(1, completeSnapshot.internalTransfers.size)

        val baos = ByteArrayOutputStream()
        val res = XlsxWorkbookWriter.writeSnapshot(baos, completeSnapshot)
        assertEquals(6, res.sheetCount)

        var workbookXml = ""
        val sheets = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when {
                    entry.name == "xl/workbook.xml" -> workbookXml = zis.readBytes().toString(Charsets.UTF_8)
                    entry.name.startsWith("xl/worksheets/sheet") -> sheets[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(6, sheets.size)
        listOf("Financial Summary", "All Transactions", "Income", "Expenses", "Internal Transfers", "Account Balances").forEach { name ->
            assertTrue("Missing worksheet $name", workbookXml.contains("name=\"$name\""))
        }

        val summaryXml = sheets["xl/worksheets/sheet1.xml"]!!
        assertTrue(summaryXml.contains("<v>10000.00</v>"))
        assertTrue(summaryXml.contains("<v>1200.00</v>"))
        assertTrue(summaryXml.contains("<v>8800.00</v>"))

        val transferXml = sheets["xl/worksheets/sheet5.xml"]!!
        listOf("Date", "From Institution", "From Account", "To Institution", "To Account", "Amount", "Reference", "Status").forEach { col ->
            assertTrue("Internal Transfers sheet missing column $col", transferXml.contains(col))
        }
        assertTrue(transferXml.contains("Commercial Bank of Ethiopia"))
        assertTrue(transferXml.contains("Telebirr"))
        assertTrue(transferXml.contains("XFER777"))

        // 2. Bank filter (Telebirr only) and Type filter (Transfers only)
        val telebirrOnly = ExcelReportBuilder.buildSnapshot(
            allTransactions = allTx,
            accounts = accounts,
            reportType = ReportType.COMPLETE,
            period = AnalyticsPeriod.ALL_TIME,
            calendarSystem = CalendarSystem.GREGORIAN,
            bankFilterAccountId = tbId,
            typeFilter = ExportTypeFilter.ALL
        )
        assertEquals(0.0, telebirrOnly.totalIncome, 0.001)
        assertEquals(1_200.0, telebirrOnly.totalExpenses, 0.001)
        assertEquals(1, telebirrOnly.internalTransfers.size)

        val transfersOnly = ExcelReportBuilder.buildSnapshot(
            allTransactions = allTx,
            accounts = accounts,
            reportType = ReportType.COMPLETE,
            period = AnalyticsPeriod.ALL_TIME,
            calendarSystem = CalendarSystem.GREGORIAN,
            typeFilter = ExportTypeFilter.TRANSFERS
        )
        assertEquals(0.0, transfersOnly.totalIncome, 0.001)
        assertEquals(0.0, transfersOnly.totalExpenses, 0.001)
        assertEquals(2, transfersOnly.filteredTransactions.size)
        assertEquals(1, transfersOnly.internalTransfers.size)
    }
}
