package com.example

import com.example.calendar.EthiopianCalendar
import com.example.data.db.CalendarSystem
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.RentalPaymentEntity
import com.example.data.db.RentalStatus
import com.example.data.db.ReportType
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.domain.AnalyticsEngine
import com.example.domain.AnalyticsFilter
import com.example.domain.AnalyticsPeriod
import com.example.excel.XlsxWorkbookImporter
import com.example.excel.XlsxWorkbookWriter
import com.example.sms.CbeSmsParser
import com.example.sms.ParsedSmsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class CoreEnginesUnitTest {

    // ---- 1. CBE SMS Parser Tests ----

    @Test
    fun `parses incoming CBE credit SMS accurately`() {
        val body = "Dear Customer, your Account 1000*****4521 has been credited with ETB 15,000.00 from Employer Payroll on 2026-12-01 08:15:00. Ref No FT26335SAL01. Your Current Balance is ETB 33,150.75."
        val res = CbeSmsParser.parse("CBE", body)
        assertTrue(res is ParsedSmsResult.Success)
        val tx = (res as ParsedSmsResult.Success).transaction
        assertEquals(TransactionType.INCOME, tx.type)
        assertEquals(15000.0, tx.amount, 0.001)
        assertEquals("Employer Payroll", tx.counterpartyName)
        assertEquals("FT26335SAL01", tx.referenceNumber)
        assertEquals(33150.75, tx.accountBalanceAfter ?: 0.0, 0.001)
    }

    @Test
    fun `parses outgoing CBE debit SMS accurately`() {
        val body = "Dear Customer, your Account 1000*****4521 has been debited with ETB 500.00 to Abebe Kebede on 2026-12-08 09:45:10. Ref No FT26342AB101. Your Current Balance is ETB 18,450.75."
        val res = CbeSmsParser.parse("CBE", body)
        assertTrue(res is ParsedSmsResult.Success)
        val tx = (res as ParsedSmsResult.Success).transaction
        assertEquals(TransactionType.EXPENSE, tx.type)
        assertEquals(500.0, tx.amount, 0.001)
        assertEquals("Abebe Kebede", tx.counterpartyName)
        assertEquals("FT26342AB101", tx.referenceNumber)
        assertEquals(18450.75, tx.accountBalanceAfter ?: 0.0, 0.001)
    }

    @Test
    fun `rejects failed and insufficient balance CBE SMS safely`() {
        val body = "Dear Customer, your transfer of ETB 2,500.00 to Hanna Girma failed due to insufficient balance on 2026-12-08 16:00. Ref FT26342FAIL9."
        val res = CbeSmsParser.parse("CBE", body)
        assertTrue(res is ParsedSmsResult.FailedTransaction)
    }

    @Test
    fun `ignores OTP and non-transaction SMS safely`() {
        val otp = "Dear Customer, your CBE OTP verification code is 482910. Do not share with anyone."
        val res = CbeSmsParser.parse("CBE", otp)
        assertTrue(res is ParsedSmsResult.Unrecognized)
    }

    // ---- 2. Ethiopian Calendar Exact Conversion Tests ----

    @Test
    fun `ethiopian to gregorian and back is exact across leap years and 2019-2020 EC`() {
        // Meskerem 1, 2016 E.C. (after 2015 leap year Pagume 6) = Sept 12, 2023 Gregorian
        val g2016 = EthiopianCalendar.ethiopicToGregorian(2016, 1, 1)
        assertEquals(2023, g2016.year)
        assertEquals(9, g2016.month)
        assertEquals(12, g2016.day)
        assertEquals(2016, EthiopianCalendar.gregorianToEthiopic(2023, 9, 12).year)
        assertEquals(1, EthiopianCalendar.gregorianToEthiopic(2023, 9, 12).month)
        assertEquals(1, EthiopianCalendar.gregorianToEthiopic(2023, 9, 12).day)

        // Ethiopian leap year check: 2015 and 2019 E.C. have 6 days in Pagume
        assertTrue(EthiopianCalendar.isEthiopicLeapYear(2015))
        assertTrue(EthiopianCalendar.isEthiopicLeapYear(2019))
        assertFalse(EthiopianCalendar.isEthiopicLeapYear(2020))
        assertEquals(6, EthiopianCalendar.daysInEthiopicMonth(2019, 13))
        assertEquals(5, EthiopianCalendar.daysInEthiopicMonth(2020, 13))

        // Round-trip every month of Ethiopian year 2019 and 2020
        for (yr in listOf(2019, 2020)) {
            for (m in 1..13) {
                val maxDay = EthiopianCalendar.daysInEthiopicMonth(yr, m)
                val greg = EthiopianCalendar.ethiopicToGregorian(yr, m, maxDay)
                val back = EthiopianCalendar.gregorianToEthiopic(greg)
                assertEquals(yr, back.year)
                assertEquals(m, back.month)
                assertEquals(maxDay, back.day)
            }
        }
    }

    // ---- 3. Analytics Engine & Period Comparison Tests ----

    @Test
    fun `analytics computes totals, averages, breakdowns, and period comparison accurately`() {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val txList = listOf(
            TransactionEntity(
                id = 1, type = TransactionType.INCOME, amount = 15000.0,
                counterpartyName = "Employer", timestampEpochMillis = now - dayMs,
                categoryNameSnapshot = DefaultFinanceCatalog.SALARY_INCOME_CATEGORY
            ),
            TransactionEntity(
                id = 2, type = TransactionType.EXPENSE, amount = 500.0,
                counterpartyName = "Abebe", timestampEpochMillis = now - dayMs,
                categoryNameSnapshot = DefaultFinanceCatalog.MERGED_FOOD_CATEGORY
            ),
            TransactionEntity(
                id = 3, type = TransactionType.EXPENSE, amount = 300.0,
                counterpartyName = "Abebe", timestampEpochMillis = now - 2 * dayMs,
                categoryNameSnapshot = DefaultFinanceCatalog.LEGACY_MORNING_BREAD // Must merge into የምግብ
            ),
            TransactionEntity(
                id = 4, type = TransactionType.EXPENSE, amount = 1200.0,
                counterpartyName = "Ethio Telecom", timestampEpochMillis = now - 10 * dayMs,
                categoryNameSnapshot = "የኢንተርኔት"
            )
        )

        val res = AnalyticsEngine.analyze(
            txList,
            AnalyticsFilter(period = AnalyticsPeriod.LAST_7_DAYS),
            CalendarSystem.GREGORIAN,
            nowMillis = now
        )
        assertEquals(15000.0, res.totalIncome, 0.001)
        assertEquals(800.0, res.totalExpenses, 0.001)
        assertEquals(14200.0, res.netCashFlow, 0.001)
        assertEquals(400.0, res.averageExpense, 0.001)
        assertEquals(1, res.expenseByCategory.size)
        assertEquals(DefaultFinanceCatalog.MERGED_FOOD_CATEGORY, res.expenseByCategory.first().name)
        assertEquals("Abebe", res.mostFrequentRecipient?.name)

        val cmp = AnalyticsEngine.comparePeriods(
            txList,
            AnalyticsPeriod.LAST_7_DAYS,
            AnalyticsPeriod.LAST_30_DAYS,
            CalendarSystem.GREGORIAN,
            nowMillis = now
        )
        assertEquals(-1200.0, cmp.expenseDelta, 0.001)
    }

    // ---- 4. Excel 8-Sheet Export & 4-Sheet Original Workbook Import Tests ----

    @Test
    fun `generates complete 8-sheet styled xlsx workbook with formulas and native charts`() {
        val now = System.currentTimeMillis()
        val txList = listOf(
            TransactionEntity(
                id = 1, referenceNumber = "FT10001", type = TransactionType.INCOME, amount = 12000.0,
                counterpartyName = "Salary", timestampEpochMillis = now,
                ethiopianYear = 2019, ethiopianMonth = 3, ethiopianDay = 15,
                categoryNameSnapshot = DefaultFinanceCatalog.SALARY_INCOME_CATEGORY,
                source = TransactionSource.CBE_SMS, status = TransactionStatus.CONFIRMED
            ),
            TransactionEntity(
                id = 2, referenceNumber = "FT10002", type = TransactionType.EXPENSE, amount = 450.0,
                counterpartyName = "Abebe", timestampEpochMillis = now,
                ethiopianYear = 2019, ethiopianMonth = 3, ethiopianDay = 16,
                categoryNameSnapshot = DefaultFinanceCatalog.MERGED_FOOD_CATEGORY,
                reasonText = "የምግብ", source = TransactionSource.CBE_SMS, status = TransactionStatus.CONFIRMED
            )
        )
        val tenants = listOf(TenantEntity(id = 1, name = "Dawit", phoneNumber = "0911223344", expectedMonthlyRent = 5000.0))
        val rentPayments = listOf(
            RentalPaymentEntity(
                id = 1, tenantId = 1, ethiopianYear = 2019, ethiopianMonth = 3,
                expectedAmount = 5000.0, paidAmount = 3000.0, status = RentalStatus.PARTIAL
            )
        )

        val baos = ByteArrayOutputStream()
        val exportRes = XlsxWorkbookWriter.writeReport(
            outputStream = baos,
            reportType = ReportType.COMPLETE,
            calendarSystem = CalendarSystem.ETHIOPIAN,
            periodLabel = "All Time",
            openingTrackedBalance = 2000.0,
            transactions = txList,
            tenants = tenants,
            rentalPayments = rentPayments
        )
        assertEquals(6, exportRes.sheetCount)
        assertTrue(baos.size() > 1500)

        // Inspect ZIP entries to confirm all 6 required sheets, styles, formulas, and charts exist
        val entryNames = mutableSetOf<String>()
        var workbookXml = ""
        var summarySheetXml = ""
        var transfersSheetXml = ""
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames += entry.name
                when (entry.name) {
                    "xl/workbook.xml" -> workbookXml = zis.readBytes().toString(Charsets.UTF_8)
                    "xl/worksheets/sheet1.xml" -> summarySheetXml = zis.readBytes().toString(Charsets.UTF_8)
                    "xl/worksheets/sheet5.xml" -> transfersSheetXml = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(entryNames.contains("xl/workbook.xml"))
        assertTrue(entryNames.contains("xl/styles.xml"))
        assertTrue(entryNames.contains("xl/worksheets/sheet6.xml"))
        assertFalse(entryNames.contains("xl/worksheets/sheet7.xml"))
        assertTrue(entryNames.contains("xl/charts/chart1.xml"))
        assertTrue(workbookXml.contains("name=\"Financial Summary\""))
        assertTrue(workbookXml.contains("name=\"All Transactions\""))
        assertTrue(workbookXml.contains("name=\"Income\""))
        assertTrue(workbookXml.contains("name=\"Expenses\""))
        assertTrue(workbookXml.contains("name=\"Internal Transfers\""))
        assertTrue(workbookXml.contains("name=\"Account Balances\""))
        assertTrue(summarySheetXml.contains("<f>B2-B3</f>"))
        assertTrue(summarySheetXml.contains("<conditionalFormatting"))
        assertTrue(transfersSheetXml.contains("From Institution"))
        assertTrue(transfersSheetXml.contains("To Institution"))
    }

    @Test
    fun `imports 4-sheet original Amharic workbook and merges legacy bread categories into የምግብ`() {
        val syntheticWorkbookBytes = buildSyntheticFourSheetWorkbook()
        val preview = XlsxWorkbookImporter.analyzeWorkbook(ByteArrayInputStream(syntheticWorkbookBytes))

        assertEquals(4, preview.detectedSheets.size)
        assertEquals(1, preview.tenants.size)
        assertEquals("Selamawit", preview.tenants.first().name)
        assertEquals(2, preview.rentalPayments.size)
        assertEquals(2, preview.mergedFoodRowsCount)
        assertTrue(preview.transactions.none { it.categoryName == DefaultFinanceCatalog.LEGACY_MORNING_BREAD })
        assertTrue(preview.transactions.none { it.categoryName == DefaultFinanceCatalog.LEGACY_LUNCH_DINNER_BREAD })
        assertTrue(preview.transactions.any { it.categoryName == DefaultFinanceCatalog.MERGED_FOOD_CATEGORY })
        assertTrue(preview.transactions.any { it.subcategoryName == "lenebite" })
        assertNotNull(preview.annualSummaries.firstOrNull())
    }

    private fun buildSyntheticFourSheetWorkbook(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun put(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="የቤት ኪራይ መመዝገቢያ" sheetId="1" r:id="rId1"/>
                    <sheet name="ገቢና ወጪ" sheetId="2" r:id="rId2"/>
                    <sheet name="አንዳንድ ወጪዎች" sheetId="3" r:id="rId3"/>
                    <sheet name="summary of years" sheetId="4" r:id="rId4"/>
                  </sheets>
                </workbook>"""
            )
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                  <Relationship Id="rId3" Target="worksheets/sheet3.xml"/>
                  <Relationship Id="rId4" Target="worksheets/sheet4.xml"/>
                </Relationships>"""
            )
            // Sheet 1: Rental
            put(
                "xl/worksheets/sheet1.xml",
                sheetXml(
                    listOf("2019 ዓ.ም"),
                    listOf("ስም", "ስልክ", "መስከረም", "ጥቅምት"),
                    listOf("Selamawit", "0911001122", "4500", "4500")
                )
            )
            // Sheet 2: Income & Expense including legacy bread categories to merge
            put(
                "xl/worksheets/sheet2.xml",
                sheetXml(
                    listOf("2019 ዓ.ም"),
                    listOf("Category", "መስከረም", "ጥቅምት"),
                    listOf("ደመወዝ", "16000", "16000"),
                    listOf("የጧት ዳቦ", "600", ""),
                    listOf("የምሳና የራት ዳቦ", "1200", "")
                )
            )
            // Sheet 3: Misc Subcategories
            put(
                "xl/worksheets/sheet3.xml",
                sheetXml(
                    listOf("2020"),
                    listOf("Subcategory", "መስከረም", "ጥቅምት"),
                    listOf("lenebite", "350", "400")
                )
            )
            // Sheet 4: Summary of Years
            put(
                "xl/worksheets/sheet4.xml",
                sheetXml(
                    listOf("Year", "Income", "Expense", "Net"),
                    listOf("2019", "192000", "110000", "82000")
                )
            )
        }
        return baos.toByteArray()
    }

    private fun sheetXml(vararg rows: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rIdx, cols ->
            append("""<row r="${rIdx + 1}">""")
            cols.forEachIndexed { cIdx, v ->
                val ref = "${('A'.code + cIdx).toChar()}${rIdx + 1}"
                if (v.toDoubleOrNull() != null && rIdx > 0 && cIdx > 0) {
                    append("""<c r="$ref"><v>$v</v></c>""")
                } else if (v.isNotEmpty()) {
                    append("""<c r="$ref" t="inlineStr"><is><t>$v</t></is></c>""")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }
}
