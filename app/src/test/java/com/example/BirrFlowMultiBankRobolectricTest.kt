package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.catalog.InstitutionKind
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.AccountType
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportType
import com.example.data.db.ThemeMode
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.domain.PortfolioCalculator
import com.example.excel.XlsxWorkbookWriter
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import com.example.sms.SmsProcessingOutcome
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BirrFlowMultiBankRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var processor: CbeSmsProcessor

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context = app
        db = AppDatabase.createInMemory(context)
        repo = FinanceRepository(db)
        processor = CbeSmsProcessor(context, repo, ExpenseNotificationManager(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `fresh installation starts completely empty with zero demo accounts, zero transactions, and SYSTEM theme`() = runTest {
        repo.ensureDefaultsSeeded()

        val accounts = repo.getAllAccountsOnce()
        val transactions = repo.getAllTransactionsOnce()
        val prefs = repo.getPreferencesOnce()
        val portfolio = PortfolioCalculator.calculate(accounts, transactions, prefs)

        assertEquals(0, accounts.size)
        assertEquals(0, transactions.size)
        assertTrue(portfolio.currencyTotals.isEmpty())
        assertEquals(0.0, portfolio.totalIncome, 0.001)
        assertEquals(0.0, portfolio.totalExpenses, 0.001)
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
    }

    @Test
    fun `multi-account portfolio sums active included accounts per currency without mixing ETB and USD`() = runTest {
        repo.ensureDefaultsSeeded()

        repo.saveAccount(
            AccountEntity(
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                institutionKind = InstitutionKind.BANK,
                nickname = "CBE Salary",
                currentBalance = 12_500.00,
                currency = "ETB",
                balanceSource = BalanceSource.BANK_REPORTED,
                includeInTotal = true,
                accountStatus = AccountStatus.ACTIVE,
                isPrimary = true
            )
        )
        repo.saveAccount(
            AccountEntity(
                institutionId = "telebirr",
                institutionName = "Telebirr",
                institutionKind = InstitutionKind.WALLET,
                nickname = "Telebirr Daily",
                accountType = AccountType.MOBILE_WALLET,
                currentBalance = 1_450.50,
                currency = "ETB",
                balanceSource = BalanceSource.BANK_REPORTED,
                includeInTotal = true,
                accountStatus = AccountStatus.ACTIVE
            )
        )
        // Excluded account MUST NOT be counted in total
        repo.saveAccount(
            AccountEntity(
                institutionId = "awash",
                institutionName = "Awash Bank",
                institutionKind = InstitutionKind.BANK,
                nickname = "Awash Emergency (Excluded)",
                currentBalance = 50_000.00,
                currency = "ETB",
                balanceSource = BalanceSource.MANUAL,
                includeInTotal = false,
                accountStatus = AccountStatus.ACTIVE
            )
        )
        // Hidden account MUST NOT be counted in total
        repo.saveAccount(
            AccountEntity(
                institutionId = "dashen",
                institutionName = "Dashen Bank",
                institutionKind = InstitutionKind.BANK,
                nickname = "Dashen Old (Hidden)",
                currentBalance = 9_999.00,
                currency = "ETB",
                balanceSource = BalanceSource.MANUAL,
                includeInTotal = true,
                accountStatus = AccountStatus.HIDDEN
            )
        )
        // USD account MUST be reported separately and NEVER added to ETB total
        repo.saveAccount(
            AccountEntity(
                institutionId = "boa",
                institutionName = "Bank of Abyssinia",
                institutionKind = InstitutionKind.BANK,
                nickname = "BoA Diaspora USD",
                currentBalance = 420.00,
                currency = "USD",
                balanceSource = BalanceSource.MANUAL,
                includeInTotal = true,
                accountStatus = AccountStatus.ACTIVE
            )
        )

        val portfolio = PortfolioCalculator.calculate(
            repo.getAllAccountsOnce(),
            repo.getAllTransactionsOnce(),
            repo.getPreferencesOnce()
        )

        assertEquals(2, portfolio.currencyTotals.size)
        val etb = portfolio.currencyTotals.first { it.currency == "ETB" }
        val usd = portfolio.currencyTotals.first { it.currency == "USD" }

        assertEquals(13_950.50, etb.totalBalance, 0.001)
        assertEquals(12_500.00, etb.bankTotal, 0.001)
        assertEquals(1_450.50, etb.walletTotal, 0.001)
        assertEquals(2, etb.accountCount)

        assertEquals(420.00, usd.totalBalance, 0.001)
        assertEquals(1, usd.accountCount)
        assertEquals(3, portfolio.includedAccountCount)
    }

    @Test
    fun `internal own-account transfer is auto-detected and excluded from consolidated income, expenses, analytics, and Excel`() = runTest {
        repo.ensureDefaultsSeeded()

        val cbeOutSms =
            "Dear Mubarek Zeru You have successfully transferred ETB 5,000.00 from account 1********6587 to account 1********9999 (Telebirr Topup). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 5,000.00. Your current balance is ETB 10,000.00. Thanks for Banking with CBE."
        val telebirrInSms =
            "Dear customer, You have received ETB 5,000.00 from Commercial Bank of Ethiopia on 12/04/2026 11:02:00. Transaction number is TB55443322. Your current E-Money Account balance is ETB 6,250.00. telebirr"
        val realExpenseSms =
            "Dear customer, You have transferred ETB 350.00 to Cafe Tomoca. Transaction number: TB99112233. Your current E-Money Account balance is ETB 5,900.00. telebirr"

        val t0 = 1_765_500_000_000L
        val r1 = processor.processIncomingSms("CBE", cbeOutSms, t0)
        val r2 = processor.processIncomingSms("127", telebirrInSms, t0 + 90_000L) // 1.5 min later
        val r3 = processor.processIncomingSms("127", realExpenseSms, t0 + 600_000L)

        assertTrue(r1 is SmsProcessingOutcome.Recorded)
        assertTrue(r2 is SmsProcessingOutcome.Recorded)
        assertTrue(r3 is SmsProcessingOutcome.Recorded)

        val allTx = repo.getAllTransactionsOnce()
        val accounts = repo.getAllAccountsOnce()
        assertEquals(3, allTx.size)
        assertEquals(2, accounts.size)

        // Both legs of the 5,000 ETB transfer must be linked as internal transfers
        val internalLegs = allTx.filter { it.isInternalTransfer }
        assertEquals(2, internalLegs.size)
        assertNotNull(internalLegs[0].linkedTransferId)
        assertNotNull(internalLegs[1].linkedTransferId)

        // Portfolio balances remain exact bank-reported balances: CBE 10,000 + Telebirr 5,900 = 15,900 ETB
        val portfolio = PortfolioCalculator.calculate(accounts, allTx, repo.getPreferencesOnce())
        assertEquals(15_900.00, portfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)
        // Consolidated Income = 0, Consolidated Expenses = 350 (the 5,000 internal transfer is excluded!)
        assertEquals(0.0, portfolio.totalIncome, 0.001)
        assertEquals(350.00, portfolio.totalExpenses, 0.001)
        assertEquals(1, portfolio.internalTransferCount)

        // AnalyticsEngine with default excludeInternalTransfers = true excludes the 5,000 transfer
        val analytics = AnalyticsEngine.analyze(
            allTx,
            AnalyticsFilter(period = AnalyticsPeriod.ALL_TIME, excludeInternalTransfers = true),
            CalendarSystem.GREGORIAN
        )
        assertEquals(0.0, analytics.totalIncome, 0.001)
        assertEquals(350.00, analytics.totalExpenses, 0.001)

        // Excel report summary includes Accounts snapshot and excludes internal transfer from totals
        val baos = ByteArrayOutputStream()
        XlsxWorkbookWriter.writeReport(
            outputStream = baos,
            reportType = ReportType.COMPLETE,
            calendarSystem = CalendarSystem.GREGORIAN,
            periodLabel = "All Time",
            openingTrackedBalance = 0.0,
            transactions = allTx,
            tenants = emptyList(),
            rentalPayments = emptyList(),
            latestCbeBalance = 10_000.00,
            accounts = accounts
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
        assertTrue(summaryXml.contains("Accounts &amp; Digital Wallets Snapshot"))
        assertTrue(summaryXml.contains("<v>350.00</v>"))
    }

    @Test
    fun `per-account authoritative balances stay isolated and older SMS never overwrites newer balance`() = runTest {
        repo.ensureDefaultsSeeded()

        val cbeNewerSms =
            "Dear Mubarek Zeru You have successfully transferred ETB 3,000.00 from account 1********6587 to account 1********1668 (Medina Humed Mohammed). Service charge of ETB 0.00 and VAT(15%) of ETB 0.00 and Disaster Recovery(5%) of ETB 0.00 with total of ETB 3,000.00. Your current balance is ETB 266.70. Thanks for Banking with CBE."
        val cbeOlderSms =
            "Dear Mubarek Zeru You have received ETB 2,200.00 from account 1********1937 (Mohamed Awol Ahmed) to your account 1********6587. Your current balance is ETB 3,795.70. Thanks for Banking with CBE."
        val telebirrSms =
            "Dear customer, You have received ETB 1,000.00 from Hanna Tesfaye. Transaction number: TB11112222. Your current E-Money Account balance is ETB 1,250.00. telebirr"
        val cbeBirrSms =
            "Dear Customer, You have paid ETB 120.00 to Kaldis via CBE Birr. Ref No: CB11112222. Your CBE Birr balance is ETB 480.00."

        // Deliver newer CBE SMS first, then older CBE SMS, then Telebirr & CBE Birr
        processor.processIncomingSms("CBE", cbeNewerSms, 1_765_200_000_000L)
        processor.processIncomingSms("CBE", cbeOlderSms, 1_765_100_000_000L)
        processor.processIncomingSms("127", telebirrSms, 1_765_210_000_000L)
        processor.processIncomingSms("CBEBirr", cbeBirrSms, 1_765_220_000_000L)

        val accounts = repo.getAllAccountsOnce()
        assertEquals(3, accounts.size)

        val cbeAcct = accounts.first { it.institutionId == "cbe" }
        val telebirrAcct = accounts.first { it.institutionId == "telebirr" }
        val cbeBirrAcct = accounts.first { it.institutionId == "cbe_birr" }

        // CBE must keep newer 266.70 (NOT 3,795.70), and Telebirr/CBE Birr stay completely separate
        assertEquals(266.70, cbeAcct.currentBalance ?: -1.0, 0.001)
        assertEquals(1250.00, telebirrAcct.currentBalance ?: -1.0, 0.001)
        assertEquals(480.00, cbeBirrAcct.currentBalance ?: -1.0, 0.001)

        val portfolio = PortfolioCalculator.calculate(accounts, repo.getAllTransactionsOnce(), repo.getPreferencesOnce())
        assertEquals(1996.70, portfolio.primaryCurrencyTotal("ETB")?.totalBalance ?: -1.0, 0.001)
    }

    @Test
    fun `deleting an account preserves all historical transactions intact and unlinks accountId`() = runTest {
        repo.ensureDefaultsSeeded()

        val accountId = repo.saveAccount(
            AccountEntity(
                institutionId = "awash",
                institutionName = "Awash Bank",
                institutionKind = InstitutionKind.BANK,
                nickname = "Awash Checking",
                currentBalance = 8_000.00
            )
        )
        repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 750.00,
            counterpartyName = "Supermarket",
            timestampMillis = 1_765_300_000_000L,
            source = TransactionSource.MANUAL,
            status = TransactionStatus.CONFIRMED,
            accountId = accountId,
            institutionId = "awash",
            bankName = "Awash Bank"
        )

        assertEquals(1, repo.getAllAccountsOnce().size)
        assertEquals(accountId, repo.getAllTransactionsOnce().single().accountId)

        repo.deleteAccountKeepingTransactions(accountId)

        assertEquals(0, repo.getAllAccountsOnce().size)
        val remainingTx = repo.getAllTransactionsOnce()
        assertEquals(1, remainingTx.size)
        assertNull(remainingTx.single().accountId)
        assertEquals(750.00, remainingTx.single().amount, 0.001)
    }

    @Test
    fun `lossless Room migration v4 to v5 migrates existing CBE data into a primary CBE account without data loss`() = runTest {
        val dbName = "birrflow_mig_v4_populated_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        createLegacyV4Database(dbFile, populateCbeData = true)

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        try {
            val migratedRepo = FinanceRepository(migratedDb)
            val accounts = migratedRepo.getAllAccountsOnce()
            val txs = migratedRepo.getAllTransactionsOnce()

            assertEquals(1, accounts.size)
            val primaryCbe = accounts.single()
            assertEquals("cbe", primaryCbe.institutionId)
            assertEquals("Commercial Bank of Ethiopia", primaryCbe.institutionName)
            assertEquals(296.70, primaryCbe.currentBalance ?: -1.0, 0.001)
            assertEquals(BalanceSource.BANK_REPORTED, primaryCbe.balanceSource)
            assertEquals("1********6587", primaryCbe.maskedAccountNumber)
            assertTrue(primaryCbe.isPrimary)

            assertEquals(2, txs.size)
            assertTrue(txs.all { it.accountId == primaryCbe.id && it.institutionId == "cbe" && it.currency == "ETB" })
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `lossless Room migration v4 to v5 on empty database creates zero fake accounts`() = runTest {
        val dbName = "birrflow_mig_v4_empty_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        createLegacyV4Database(dbFile, populateCbeData = false)

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        try {
            val migratedRepo = FinanceRepository(migratedDb)
            assertEquals(0, migratedRepo.getAllAccountsOnce().size)
            assertEquals(0, migratedRepo.getAllTransactionsOnce().size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `theme mode persists across repository instances and multi-account backup restores cleanly`() = runTest {
        repo.ensureDefaultsSeeded()
        repo.updatePreferences { it.copy(themeMode = ThemeMode.DARK) }
        assertEquals(ThemeMode.DARK, FinanceRepository(db).getPreferencesOnce().themeMode)

        val accId = repo.saveAccount(
            AccountEntity(
                institutionId = "telebirr",
                institutionName = "Telebirr",
                institutionKind = InstitutionKind.WALLET,
                nickname = "My Telebirr",
                accountType = AccountType.MOBILE_WALLET,
                currentBalance = 2_100.00,
                balanceSource = BalanceSource.MANUAL
            )
        )
        repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 150.00,
            counterpartyName = "Bakery",
            timestampMillis = 1_765_400_000_000L,
            source = TransactionSource.MANUAL,
            status = TransactionStatus.CONFIRMED,
            accountId = accId,
            institutionId = "telebirr",
            bankName = "Telebirr"
        )

        val backupJson = repo.exportBackupJson()
        val restoreSummary = repo.restoreBackupJson(backupJson, replaceExisting = true)
        assertEquals(1, restoreSummary.transactionsRestored)
        assertEquals(1, repo.getAllAccountsOnce().size)
        assertEquals("telebirr", repo.getAllAccountsOnce().single().institutionId)
        assertEquals(2_100.00, repo.getAllAccountsOnce().single().currentBalance ?: -1.0, 0.001)
        assertEquals(ThemeMode.DARK, repo.getPreferencesOnce().themeMode)
        assertFalse(repo.getAllTransactionsOnce().single().accountId == null)
    }

    /**
     * Builds an authentic SQLite database matching exact AppDatabase schema v4 so Room runs
     * MIGRATION_4_5 and verifies schema integrity against Room's generated v5 schema validator.
     */
    private fun createLegacyV4Database(file: File, populateCbeData: Boolean) {
        val sqlDb = SQLiteDatabase.openOrCreateDatabase(file, null)
        sqlDb.use { s ->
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
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_timestampEpochMillis` ON `transactions` (`timestampEpochMillis`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_referenceNumber` ON `transactions` (`referenceNumber`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_smsHash` ON `transactions` (`smsHash`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_status` ON `transactions` (`status`)")
            s.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")

            s.execSQL("CREATE TABLE IF NOT EXISTS `income_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_income_categories_name` ON `income_categories` (`name`)")

            s.execSQL("CREATE TABLE IF NOT EXISTS `expense_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
            s.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expense_categories_name` ON `expense_categories` (`name`)")

            s.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `expense_subcategories` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `categoryId` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `isDefault` INTEGER NOT NULL,
                    FOREIGN KEY(`categoryId`) REFERENCES `expense_categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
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

            s.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `rental_payments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `tenantId` INTEGER NOT NULL,
                    `ethiopianYear` INTEGER NOT NULL,
                    `ethiopianMonth` INTEGER NOT NULL,
                    `expectedAmount` REAL NOT NULL,
                    `paidAmount` REAL NOT NULL,
                    `paymentDateMillis` INTEGER,
                    `paymentDateText` TEXT NOT NULL,
                    `transactionId` INTEGER,
                    `status` TEXT NOT NULL,
                    `source` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    FOREIGN KEY(`tenantId`) REFERENCES `tenants`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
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

            if (populateCbeData) {
                s.execSQL(
                    """
                    INSERT INTO user_preferences VALUES (1, 'SYSTEM', 'ETHIOPIAN', 'BILINGUAL', 'ETB', 0.0, 1, 1, 0, 296.70, 1765300000000)
                    """.trimIndent()
                )
                s.execSQL(
                    """
                    INSERT INTO transactions VALUES (
                        1, 'FT1001', 'INCOME', 'TRANSFER', 2200.0, 2200.0, 2200.0, 0.0, 0.0, 0.0,
                        '1********1937', '1********6587', 'CBE', 'Mohamed Awol Ahmed', 'mohamed awol ahmed',
                        1765100000000, '2025-12-06', '10:00', 2018, 3, 27, 3795.70,
                        NULL, '', NULL, '', '', '', 'CBE_SMS', 'CBE', 'hash1', '', 'CONFIRMED', 0, 1765100000000
                    )
                    """.trimIndent()
                )
                s.execSQL(
                    """
                    INSERT INTO transactions VALUES (
                        2, 'FT1002', 'EXPENSE', 'DEBIT', 50.0, 50.0, 50.0, 0.0, 0.0, 0.0,
                        '1********6587', '', 'CBE', '', '',
                        1765300000000, '2025-12-08', '14:30', 2018, 3, 29, 296.70,
                        NULL, '', NULL, '', '', '', 'CBE_SMS', 'CBE', 'hash2', '', 'PENDING_REASON', 0, 1765300000000
                    )
                    """.trimIndent()
                )
            } else {
                s.execSQL(
                    """
                    INSERT INTO user_preferences VALUES (1, 'SYSTEM', 'ETHIOPIAN', 'BILINGUAL', 'ETB', 0.0, 1, 1, 0, NULL, 0)
                    """.trimIndent()
                )
            }
            s.version = 4
        }
    }
}
