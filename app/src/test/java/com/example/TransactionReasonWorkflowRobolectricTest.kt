package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.Telephony
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import com.example.sms.SmsProcessingOutcome
import java.io.File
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransactionReasonWorkflowRobolectricTest {

    data class FakeSmsRow(val address: String, val body: String, val date: Long)

    class FakeInboxProvider : ContentProvider() {
        companion object {
            val messages = mutableListOf<FakeSmsRow>()
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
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
    private lateinit var notificationManager: ExpenseNotificationManager
    private lateinit var systemNotificationManager: NotificationManager
    private lateinit var processor: CbeSmsProcessor

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        FakeInboxProvider.messages.clear()

        Robolectric.buildContentProvider(FakeInboxProvider::class.java)
            .create("sms")
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        systemNotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        systemNotificationManager.cancelAll()

        db = AppDatabase.createInMemory(context)
        repo = FinanceRepository(db)
        notificationManager = ExpenseNotificationManager(context)
        processor = CbeSmsProcessor(context, repo, notificationManager)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `first-install defaults enable reason prompts and bulk historical import queues silently without interrupting user or importing OTPs or balance inquiries`() = runTest {
        repo.ensureDefaultsSeeded()

        val initialPrefs = repo.getPreferencesOnce()
        assertFalse("First install should show reason onboarding prompt", initialPrefs.hasCompletedReasonOnboarding)
        assertTrue("Ask transaction reason should be enabled by default", initialPrefs.askTransactionReasonEnabled)

        val baseTs = 1_765_500_000_000L
        FakeInboxProvider.messages.addAll(
            listOf(
                // 1. Outgoing CBE transfer
                FakeSmsRow(
                    address = "CBE",
                    body = "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE.",
                    date = baseTs + 10_000L
                ),
                // 2. Incoming CBE transfer
                FakeSmsRow(
                    address = "CBE",
                    body = "Dear Mubarek Zeru Your Account 1********6587 has been Credited with ETB 2,200.00 from Mohamed Awol Ahmed (Account 1********1937). Your Current Balance is ETB 3,795.70. Thanks for Banking with CBE.",
                    date = baseTs + 20_000L
                ),
                // 3. Incoming Telebirr transaction
                FakeSmsRow(
                    address = "127",
                    body = "Dear customer, You have received ETB 850.00 from Dawit Bekele (251911223344) on 12/04/2026 10:15:00. Your transaction number is BL84X92K99. Your current E-Money Account balance is ETB 1,850.00. Thank you for using telebirr.",
                    date = baseTs + 30_000L
                ),
                // 4. Balance inquiry ONLY (no transaction movement!) -> MUST BE IGNORED
                FakeSmsRow(
                    address = "CBE",
                    body = "Dear Mubarek Zeru, your current balance for account 1********6587 is ETB 3,795.70. Thanks for Banking with CBE.",
                    date = baseTs + 40_000L
                ),
                // 5. OTP verification code -> MUST BE IGNORED
                FakeSmsRow(
                    address = "CBE",
                    body = "Your CBE verification OTP code is 492817. Do not share this code with anyone.",
                    date = baseTs + 50_000L
                ),
                // 6. Telebirr OTP -> MUST BE IGNORED
                FakeSmsRow(
                    address = "127",
                    body = "Your telebirr verification code is 884412. Valid for 5 minutes.",
                    date = baseTs + 60_000L
                ),
                // 7. Ordinary personal message -> MUST BE IGNORED
                FakeSmsRow(
                    address = "0911223344",
                    body = "Please send me ETB 500 on Telebirr today.",
                    date = baseTs + 70_000L
                )
            )
        )

        val summary = processor.scanSmsInbox(forceFullScan = true)

        assertEquals(3, summary.importedCount)
        assertEquals(3, summary.pendingReasonCount)

        // MUST NOT spam individual notifications during bulk installation import!
        val postedNotifications = Shadows.shadowOf(systemNotificationManager).allNotifications
        assertEquals("Bulk historical import must fire 0 notifications", 0, postedNotifications.size)

        // All 3 imported historical transactions (both outgoing & incoming) are in pending queue
        val pending = repo.getPendingReasonsOnce()
        assertEquals(3, pending.size)
        assertTrue(pending.all { it.status == TransactionStatus.PENDING_REASON })
        assertTrue(pending.all { it.categoryId == null && it.reasonText.isBlank() })
        assertEquals(1, pending.count { it.type == TransactionType.EXPENSE })
        assertEquals(2, pending.count { it.type == TransactionType.INCOME })
    }

    @Test
    fun `live newly detected incoming and outgoing SMS post distinguishable notifications and respect askTransactionReasonEnabled toggle`() = runTest {
        repo.ensureDefaultsSeeded()

        val outgoingSms = "Dashen Bank: Your account 5012****4411 has been debited with ETB 450.00 to Kaldis Coffee. Current balance is ETB 18,450.50. Ref: DB77771111."
        val incomingSms = "Dear customer, You have received ETB 5,000.00 from Abebe Kebede (251911223344) on 12/04/2026 11:00:00. Your transaction number is BL99X11K22. Your current E-Money Account balance is ETB 6,200.00. Thank you for using telebirr."

        val outOutcome = processor.processIncomingSms(
            sender = "DashenBank",
            body = outgoingSms,
            receivedTimestampMillis = 1_765_600_000_000L,
            showNotificationForOutgoing = true
        )
        assertTrue(outOutcome is SmsProcessingOutcome.Recorded)
        val outTx = (outOutcome as SmsProcessingOutcome.Recorded).transaction
        assertEquals(TransactionType.EXPENSE, outTx.type)
        assertEquals(TransactionStatus.PENDING_REASON, outTx.status)
        assertNull("Unconfirmed suggestion must NEVER be auto-saved", outTx.categoryId)

        val incOutcome = processor.processIncomingSms(
            sender = "127",
            body = incomingSms,
            receivedTimestampMillis = 1_765_600_010_000L,
            showNotificationForOutgoing = true
        )
        assertTrue(incOutcome is SmsProcessingOutcome.Recorded)
        val incTx = (incOutcome as SmsProcessingOutcome.Recorded).transaction
        assertEquals(TransactionType.INCOME, incTx.type)
        assertEquals(TransactionStatus.PENDING_REASON, incTx.status)
        assertNull("Unconfirmed suggestion must NEVER be auto-saved", incTx.categoryId)

        val notifications = Shadows.shadowOf(systemNotificationManager).allNotifications
        assertEquals(2, notifications.size)
        val titles = notifications.map { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty() }
        assertTrue("Expected Outgoing notification title in $titles", titles.any { it.contains("Outgoing") && it.contains("450.00") })
        assertTrue("Expected Incoming notification title in $titles", titles.any { it.contains("Incoming") && it.contains("5,000.00") })

        // Turn off askTransactionReasonEnabled -> new live SMS still imports to queue cleanly but does NOT pop notification
        systemNotificationManager.cancelAll()
        repo.updatePreferences { it.copy(askTransactionReasonEnabled = false) }
        val quietSms = "Dear Mubarek Zeru A debit transaction of ETB 50.00 has occurred on your account 1********6587. Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 50.00. Your current balance is ETB 56.70. Thanks for Banking with CBE."
        val quietOutcome = processor.processIncomingSms(
            sender = "CBE",
            body = quietSms,
            receivedTimestampMillis = 1_765_600_020_000L,
            showNotificationForOutgoing = true
        )
        assertTrue(quietOutcome is SmsProcessingOutcome.Recorded)
        assertEquals(0, Shadows.shadowOf(systemNotificationManager).allNotifications.size)
    }

    @Test
    fun `intelligent suggestions advise categories from keywords, tenants, and history without ever auto-saving`() = runTest {
        repo.ensureDefaultsSeeded()

        // 1. Keyword suggestion for coffee/cafe expense -> የምግብ
        val coffeeSms = "Dashen Bank: Your account 5012****4411 has been debited with ETB 220.00 to Kaldis Coffee. Current balance is ETB 12,000.00. Ref: DB1001001."
        val coffeeTx = (processor.processIncomingSms("DashenBank", coffeeSms, 1_765_700_000_000L) as SmsProcessingOutcome.Recorded).transaction
        val coffeeSuggestions = repo.getReasonSuggestionsForTransaction(coffeeTx)
        assertTrue("Expected food category suggestion for Kaldis Coffee, got $coffeeSuggestions", coffeeSuggestions.any { it.categoryName == "የምግብ" })
        // Verify strictly advisory: DB record MUST remain uncategorized!
        val coffeeFromDb = repo.getTransactionById(coffeeTx.id)!!
        assertNull(coffeeFromDb.categoryId)
        assertEquals("", coffeeFromDb.reasonText)
        assertEquals(TransactionStatus.PENDING_REASON, coffeeFromDb.status)

        // 2. Registered tenant suggestion for incoming rent -> የቤት ኪራይ
        repo.upsertTenant(
            TenantEntity(
                name = "Mohamed Awol Ahmed",
                phoneNumber = "0911000000",
                unitLabel = "Room 2",
                expectedMonthlyRent = 2200.0,
                startEthYear = 2018,
                startEthMonth = 1
            )
        )
        val rentSms = "Dear Mubarek Zeru Your Account 1********6587 has been Credited with ETB 2,200.00 from Mohamed Awol Ahmed (Account 1********1937). Your Current Balance is ETB 5,200.00. Thanks for Banking with CBE."
        val rentTx = (processor.processIncomingSms("CBE", rentSms, 1_765_700_010_000L) as SmsProcessingOutcome.Recorded).transaction
        val rentSuggestions = repo.getReasonSuggestionsForTransaction(rentTx)
        assertTrue("Expected rent suggestion for registered tenant, got $rentSuggestions", rentSuggestions.any { it.categoryName == "የቤት ኪራይ" })
        // Still NEVER auto-saved before user confirmation!
        val rentFromDb = repo.getTransactionById(rentTx.id)!!
        assertNull(rentFromDb.categoryId)
        assertEquals(TransactionStatus.PENDING_REASON, rentFromDb.status)
    }

    @Test
    fun `supports custom-reason-only, skip-for-later, batch categorization, editing saved reason, and never re-asking categorized items`() = runTest {
        repo.ensureDefaultsSeeded()

        val tx1 = (processor.processIncomingSms(
            "DashenBank",
            "Dashen Bank: Your account 5012****4411 has been debited with ETB 300.00 to Ethio Telecom. Current balance is ETB 10,000.00. Ref: DB2001.",
            1_765_800_000_000L
        ) as SmsProcessingOutcome.Recorded).transaction
        val tx2 = (processor.processIncomingSms(
            "DashenBank",
            "Dashen Bank: Your account 5012****4411 has been debited with ETB 180.00 to Tomoca Coffee. Current balance is ETB 9,820.00. Ref: DB2002.",
            1_765_800_010_000L
        ) as SmsProcessingOutcome.Recorded).transaction
        val tx3 = (processor.processIncomingSms(
            "DashenBank",
            "Dashen Bank: Your account 5012****4411 has been debited with ETB 250.00 to London Cafe. Current balance is ETB 9,570.00. Ref: DB2003.",
            1_765_800_020_000L
        ) as SmsProcessingOutcome.Recorded).transaction
        val tx4Incoming = (processor.processIncomingSms(
            "127",
            "Dear customer, You have received ETB 4,000.00 from Hanna Tadesse (251911555666) on 12/04/2026 12:00:00. Your transaction number is BL555555. Your current E-Money Account balance is ETB 4,000.00. Thank you for using telebirr.",
            1_765_800_030_000L
        ) as SmsProcessingOutcome.Recorded).transaction

        assertEquals(4, repo.getPendingReasonsOnce().size)

        // 1. Skip tx1 -> removed from active pending queue, moved to skipped list, kept in ledger, no fake reason saved
        repo.skipTransactionReason(tx1.id)
        val afterSkip = repo.getPendingReasonsOnce()
        val skippedList = repo.getSkippedReasonsOnce()
        assertEquals(3, afterSkip.size)
        assertFalse("Skipped item should leave active pending queue", afterSkip.any { it.id == tx1.id })
        assertEquals(1, skippedList.size)
        assertEquals(tx1.id, skippedList.first().id)
        assertTrue(skippedList.first().reasonSkippedAt > 0L)
        assertNull(skippedList.first().categoryId)
        assertTrue("Transaction must remain in ledger", repo.getAllTransactionsOnce().any { it.id == tx1.id })

        // 2. Confirm tx1 with CUSTOM REASON ONLY (no category selected)
        repo.confirmTransactionReason(
            transactionId = tx1.id,
            categoryId = null,
            subcategoryId = null,
            reasonText = "Office fiber internet bill"
        )
        val confirmedTx1 = repo.getTransactionById(tx1.id)!!
        assertEquals(TransactionStatus.CONFIRMED, confirmedTx1.status)
        assertNull(confirmedTx1.categoryId)
        assertEquals("Office fiber internet bill", confirmedTx1.reasonText)
        assertEquals(0L, confirmedTx1.reasonSkippedAt)
        assertTrue(confirmedTx1.hasSavedReason)
        assertFalse(confirmedTx1.needsReason)

        // 3. Batch categorize tx2 & tx3 together as EXPENSE food — attempting to include tx4Incoming must NOT touch incoming row!
        val foodCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የምግብ" }
        val batchUpdated = repo.batchConfirmTransactionReasons(
            transactionIds = listOf(tx2.id, tx3.id, tx4Incoming.id),
            expectedType = TransactionType.EXPENSE,
            categoryId = foodCat.id,
            subcategoryId = null,
            reasonText = "Team coffee & snacks"
        )
        assertEquals(2, batchUpdated)
        assertEquals(TransactionStatus.CONFIRMED, repo.getTransactionById(tx2.id)!!.status)
        assertEquals(TransactionStatus.CONFIRMED, repo.getTransactionById(tx3.id)!!.status)
        assertEquals("Incoming row must remain untouched when batch-categorizing expenses", TransactionStatus.PENDING_REASON, repo.getTransactionById(tx4Incoming.id)!!.status)

        // Only tx4Incoming remains pending
        assertEquals(listOf(tx4Incoming.id), repo.getPendingReasonsOnce().map { it.id })

        // 4. Edit a previously assigned reason (tx1) — preserves amount, balance, and counterparty
        val internetCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የኢንተርኔት" }
        repo.confirmTransactionReason(
            transactionId = tx1.id,
            categoryId = internetCat.id,
            subcategoryId = null,
            reasonText = "Updated home WiFi payment"
        )
        val editedTx1 = repo.getTransactionById(tx1.id)!!
        assertEquals(TransactionStatus.CONFIRMED, editedTx1.status)
        assertEquals(internetCat.id, editedTx1.categoryId)
        assertEquals("የኢንተርኔት", editedTx1.categoryNameSnapshot)
        assertEquals("Updated home WiFi payment", editedTx1.reasonText)
        assertEquals(300.00, editedTx1.amount, 0.001)
        assertEquals(10_000.00, editedTx1.accountBalanceAfter ?: -1.0, 0.001)
        assertEquals("Ethio Telecom", editedTx1.counterpartyName)

        // 5. Re-delivering already-categorized SMS must NEVER re-ask or re-queue it
        systemNotificationManager.cancelAll()
        val redelivered = processor.processIncomingSms(
            "DashenBank",
            "Dashen Bank: Your account 5012****4411 has been debited with ETB 300.00 to Ethio Telecom. Current balance is ETB 10,000.00. Ref: DB2001.",
            1_765_800_090_000L,
            showNotificationForOutgoing = true
        )
        assertTrue(redelivered is SmsProcessingOutcome.DuplicateSkipped)
        assertEquals(0, Shadows.shadowOf(systemNotificationManager).allNotifications.size)
        assertEquals(listOf(tx4Incoming.id), repo.getPendingReasonsOnce().map { it.id })
    }

    @Test
    fun `Room MIGRATION_5_6 preserves all existing transactions, balances, accounts, and categories losslessly`() = runTest {
        val dbName = "migration_5_6_test.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        // Create a v5 database on disk with existing data
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { s ->
            s.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `accounts` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `institutionId` TEXT NOT NULL,
                    `institutionName` TEXT NOT NULL,
                    `institutionKind` TEXT NOT NULL,
                    `nickname` TEXT NOT NULL,
                    `accountType` TEXT NOT NULL,
                    `maskedAccountNumber` TEXT NOT NULL,
                    `currentBalance` REAL,
                    `currency` TEXT NOT NULL,
                    `balanceSource` TEXT NOT NULL,
                    `lastSyncedAt` INTEGER NOT NULL,
                    `accountStatus` TEXT NOT NULL,
                    `includeInTotal` INTEGER NOT NULL,
                    `isPrimary` INTEGER NOT NULL,
                    `openingBalance` REAL NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_institutionId` ON `accounts` (`institutionId`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_institutionKind` ON `accounts` (`institutionKind`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_accountStatus` ON `accounts` (`accountStatus`)")

            s.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `transactions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `referenceNumber` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `transactionSubtype` TEXT NOT NULL,
                    `amount` REAL NOT NULL,
                    `baseAmount` REAL NOT NULL,
                    `totalAmount` REAL NOT NULL,
                    `serviceCharge` REAL NOT NULL,
                    `vatAmount` REAL NOT NULL,
                    `disasterRecoveryCharge` REAL NOT NULL,
                    `sourceAccount` TEXT NOT NULL,
                    `destinationAccount` TEXT NOT NULL,
                    `bankName` TEXT NOT NULL,
                    `counterpartyName` TEXT NOT NULL,
                    `counterpartyKey` TEXT NOT NULL,
                    `timestampEpochMillis` INTEGER NOT NULL,
                    `dateString` TEXT NOT NULL,
                    `timeString` TEXT NOT NULL,
                    `ethiopianYear` INTEGER NOT NULL,
                    `ethiopianMonth` INTEGER NOT NULL,
                    `ethiopianDay` INTEGER NOT NULL,
                    `accountBalanceAfter` REAL,
                    `categoryId` INTEGER,
                    `categoryNameSnapshot` TEXT NOT NULL,
                    `subcategoryId` INTEGER,
                    `subcategoryNameSnapshot` TEXT NOT NULL,
                    `reasonText` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `source` TEXT NOT NULL,
                    `smsSender` TEXT NOT NULL,
                    `smsHash` TEXT NOT NULL,
                    `debugSmsRedacted` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `isRentalRelated` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `accountId` INTEGER,
                    `institutionId` TEXT NOT NULL,
                    `currency` TEXT NOT NULL,
                    `isInternalTransfer` INTEGER NOT NULL,
                    `linkedTransferId` INTEGER
                )
                """.trimIndent()
            )
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_timestampEpochMillis` ON `transactions` (`timestampEpochMillis`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_referenceNumber` ON `transactions` (`referenceNumber`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_smsHash` ON `transactions` (`smsHash`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_status` ON `transactions` (`status`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_institutionId` ON `transactions` (`institutionId`)")

            s.execSQL("CREATE TABLE IF NOT EXISTS `income_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_income_categories_name` ON `income_categories` (`name`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `expense_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expense_categories_name` ON `expense_categories` (`name`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `expense_subcategories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryId` INTEGER NOT NULL, `name` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, FOREIGN KEY(`categoryId`) REFERENCES `expense_categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_subcategories_categoryId` ON `expense_subcategories` (`categoryId`)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expense_subcategories_categoryId_name` ON `expense_subcategories` (`categoryId`, `name`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `recipients` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `normalizedName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `totalSent` REAL NOT NULL, `transactionCount` INTEGER NOT NULL, `lastTransactionAt` INTEGER NOT NULL, `notes` TEXT NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recipients_normalizedName` ON `recipients` (`normalizedName`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `senders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `normalizedName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `totalReceived` REAL NOT NULL, `transactionCount` INTEGER NOT NULL, `lastTransactionAt` INTEGER NOT NULL, `preferredIncomeCategoryId` INTEGER, `notes` TEXT NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_senders_normalizedName` ON `senders` (`normalizedName`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `reason_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `recipientKey` TEXT NOT NULL, `recipientDisplayName` TEXT NOT NULL, `categoryId` INTEGER NOT NULL, `categoryName` TEXT NOT NULL, `subcategoryId` INTEGER, `subcategoryName` TEXT NOT NULL, `reasonText` TEXT NOT NULL, `usageCount` INTEGER NOT NULL, `lastUsedAt` INTEGER NOT NULL)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_reason_history_recipientKey` ON `reason_history` (`recipientKey`)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reason_history_recipientKey_categoryId_subcategoryId_reasonText` ON `reason_history` (`recipientKey`, `categoryId`, `subcategoryId`, `reasonText`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `tenants` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `unitLabel` TEXT NOT NULL, `expectedMonthlyRent` REAL NOT NULL, `startEthYear` INTEGER NOT NULL, `startEthMonth` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_tenants_name` ON `tenants` (`name`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `rental_payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `tenantId` INTEGER NOT NULL, `ethiopianYear` INTEGER NOT NULL, `ethiopianMonth` INTEGER NOT NULL, `expectedAmount` REAL NOT NULL, `paidAmount` REAL NOT NULL, `paymentDateMillis` INTEGER, `paymentDateText` TEXT NOT NULL, `transactionId` INTEGER, `status` TEXT NOT NULL, `source` TEXT NOT NULL, `notes` TEXT NOT NULL, FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_rental_payments_tenantId` ON `rental_payments` (`tenantId`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_rental_payments_ethiopianYear_ethiopianMonth` ON `rental_payments` (`ethiopianYear`, `ethiopianMonth`)")
            s.execSQL("CREATE TABLE IF NOT EXISTS `reports` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `reportType` TEXT NOT NULL, `calendarSystem` TEXT NOT NULL, `periodLabel` TEXT NOT NULL, `startMillis` INTEGER NOT NULL, `endMillis` INTEGER NOT NULL, `filePath` TEXT NOT NULL, `rowCount` INTEGER NOT NULL, `generatedAt` INTEGER NOT NULL)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_reports_generatedAt` ON `reports` (`generatedAt`)")
            s.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `user_preferences` (
                    `id` INTEGER NOT NULL,
                    `themeMode` TEXT NOT NULL,
                    `calendarSystem` TEXT NOT NULL,
                    `language` TEXT NOT NULL,
                    `currencyCode` TEXT NOT NULL,
                    `openingTrackedBalance` REAL NOT NULL,
                    `smsAutoDetectEnabled` INTEGER NOT NULL,
                    `notificationsEnabled` INTEGER NOT NULL,
                    `lastSmsSyncMillis` INTEGER NOT NULL,
                    `latestCbeBalance` REAL,
                    `latestCbeBalanceTimestamp` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            s.execSQL("INSERT INTO accounts VALUES (1, 'cbe', 'Commercial Bank of Ethiopia', 'BANK', 'CBE Main', 'SAVINGS', '1********6587', 296.70, 'ETB', 'BANK_REPORTED', 1765300000000, 'ACTIVE', 1, 1, 0.0, 1765000000000)")
            s.execSQL("INSERT INTO user_preferences VALUES (1, 'SYSTEM', 'ETHIOPIAN', 'BILINGUAL', 'ETB', 0.0, 1, 1, 1765300000000, 296.70, 1765300000000)")
            s.execSQL("INSERT INTO expense_categories VALUES (1, 'የምግብ', 1, 1)")
            s.execSQL(
                """
                INSERT INTO transactions VALUES (
                    1, 'FT9001', 'EXPENSE', 'TRANSFER', 500.0, 500.0, 500.0, 0.0, 0.0, 0.0,
                    '1********6587', '1********1668', 'CBE', 'Medina', 'medina',
                    1765300000000, '2025-12-08', '14:00', 2018, 3, 29, 296.70,
                    1, 'የምግብ', NULL, '', 'Groceries', '', 'CBE_SMS', 'CBE', 'hash9001', '', 'CONFIRMED', 0, 1765300000000,
                    1, 'cbe', 'ETB', 0, NULL
                )
                """.trimIndent()
            )
            s.version = 5
        }

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedRepo = FinanceRepository(migratedDb)
            val accounts = migratedRepo.getAllAccountsOnce()
            val txs = migratedRepo.getAllTransactionsOnce()
            val prefs = migratedRepo.getPreferencesOnce()
            val cats = migratedRepo.getAllExpenseCategoriesOnce()

            assertEquals(1, accounts.size)
            assertEquals(296.70, accounts.first().currentBalance ?: -1.0, 0.001)
            assertEquals(1, txs.size)
            assertEquals("Groceries", txs.first().reasonText)
            assertEquals(0L, txs.first().reasonSkippedAt)
            assertEquals(1, cats.size)
            assertEquals("የምግብ", cats.first().name)
            assertFalse(prefs.hasCompletedReasonOnboarding)
            assertTrue(prefs.askTransactionReasonEnabled)
            // Already-categorized row MUST NOT appear in pending reasons queue
            assertTrue(migratedRepo.getPendingReasonsOnce().isEmpty())
        } finally {
            migratedDb.close()
            File(dbFile.path).delete()
        }
    }
}
