package com.example

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.AccountType
import com.example.data.db.AdditionalRecordEntity
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportType
import com.example.data.db.TenantEntity
import com.example.data.db.ThemeMode
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.excel.ExcelReportBuilder
import com.example.excel.ExportTypeFilter
import com.example.excel.XlsxWorkbookWriter
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdditionalRecordsAndExcelRobolectricTest {

    private lateinit var context: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FinanceRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun readZipXml(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    out[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        return out
    }

    private fun epochMillisOf(year: Int, monthZeroBased: Int, day: Int): Long =
        Calendar.getInstance().apply {
            set(year, monthZeroBased, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun `MIGRATION_6_7 creates additional_records table and preserves all v6 data`() {
        val dbName = "migration_6_7_test.db"
        context.deleteDatabase(dbName)
        var capturedDb: SupportSQLiteDatabase? = null

        val v6Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `accounts` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `institutionId` TEXT NOT NULL, `institutionName` TEXT NOT NULL,
                                `institutionKind` TEXT NOT NULL, `nickname` TEXT NOT NULL,
                                `accountType` TEXT NOT NULL, `maskedAccountNumber` TEXT NOT NULL,
                                `currentBalance` REAL, `currency` TEXT NOT NULL,
                                `balanceSource` TEXT NOT NULL, `lastSyncedAt` INTEGER NOT NULL,
                                `accountStatus` TEXT NOT NULL, `includeInTotal` INTEGER NOT NULL,
                                `isPrimary` INTEGER NOT NULL, `openingBalance` REAL NOT NULL,
                                `createdAt` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `transactions` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `referenceNumber` TEXT NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO accounts VALUES (
                                1, 'cbe', 'Commercial Bank of Ethiopia', 'BANK', 'Primary',
                                'SAVINGS', '1000****1234', 45000.50, 'ETB', 'BANK_REPORTED',
                                1700000000000, 'ACTIVE', 1, 1, 0.0, 1700000000000
                            )
                            """.trimIndent()
                        )
                        db.execSQL("INSERT INTO transactions VALUES (1, 'FT26TEST01')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        capturedDb = v6Helper.writableDatabase
        AppDatabase.MIGRATION_6_7.migrate(capturedDb)

        // Verify v6 rows untouched
        capturedDb.query("SELECT currentBalance, institutionId FROM accounts WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(45000.50, c.getDouble(0), 0.001)
            assertEquals("cbe", c.getString(1))
        }
        capturedDb.query("SELECT referenceNumber FROM transactions WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("FT26TEST01", c.getString(0))
        }

        // Verify additional_records table exists and accepts inserts
        capturedDb.execSQL(
            """
            INSERT INTO additional_records (
                recordType, reasonsEncoded, primaryCategory, counterpartyName, amount, currency,
                calendarSystem, periodYear, periodMonth, transactionDateMillis, institutionId,
                institutionName, accountId, linkedTransactionId, notes, createdAt, updatedAt
            ) VALUES (
                'INCOME', 'Rental Income (የቤት ኪራይ)', 'Rental Income (የቤት ኪራይ)', 'Tenant A',
                15000.0, 'ETB', 'ETHIOPIAN', 2019, 2, 1760000000000, 'cbe',
                'Commercial Bank of Ethiopia', 1, NULL, 'Tikimt rent', 1760000000000, 1760000000000
            )
            """.trimIndent()
        )
        capturedDb.query("SELECT COUNT(*) FROM additional_records").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }

        // Verify all 5 indices exist
        val indexNames = mutableSetOf<String>()
        capturedDb.query("PRAGMA index_list('additional_records')").use { c ->
            while (c.moveToNext()) indexNames.add(c.getString(1))
        }
        assertTrue(indexNames.contains("index_additional_records_recordType"))
        assertTrue(indexNames.contains("index_additional_records_transactionDateMillis"))
        assertTrue(indexNames.contains("index_additional_records_accountId"))
        assertTrue(indexNames.contains("index_additional_records_linkedTransactionId"))
        assertTrue(indexNames.contains("index_additional_records_calendarSystem_periodYear_periodMonth"))

        v6Helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `CRUD with single and multi-reason encoding plus safe account and transaction unlinking`() = runTest {
        repo.ensureDefaultsSeeded()
        val acctId = repo.saveAccount(
            AccountEntity(
                institutionId = "telebirr",
                institutionName = "Telebirr",
                institutionKind = "WALLET",
                nickname = "My Telebirr",
                accountType = AccountType.MOBILE_WALLET,
                currency = "ETB",
                currentBalance = 2000.0,
                balanceSource = BalanceSource.BANK_REPORTED,
                accountStatus = AccountStatus.ACTIVE
            )
        )
        val txId = db.transactionDao().insert(
            TransactionEntity(
                type = TransactionType.INCOME,
                amount = 10000.0,
                counterpartyName = "Tenant Abebe",
                timestampEpochMillis = epochMillisOf(2026, Calendar.OCTOBER, 20),
                referenceNumber = "TB-RENT-1",
                status = TransactionStatus.CONFIRMED,
                source = TransactionSource.MANUAL,
                accountId = acctId,
                institutionId = "telebirr",
                bankName = "Telebirr"
            )
        )

        val insertedId = repo.saveAdditionalRecord(
            AdditionalRecordEntity(
                recordType = TransactionType.INCOME,
                reasonsEncoded = AdditionalRecordEntity.encodeReasons(
                    listOf("Rental Income (የቤት ኪራይ)", "Business Income", "rental income (የቤት ኪራይ)")
                ),
                counterpartyName = "Tenant Abebe",
                amount = 10000.0,
                currency = "ETB",
                calendarSystem = CalendarSystem.ETHIOPIAN,
                periodYear = 2019,
                periodMonth = 2, // Tikimt
                transactionDateMillis = epochMillisOf(2026, Calendar.OCTOBER, 20),
                institutionId = "telebirr",
                institutionName = "Telebirr",
                accountId = acctId,
                linkedTransactionId = txId,
                notes = "October / Tikimt rent"
            )
        )
        assertTrue(insertedId > 0L)

        val loaded = repo.getAllAdditionalRecordsOnce().single()
        assertEquals(2, loaded.reasonsList.size) // case-insensitive dedupe worked
        assertTrue(loaded.isRentalRelated)
        assertTrue(loaded.isLinkedToTransaction)

        // Update record
        repo.saveAdditionalRecord(loaded.copy(amount = 12500.0, notes = "Updated rent note"))
        val updated = repo.getAllAdditionalRecordsOnce().single()
        assertEquals(12500.0, updated.amount, 0.001)
        assertEquals("Updated rent note", updated.notes)

        // Unlink transaction & account without deleting the additional record
        repo.deleteTransaction(txId)
        assertNull(repo.getAllAdditionalRecordsOnce().single().linkedTransactionId)

        repo.deleteAccountKeepingTransactions(acctId)
        assertNull(repo.getAllAdditionalRecordsOnce().single().accountId)

        // Delete additional record
        repo.deleteAdditionalRecord(insertedId)
        assertTrue(repo.getAllAdditionalRecordsOnce().isEmpty())
    }

    @Test
    fun `anti-double-count filtering and xlsx Additional Records 10-column parity`() = runTest {
        repo.ensureDefaultsSeeded()
        val cbeId = 10L
        val teleId = 20L
        val accounts = listOf(
            AccountEntity(
                id = cbeId,
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                nickname = "CBE Main",
                currentBalance = 50000.0,
                balanceSource = BalanceSource.BANK_REPORTED
            ),
            AccountEntity(
                id = teleId,
                institutionId = "telebirr",
                institutionName = "Telebirr",
                institutionKind = "WALLET",
                nickname = "Telebirr",
                currentBalance = 3500.0,
                balanceSource = BalanceSource.BANK_REPORTED
            )
        )

        val oct2026 = epochMillisOf(2026, Calendar.OCTOBER, 15)
        val nov2026 = epochMillisOf(2026, Calendar.NOVEMBER, 15)
        val ledgerTx = listOf(
            TransactionEntity(
                id = 101L,
                type = TransactionType.INCOME,
                amount = 20000.0,
                counterpartyName = "Employer",
                categoryNameSnapshot = "ደመወዝ",
                timestampEpochMillis = oct2026,
                accountId = cbeId,
                institutionId = "cbe",
                bankName = "CBE",
                status = TransactionStatus.CONFIRMED
            ),
            TransactionEntity(
                id = 102L,
                type = TransactionType.EXPENSE,
                amount = 3000.0,
                counterpartyName = "Market",
                categoryNameSnapshot = "የምግብ",
                timestampEpochMillis = oct2026,
                accountId = teleId,
                institutionId = "telebirr",
                bankName = "Telebirr",
                status = TransactionStatus.CONFIRMED
            )
        )

        val additional = listOf(
            // Unlinked Ethiopian income -> MUST be added to totals
            AdditionalRecordEntity(
                id = 1L,
                recordType = TransactionType.INCOME,
                reasonsEncoded = AdditionalRecordEntity.encodeReasons(listOf("Rental Income (የቤት ኪራይ)", "House Rent")),
                counterpartyName = "Tenant Sara",
                amount = 15000.0,
                calendarSystem = CalendarSystem.ETHIOPIAN,
                periodYear = 2019,
                periodMonth = 2, // Tikimt
                transactionDateMillis = oct2026,
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                accountId = cbeId,
                linkedTransactionId = null,
                notes = "Cash rent deposit"
            ),
            // Linked income matching tx #101 -> MUST NOT double-count!
            AdditionalRecordEntity(
                id = 2L,
                recordType = TransactionType.INCOME,
                reasonsEncoded = "Salary (ደመወዝ)",
                counterpartyName = "Employer",
                amount = 20000.0,
                calendarSystem = CalendarSystem.GREGORIAN,
                periodYear = 2026,
                periodMonth = 10, // October
                transactionDateMillis = oct2026,
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                accountId = cbeId,
                linkedTransactionId = 101L,
                notes = "Already in SMS ledger"
            ),
            // Unlinked expense -> MUST be added to expense total
            AdditionalRecordEntity(
                id = 3L,
                recordType = TransactionType.EXPENSE,
                reasonsEncoded = "House Expenses",
                counterpartyName = "Electric Utility",
                amount = 1200.0,
                calendarSystem = CalendarSystem.GREGORIAN,
                periodYear = 2026,
                periodMonth = 10,
                transactionDateMillis = oct2026,
                institutionId = "telebirr",
                institutionName = "Telebirr",
                accountId = teleId,
                notes = "Power bill"
            ),
            // Outside date range (Nov 2026) -> filtered out when scoping to Oct 2026
            AdditionalRecordEntity(
                id = 4L,
                recordType = TransactionType.INCOME,
                reasonsEncoded = "Business Income",
                counterpartyName = "Client X",
                amount = 9000.0,
                calendarSystem = CalendarSystem.GREGORIAN,
                periodYear = 2026,
                periodMonth = 11,
                transactionDateMillis = nov2026,
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                accountId = cbeId
            )
        )

        val tenant = TenantEntity(id = 1L, name = "Tenant Sara", unitLabel = "Floor 2", expectedMonthlyRent = 15000.0)
        val snap = ExcelReportBuilder.buildSnapshotForRange(
            allTransactions = ledgerTx,
            accounts = accounts,
            reportType = ReportType.COMPLETE,
            periodLabel = "Oct 2026",
            startMillis = epochMillisOf(2026, Calendar.OCTOBER, 1),
            endMillis = epochMillisOf(2026, Calendar.OCTOBER, 31),
            calendarSystem = CalendarSystem.ETHIOPIAN,
            additionalRecords = additional + additional.first(), // duplicate id check
            tenants = listOf(tenant)
        )

        // Exact deduplicated & date-scoped count (ids 1, 2, 3)
        assertEquals(3, snap.additionalRecords.size)
        assertEquals(1, snap.linkedAdditionalCount)
        assertEquals(20000.0, snap.ledgerTotalIncome, 0.001)
        assertEquals(15000.0, snap.additionalIncomeTotal, 0.001) // linked #2 excluded!
        assertEquals(35000.0, snap.totalIncome, 0.001)
        assertEquals(3000.0, snap.ledgerTotalExpenses, 0.001)
        assertEquals(1200.0, snap.additionalExpenseTotal, 0.001)
        assertEquals(4200.0, snap.totalExpenses, 0.001)
        assertEquals(30800.0, snap.netCashFlow, 0.001)

        // Bank filter (CBE only)
        val cbeSnap = ExcelReportBuilder.buildSnapshotForRange(
            allTransactions = ledgerTx,
            accounts = accounts,
            periodLabel = "Oct 2026",
            startMillis = epochMillisOf(2026, Calendar.OCTOBER, 1),
            endMillis = epochMillisOf(2026, Calendar.OCTOBER, 31),
            bankFilterAccountId = cbeId,
            additionalRecords = additional
        )
        assertEquals(2, cbeSnap.additionalRecords.size)
        assertEquals(35000.0, cbeSnap.totalIncome, 0.001)
        assertEquals(0.0, cbeSnap.totalExpenses, 0.001)

        // Type filter (TRANSFERS excludes income/expense additional records)
        val xferSnap = ExcelReportBuilder.buildSnapshotForRange(
            allTransactions = ledgerTx,
            accounts = accounts,
            periodLabel = "Oct 2026",
            startMillis = epochMillisOf(2026, Calendar.OCTOBER, 1),
            endMillis = epochMillisOf(2026, Calendar.OCTOBER, 31),
            typeFilter = ExportTypeFilter.TRANSFERS,
            additionalRecords = additional
        )
        assertTrue(xferSnap.additionalRecords.isEmpty())

        // Write actual .xlsx workbook and inspect XML
        val baos = ByteArrayOutputStream()
        val exportRes = XlsxWorkbookWriter.writeSnapshot(baos, snap)
        assertEquals(7, exportRes.sheetCount) // 6 standard + Additional Records

        val xmlMap = readZipXml(baos.toByteArray())
        val workbookXml = xmlMap["xl/workbook.xml"]!!
        assertTrue(workbookXml.contains("""name="Additional Records""""))

        val summaryXml = xmlMap["xl/worksheets/sheet1.xml"]!!
        assertTrue(summaryXml.contains("<v>35000.00</v>")) // B2 Total Income
        assertTrue(summaryXml.contains("<v>4200.00</v>"))  // B3 Total Expenses
        assertTrue(summaryXml.contains("<f>B2-B3</f><v>30800.00</v>")) // B4 Net Cash Flow
        assertTrue(summaryXml.contains("Ledger vs. Additional Records Breakdown"))

        val addSheetXml = xmlMap["xl/worksheets/sheet7.xml"]!!
        val expectedHeaders = listOf(
            "Record ID", "Transaction Type", "Category / Reason", "Payer / Recipient",
            "Month", "Year", "Transaction Date", "Amount", "Bank / Wallet", "Notes"
        )
        expectedHeaders.forEach { header ->
            assertTrue("Missing header: $header", addSheetXml.contains(header))
        }
        assertTrue(addSheetXml.contains("ySplit=\"1\"")) // Frozen header row
        assertTrue(addSheetXml.contains("""<autoFilter ref="A1:J"""))
        assertTrue(addSheetXml.contains("ጥቅምት")) // Ethiopian month
        assertTrue(addSheetXml.contains("October")) // Gregorian month
        assertTrue(addSheetXml.contains("[Linked to Tx #101]"))
        assertTrue(addSheetXml.contains("SUMIFS("))
        assertTrue(addSheetXml.contains("SUM(H2:H4)"))
        assertTrue(addSheetXml.contains("<v>15000.00</v>"))
        assertTrue(addSheetXml.contains("<v>1200.00</v>"))
    }

    @Test
    fun `JSON backup round-trip persists additional records and supports legacy backups`() = runTest {
        repo.ensureDefaultsSeeded()
        val acctId = repo.saveAccount(
            AccountEntity(
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                nickname = "CBE",
                currentBalance = 12000.0,
                balanceSource = BalanceSource.BANK_REPORTED
            )
        )
        repo.saveAdditionalRecord(
            AdditionalRecordEntity(
                recordType = TransactionType.EXPENSE,
                reasonsEncoded = "Transportation || Fuel",
                counterpartyName = "Gas Station",
                amount = 850.0,
                calendarSystem = CalendarSystem.ETHIOPIAN,
                periodYear = 2019,
                periodMonth = 3,
                transactionDateMillis = epochMillisOf(2026, Calendar.NOVEMBER, 12),
                institutionId = "cbe",
                institutionName = "Commercial Bank of Ethiopia",
                accountId = acctId,
                notes = "Weekly commute"
            )
        )

        val backupJson = repo.exportBackupJson()
        val parsed = JSONObject(backupJson)
        assertTrue(parsed.has("additionalRecords"))
        assertEquals(1, parsed.getJSONArray("additionalRecords").length())

        val restoreRes = repo.restoreBackupJson(backupJson, replaceExisting = true)
        assertEquals(1, restoreRes.additionalRecordsRestored)
        val restored = repo.getAllAdditionalRecordsOnce().single()
        assertEquals(850.0, restored.amount, 0.001)
        assertEquals(listOf("Transportation", "Fuel"), restored.reasonsList)
        assertNotNull(restored.accountId)

        // Legacy backup without additionalRecords key still restores cleanly
        parsed.remove("additionalRecords")
        val legacyRes = repo.restoreBackupJson(parsed.toString(), replaceExisting = true)
        assertEquals(0, legacyRes.additionalRecordsRestored)
        assertTrue(repo.getAllAdditionalRecordsOnce().isEmpty())
    }

    @Test
    fun `default theme mode is SYSTEM and persists LIGHT and DARK preferences`() = runTest {
        repo.ensureDefaultsSeeded()
        assertEquals(ThemeMode.SYSTEM, repo.getPreferencesOnce().themeMode)

        repo.updatePreferences { it.copy(themeMode = ThemeMode.LIGHT) }
        assertEquals(ThemeMode.LIGHT, repo.getPreferencesOnce().themeMode)

        repo.updatePreferences { it.copy(themeMode = ThemeMode.DARK) }
        assertEquals(ThemeMode.DARK, repo.getPreferencesOnce().themeMode)
    }
}
