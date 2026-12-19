package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.AppDatabase
import com.example.data.db.BalanceSource
import com.example.data.db.CalendarSystem
import com.example.data.db.ReportType
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.domain.AnalyticsPeriod
import com.example.domain.InternalTransferEngine
import com.example.excel.ExcelReportBuilder
import com.example.excel.ExportTypeFilter
import kotlinx.coroutines.test.runTest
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

/**
 * Offline verification of bundled Ethiopian bank & wallet logo assets across
 * Accounts, Dashboard, Ledger, Statements, and Excel Preview data pipelines.
 *
 * NOTE: Runs entirely offline using Robolectric + Android Resources (no network).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineLogoVerificationRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun allBundledInstitutionLogosDecodeOfflineViaAndroidResources() {
        val withLogos = EthiopianInstitutionDirectory.ALL_INSTITUTIONS.filter { it.logoResId != null }
        assertEquals(41, withLogos.size)

        withLogos.forEach { inst ->
            val resId = inst.logoResId!!
            val drawable = ContextCompat.getDrawable(context, resId)
            assertNotNull("Drawable failed to load offline for ${inst.id} (${inst.officialName})", drawable)

            val bitmap = BitmapFactory.decodeResource(context.resources, resId)
            assertNotNull("BitmapFactory failed to decode offline PNG for ${inst.id}", bitmap)
            assertTrue("Decoded width must be > 0 for ${inst.id}", bitmap.width > 0)
            assertTrue("Decoded height must be > 0 for ${inst.id}", bitmap.height > 0)
            assertTrue("Resource entry name must start with logo_ for ${inst.id}",
                context.resources.getResourceEntryName(resId).startsWith("logo_"))
        }
    }

    @Test
    fun allInstitutionNamesAndAliasesResolveToSameBundledLogoOffline() {
        val withLogos = EthiopianInstitutionDirectory.ALL_INSTITUTIONS.filter { it.logoResId != null }
        withLogos.forEach { inst ->
            val byOfficial = EthiopianInstitutionDirectory.findByNameOrAlias(inst.officialName)
            assertEquals("officialName lookup mismatch for ${inst.officialName}", inst.id, byOfficial?.id)
            assertEquals("officialName logo mismatch for ${inst.officialName}", inst.logoResId, byOfficial?.logoResId)

            val byShort = EthiopianInstitutionDirectory.findByNameOrAlias(inst.shortName)
            assertEquals("shortName lookup mismatch for ${inst.shortName}", inst.id, byShort?.id)
            assertEquals("shortName logo mismatch for ${inst.shortName}", inst.logoResId, byShort?.logoResId)

            val byId = EthiopianInstitutionDirectory.findById(inst.id)
            assertEquals("id logo mismatch for ${inst.id}", inst.logoResId, byId?.logoResId)
        }
    }

    @Test
    fun accountsDashboardLedgerStatementsAndExcelPreviewResolveOfflineLogos() = runTest {
        val now = System.currentTimeMillis()
        val accounts = listOf(
            acct("cbe", "Commercial Bank of Ethiopia", "BANK", 5000.0, isPrimary = true),
            acct("telebirr", "Telebirr", "WALLET", 1200.0),
            acct("dashen", "Dashen Bank", "BANK", 3400.0),
            acct("awash", "Awash Bank", "BANK", 2100.0),
            acct("boa", "Bank of Abyssinia", "BANK", 1800.0),
            acct("mpesa", "M-PESA Ethiopia", "WALLET", 900.0),
            acct("cbe_birr", "CBE Birr", "WALLET", 450.0),
            acct("oromia", "Oromia Bank", "BANK", 1100.0),
            acct("addis", "Addis International Bank", "BANK", 800.0),
            acct("tsehay", "Tsehay Bank", "BANK", 720.0),
            acct("gadaa", "Gadaa Bank", "BANK", 610.0),
            acct("omo", "Omo Bank", "BANK", 650.0),
            acct("sidama", "Sidama Bank", "BANK", 500.0),
            acct("coopay_ebirr", "COOPay E-Birr", "WALLET", 300.0),
            acct("apollo", "Apollo", "WALLET", 250.0)
        )
        accounts.forEach { db.accountDao().insert(it) }
        val savedAccounts = db.accountDao().getAllOnce()

        // Accounts & Dashboard mini-cards: every account has a decodable offline logo
        savedAccounts.forEach { acct ->
            val inst = EthiopianInstitutionDirectory.findById(acct.institutionId)
                ?: EthiopianInstitutionDirectory.findByNameOrAlias(acct.institutionName)
            assertNotNull("Missing directory match for ${acct.institutionName}", inst)
            val resId = inst!!.logoResId
            assertNotNull("Missing bundled logo for discovered account ${acct.institutionName}", resId)
            assertNotNull("Offline drawable null for ${acct.institutionName}", ContextCompat.getDrawable(context, resId!!))
        }

        // Seed Ledger / Statements / Excel Preview transactions including internal transfer + Other Bank
        val cbe = savedAccounts.first { it.institutionId == "cbe" }
        val telebirr = savedAccounts.first { it.institutionId == "telebirr" }
        val sidama = savedAccounts.first { it.institutionId == "sidama" }
        val txs = listOf(
            TransactionEntity(
                id = 1L,
                accountId = cbe.id,
                institutionId = "cbe",
                bankName = "Commercial Bank of Ethiopia",
                type = TransactionType.EXPENSE,
                amount = 500.0,
                currency = "ETB",
                counterpartyName = "Telebirr Transfer",
                isInternalTransfer = true,
                linkedTransferId = 2L,
                referenceNumber = "FTXFER1",
                timestampEpochMillis = now - 60_000L,
                source = TransactionSource.CBE_SMS,
                status = TransactionStatus.CONFIRMED
            ),
            TransactionEntity(
                id = 2L,
                accountId = telebirr.id,
                institutionId = "telebirr",
                bankName = "Telebirr",
                type = TransactionType.INCOME,
                amount = 500.0,
                currency = "ETB",
                counterpartyName = "CBE Transfer",
                isInternalTransfer = true,
                linkedTransferId = 1L,
                referenceNumber = "FTXFER1",
                timestampEpochMillis = now - 55_000L,
                source = TransactionSource.BANK_SMS,
                status = TransactionStatus.CONFIRMED
            ),
            TransactionEntity(
                id = 3L,
                accountId = sidama.id,
                institutionId = "sidama",
                bankName = "Sidama Bank",
                type = TransactionType.INCOME,
                amount = 2000.0,
                currency = "ETB",
                counterpartyName = "",
                referenceNumber = "SID001",
                timestampEpochMillis = now - 40_000L,
                source = TransactionSource.BANK_SMS,
                status = TransactionStatus.CONFIRMED
            )
        )
        val txById = txs.associateBy { it.id }

        // Statements screen direction lookup
        val dirXfer = InternalTransferEngine.resolveDirection(txs[0], savedAccounts, txById)
        assertEquals("Commercial Bank of Ethiopia", dirXfer.sendingInstitution)
        assertEquals("Telebirr", dirXfer.receivingInstitution)
        assertNotNull(EthiopianInstitutionDirectory.findByNameOrAlias(dirXfer.sendingInstitution)?.logoResId)
        assertNotNull(EthiopianInstitutionDirectory.findByNameOrAlias(dirXfer.receivingInstitution)?.logoResId)

        val dirOther = InternalTransferEngine.resolveDirection(txs[2], savedAccounts, txById)
        assertEquals("Other Bank", dirOther.sendingInstitution)
        assertNull("Other Bank must stay neutral fallback", EthiopianInstitutionDirectory.findByNameOrAlias(dirOther.sendingInstitution))
        assertEquals("Sidama Bank", dirOther.receivingInstitution)
        assertNotNull(EthiopianInstitutionDirectory.findByNameOrAlias(dirOther.receivingInstitution)?.logoResId)

        // Excel Preview snapshot: accountBreakdowns carries explicit institutionId & decodes offline
        val snapshot = ExcelReportBuilder.buildSnapshot(
            allTransactions = txs,
            accounts = savedAccounts,
            reportType = ReportType.COMPLETE,
            period = AnalyticsPeriod.ALL_TIME,
            calendarSystem = CalendarSystem.GREGORIAN,
            currencyCode = "ETB",
            bankFilterAccountId = null,
            typeFilter = ExportTypeFilter.ALL
        )
        assertEquals(savedAccounts.size, snapshot.accountBreakdowns.size)
        snapshot.accountBreakdowns.forEach { breakdown ->
            assertNotNull("Excel breakdown missing institutionId for ${breakdown.institutionName}", breakdown.institutionId)
            val inst = EthiopianInstitutionDirectory.findById(breakdown.institutionId)
            assertNotNull("Excel breakdown failed directory lookup for ${breakdown.institutionId}", inst)
            assertNotNull("Excel breakdown missing offline logo for ${breakdown.institutionName}", inst?.logoResId)
            assertNotNull(
                "Excel breakdown failed offline decode for ${breakdown.institutionName}",
                ContextCompat.getDrawable(context, inst!!.logoResId!!)
            )
        }
        snapshot.filteredTransactions.forEach { tx ->
            val inst = EthiopianInstitutionDirectory.findById(tx.institutionId)
                ?: EthiopianInstitutionDirectory.findByNameOrAlias(tx.bankName)
            assertNotNull("Excel row missing offline logo for ${tx.bankName}", inst?.logoResId)
            assertNotNull(ContextCompat.getDrawable(context, inst!!.logoResId!!))
        }
    }

    private fun acct(
        id: String,
        name: String,
        kind: String,
        balance: Double,
        isPrimary: Boolean = false
    ) = AccountEntity(
        institutionId = id,
        institutionName = name,
        institutionKind = kind,
        nickname = name,
        accountType = if (kind == "WALLET") "MOBILE_WALLET" else "SAVINGS",
        maskedAccountNumber = "1****1234",
        currency = "ETB",
        currentBalance = balance,
        balanceSource = BalanceSource.BANK_REPORTED,
        includeInTotal = true,
        isPrimary = isPrimary,
        accountStatus = AccountStatus.ACTIVE,
        lastSyncedAt = System.currentTimeMillis()
    )
}
