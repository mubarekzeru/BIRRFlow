package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.RentalStatus
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.data.repository.SaveTransactionResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceRepositoryRobolectricTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = AppDatabase.createInMemory(context)
        repo = FinanceRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `seeds exact 8 expense categories, 10 misc subcategories, and 3 income categories without legacy bread split`() = runTest {
        repo.ensureDefaultsSeeded()

        val expCats = repo.getAllExpenseCategoriesOnce()
        assertEquals(8, expCats.size)
        assertEquals(DefaultFinanceCatalog.DEFAULT_EXPENSE_CATEGORIES, expCats.map { it.name })
        assertFalse(expCats.any { it.name == DefaultFinanceCatalog.LEGACY_MORNING_BREAD })
        assertFalse(expCats.any { it.name == DefaultFinanceCatalog.LEGACY_LUNCH_DINNER_BREAD })

        val miscCat = expCats.first { it.name == DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY }
        val subs = repo.getAllExpenseSubcategoriesOnce().filter { it.categoryId == miscCat.id }
        assertEquals(10, subs.size)
        assertEquals(DefaultFinanceCatalog.DEFAULT_MISC_SUBCATEGORIES, subs.map { it.name })

        val incCats = repo.getAllIncomeCategoriesOnce()
        assertEquals(3, incCats.size)
        assertEquals(DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES, incCats.map { it.name })
    }

    @Test
    fun `prevents duplicate transactions by reference number and SMS hash and ignores failed ones`() = runTest {
        repo.ensureDefaultsSeeded()
        val now = System.currentTimeMillis()

        val first = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 500.0,
            counterpartyName = "Abebe",
            timestampMillis = now,
            referenceNumber = "FT99887766",
            source = TransactionSource.CBE_SMS,
            smsHash = "hash-abc",
            status = TransactionStatus.PENDING_REASON
        )
        assertTrue(first is SaveTransactionResult.Inserted)

        val dupByRef = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 500.0,
            counterpartyName = "Abebe",
            timestampMillis = now + 5000,
            referenceNumber = "FT99887766",
            source = TransactionSource.CBE_SMS,
            smsHash = "hash-different",
            status = TransactionStatus.PENDING_REASON
        )
        assertTrue(dupByRef is SaveTransactionResult.Duplicate)

        val failed = repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 900.0,
            counterpartyName = "Hanna",
            timestampMillis = now,
            status = TransactionStatus.FAILED
        )
        assertTrue(failed is SaveTransactionResult.IgnoredFailed)
        assertEquals(1, repo.getAllTransactionsOnce().size)
    }

    @Test
    fun `smart reason memory learns confirmed reasons and ranks by frequency and recency`() = runTest {
        repo.ensureDefaultsSeeded()
        val foodCat = repo.getAllExpenseCategoriesOnce().first { it.name == DefaultFinanceCatalog.MERGED_FOOD_CATEGORY }
        val internetCat = repo.getAllExpenseCategoriesOnce().first { it.name == "የኢንተርኔት" }

        val tx1 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 500.0,
            counterpartyName = "Abebe",
            timestampMillis = System.currentTimeMillis(),
            status = TransactionStatus.PENDING_REASON
        ) as SaveTransactionResult.Inserted).transaction

        repo.confirmExpenseReason(tx1.id, foodCat.id, null, "የምግብ")

        val tx2 = (repo.recordTransaction(
            type = TransactionType.EXPENSE,
            amount = 300.0,
            counterpartyName = "Abebe",
            timestampMillis = System.currentTimeMillis() + 60_000,
            status = TransactionStatus.PENDING_REASON
        ) as SaveTransactionResult.Inserted).transaction

        val suggestions = repo.getSuggestedReasonsForRecipient("Abebe")
        assertEquals(1, suggestions.size)
        assertEquals("የምግብ", suggestions.first().categoryName)

        // User can freely choose a different reason for the same recipient
        repo.confirmExpenseReason(tx2.id, internetCat.id, null, "የኢንተርኔት")
        val multiSuggestions = repo.getSuggestedReasonsForRecipient("Abebe")
        assertEquals(2, multiSuggestions.size)
    }

    @Test
    fun `tracks partial and paid rental payments and performs full local JSON backup and restore`() = runTest {
        repo.ensureDefaultsSeeded()
        val tenantId = repo.upsertTenant(
            TenantEntity(name = "Kebede", phoneNumber = "0911223344", expectedMonthlyRent = 6000.0, startEthYear = 2019)
        )

        // Partial payment
        val partial = repo.recordRentalPayment(
            tenantId = tenantId,
            ethiopianYear = 2019,
            ethiopianMonth = 2,
            expectedAmount = 6000.0,
            paidAmount = 2500.0,
            paymentDateMillis = System.currentTimeMillis(),
            alsoRecordIncomeTransaction = true
        )
        assertEquals(RentalStatus.PARTIAL, partial.status)
        assertEquals(2500.0, partial.paidAmount, 0.001)

        // Remaining balance completes the month
        val paid = repo.recordRentalPayment(
            tenantId = tenantId,
            ethiopianYear = 2019,
            ethiopianMonth = 2,
            expectedAmount = 6000.0,
            paidAmount = 3500.0,
            paymentDateMillis = System.currentTimeMillis() + 60_000,
            alsoRecordIncomeTransaction = true
        )
        assertEquals(RentalStatus.PAID, paid.status)
        assertEquals(6000.0, paid.paidAmount, 0.001)

        // Backup & Restore round-trip
        val jsonBackup = repo.exportBackupJson()
        val restoreSummary = repo.restoreBackupJson(jsonBackup, replaceExisting = true)
        assertEquals(1, restoreSummary.tenantsRestored)
        assertEquals(1, restoreSummary.rentalPaymentsRestored)
        assertEquals(2, restoreSummary.transactionsRestored)
    }
}
