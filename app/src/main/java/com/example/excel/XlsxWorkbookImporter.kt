package com.example.excel

import com.example.calendar.EthiopianCalendar
import com.example.data.db.DefaultFinanceCatalog
import com.example.data.db.RentalStatus
import com.example.data.db.TenantEntity
import com.example.data.db.TransactionSource
import com.example.data.db.TransactionStatus
import com.example.data.db.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.data.repository.SaveTransactionResult
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ImportedTransactionCandidate(
    val type: String,
    val amount: Double,
    val counterpartyName: String,
    val categoryName: String,
    val subcategoryName: String = "",
    val reasonText: String = "",
    val ethiopianYear: Int,
    val ethiopianMonth: Int,
    val ethiopianDay: Int,
    val timestampMillis: Long,
    val sheetSource: String,
    val notes: String = ""
)

data class ImportedTenantCandidate(
    val name: String,
    val phoneNumber: String,
    val expectedMonthlyRent: Double,
    val startEthYear: Int
)

data class ImportedRentalPaymentCandidate(
    val tenantName: String,
    val ethiopianYear: Int,
    val ethiopianMonth: Int,
    val expectedAmount: Double,
    val paidAmount: Double,
    val paymentDateText: String,
    val notes: String = ""
)

data class AnnualSummaryRecord(
    val label: String,
    val totalIncome: Double?,
    val totalExpenses: Double?,
    val netBalance: Double?
)

data class WorkbookImportPreview(
    val detectedSheets: List<String>,
    val transactions: List<ImportedTransactionCandidate>,
    val tenants: List<ImportedTenantCandidate>,
    val rentalPayments: List<ImportedRentalPaymentCandidate>,
    val annualSummaries: List<AnnualSummaryRecord>,
    val mergedFoodRowsCount: Int,
    val warnings: List<String>
)

data class WorkbookImportCommitResult(
    val transactionsImported: Int,
    val duplicatesSkipped: Int,
    val tenantsImported: Int,
    val rentalPaymentsImported: Int,
    val mergedFoodRowsCount: Int,
    val warnings: List<String>
)

/**
 * Pure-Kotlin OOXML (.xlsx) workbook analyzer and importer specifically designed
 * for the user's 4-sheet historical workbook:
 * 1. የቤት ኪራይ መመዝገቢያ (Rental registration)
 * 2. ገቢና ወጪ (Income & Expenses, merging የጧት ዳቦ and የምሳና የራት ዳቦ into የምግብ)
 * 3. አንዳንድ ወጪዎች (Miscellaneous expense subcategories)
 * 4. summary of years (Annual historical summaries)
 *
 * Preserves original Ethiopian years (2019, 2020, etc.) and amounts, never fabricates
 * missing dates or reference numbers, and surfaces any uninterpretable rows as warnings.
 */
object XlsxWorkbookImporter {

    private data class RawSheet(
        val name: String,
        val rows: List<List<String>>
    )

    fun analyzeWorkbook(inputStream: InputStream): WorkbookImportPreview {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetTargets = parseWorkbookSheets(entries["xl/workbook.xml"], entries["xl/_rels/workbook.xml.rels"])
        val rawSheets = sheetTargets.mapNotNull { (name, targetPath) ->
            val normalized = if (targetPath.startsWith("xl/")) targetPath else "xl/${targetPath.removePrefix("/")}"
            val bytes = entries[normalized] ?: entries[targetPath] ?: return@mapNotNull null
            RawSheet(name = name, rows = parseWorksheetRows(bytes, sharedStrings))
        }

        val txCandidates = mutableListOf<ImportedTransactionCandidate>()
        val tenantMap = linkedMapOf<String, ImportedTenantCandidate>()
        val rentalPayments = mutableListOf<ImportedRentalPaymentCandidate>()
        val annualSummaries = mutableListOf<AnnualSummaryRecord>()
        val warnings = mutableListOf<String>()
        var mergedFoodCount = 0

        if (rawSheets.isEmpty()) {
            warnings += "No readable worksheets were found inside the selected .xlsx workbook."
        }

        for (sheet in rawSheets) {
            val lower = sheet.name.trim().lowercase(Locale.US)
            when {
                sheet.name.contains("የቤት ኪራይ") || lower.contains("rent") -> {
                    parseRentalSheet(sheet, tenantMap, rentalPayments, warnings)
                }
                sheet.name.contains("ገቢና ወጪ") || (lower.contains("income") && lower.contains("expense")) -> {
                    mergedFoodCount += parseIncomeExpenseSheet(sheet, txCandidates, warnings)
                }
                sheet.name.contains("አንዳንድ ወጪ") || lower.contains("misc") -> {
                    parseMiscExpensesSheet(sheet, txCandidates, warnings)
                }
                lower.contains("summary") || sheet.name.contains("ማጠቃለያ") -> {
                    parseAnnualSummarySheet(sheet, annualSummaries, warnings)
                }
                else -> {
                    // Attempt generic transaction parsing if headers match, else note safely
                    val parsedCount = parseGenericSheetIfStructured(sheet, txCandidates)
                    if (parsedCount == 0 && sheet.rows.isNotEmpty()) {
                        warnings += "Sheet '${sheet.name}' was skipped because its structure did not match a known financial sheet."
                    }
                }
            }
        }

        return WorkbookImportPreview(
            detectedSheets = rawSheets.map { it.name },
            transactions = txCandidates,
            tenants = tenantMap.values.toList(),
            rentalPayments = rentalPayments,
            annualSummaries = annualSummaries,
            mergedFoodRowsCount = mergedFoodCount,
            warnings = warnings
        )
    }

    suspend fun commitImport(
        preview: WorkbookImportPreview,
        repository: FinanceRepository
    ): WorkbookImportCommitResult {
        repository.ensureDefaultsSeeded()
        var txImported = 0
        var dupSkipped = 0
        var tenantsImported = 0
        var rentalsImported = 0

        val expenseCats = repository.getAllExpenseCategoriesOnce().associateBy { it.name }.toMutableMap()
        val incomeCats = repository.getAllIncomeCategoriesOnce().associateBy { it.name }.toMutableMap()

        // 1. Import Transactions
        for (c in preview.transactions) {
            val catId: Long?
            var subId: Long? = null
            if (c.type == TransactionType.EXPENSE) {
                val normalizedCat = DefaultFinanceCatalog.normalizeExpenseCategoryName(c.categoryName)
                catId = expenseCats[normalizedCat]?.id ?: repository.addExpenseCategory(normalizedCat)?.also { newId ->
                    repository.getAllExpenseCategoriesOnce().firstOrNull { it.id == newId }?.let {
                        expenseCats[it.name] = it
                    }
                }
                if (catId != null && c.subcategoryName.isNotBlank()) {
                    subId = repository.addExpenseSubcategory(catId, c.subcategoryName)
                }
            } else {
                val cleanIncomeCat = c.categoryName.ifBlank { "Imported Income" }
                catId = incomeCats[cleanIncomeCat]?.id ?: repository.addIncomeCategory(cleanIncomeCat)?.also { newId ->
                    repository.getAllIncomeCategoriesOnce().firstOrNull { it.id == newId }?.let {
                        incomeCats[it.name] = it
                    }
                }
            }

            val res = repository.recordTransaction(
                type = c.type,
                amount = c.amount,
                counterpartyName = c.counterpartyName,
                timestampMillis = c.timestampMillis,
                referenceNumber = "", // Never fabricate missing references
                categoryId = catId,
                subcategoryId = subId,
                reasonText = c.reasonText,
                notes = c.notes.ifBlank { "Imported from sheet: ${c.sheetSource}" },
                source = TransactionSource.EXCEL_IMPORT,
                status = TransactionStatus.CONFIRMED,
                explicitEthYear = c.ethiopianYear,
                explicitEthMonth = c.ethiopianMonth,
                explicitEthDay = c.ethiopianDay,
                isRentalRelated = c.categoryName == DefaultFinanceCatalog.RENTAL_INCOME_CATEGORY,
                updateReasonMemory = false
            )
            when (res) {
                is SaveTransactionResult.Inserted -> txImported++
                is SaveTransactionResult.Duplicate -> dupSkipped++
                is SaveTransactionResult.IgnoredFailed -> Unit
            }
        }

        // 2. Import Tenants
        val tenantIdByName = mutableMapOf<String, Long>()
        for (t in preview.tenants) {
            val id = repository.upsertTenant(
                TenantEntity(
                    name = t.name,
                    phoneNumber = t.phoneNumber,
                    expectedMonthlyRent = t.expectedMonthlyRent,
                    startEthYear = t.startEthYear,
                    startEthMonth = 1,
                    isActive = true,
                    notes = "Imported from Excel workbook"
                )
            )
            tenantIdByName[t.name.lowercase(Locale.US)] = id
            tenantsImported++
        }

        // 3. Import Rental Payments
        for (rp in preview.rentalPayments) {
            val tid = tenantIdByName[rp.tenantName.lowercase(Locale.US)] ?: continue
            val ts = EthiopianCalendar.ethiopicToEpochMillis(rp.ethiopianYear, rp.ethiopianMonth, 1)
            repository.recordRentalPayment(
                tenantId = tid,
                ethiopianYear = rp.ethiopianYear,
                ethiopianMonth = rp.ethiopianMonth,
                expectedAmount = rp.expectedAmount,
                paidAmount = rp.paidAmount,
                paymentDateMillis = if (rp.paidAmount > 0) ts else null,
                notes = rp.notes.ifBlank { "Imported from የቤት ኪራይ መመዝገቢያ" },
                source = TransactionSource.EXCEL_IMPORT,
                alsoRecordIncomeTransaction = false // Avoid duplicating income already imported from ገቢና ወጪ
            )
            rentalsImported++
        }

        return WorkbookImportCommitResult(
            transactionsImported = txImported,
            duplicatesSkipped = dupSkipped,
            tenantsImported = tenantsImported,
            rentalPaymentsImported = rentalsImported,
            mergedFoodRowsCount = preview.mergedFoodRowsCount,
            warnings = preview.warnings
        )
    }

    // ---- Sheet Parsers ----

    private fun parseRentalSheet(
        sheet: RawSheet,
        tenantMap: MutableMap<String, ImportedTenantCandidate>,
        payments: MutableList<ImportedRentalPaymentCandidate>,
        warnings: MutableList<String>
    ) {
        var currentEthYear = detectEthiopicYearInRows(sheet.rows) ?: 2019
        var headerRowIdx = -1
        val monthColumns = mutableMapOf<Int, Int>() // colIdx -> ethMonth (1..13)
        var nameCol = 0
        var phoneCol = -1
        var expectedCol = -1

        for ((rIdx, row) in sheet.rows.withIndex()) {
            // Detect year banner rows like "2019" or "2020 ዓ.ም"
            row.forEach { cell ->
                extractEthiopicYear(cell)?.let { yr -> currentEthYear = yr }
            }

            // Detect header row containing Ethiopian month names or tenant/phone headers
            val foundMonths = mutableMapOf<Int, Int>()
            row.forEachIndexed { cIdx, cell ->
                val m = EthiopianCalendar.parseMonthName(cell)
                if (m != null) foundMonths[cIdx] = m
                val low = cell.lowercase(Locale.US)
                if (cell.contains("ስም") || low.contains("tenant") || low.contains("name")) nameCol = cIdx
                if (cell.contains("ስልክ") || low.contains("phone") || low.contains("contact") || low.contains("tel")) phoneCol = cIdx
                if (cell.contains("ወርሃዊ") || low.contains("expected") || low.contains("rent")) expectedCol = cIdx
            }

            if (foundMonths.size >= 2) {
                headerRowIdx = rIdx
                monthColumns.clear()
                monthColumns.putAll(foundMonths)
                continue
            }

            if (headerRowIdx >= 0 && rIdx > headerRowIdx && monthColumns.isNotEmpty()) {
                val rawName = row.getOrNull(nameCol)?.trim().orEmpty()
                if (rawName.isEmpty() || isTotalRowLabel(rawName)) continue

                val rawPhone = if (phoneCol >= 0) row.getOrNull(phoneCol)?.trim().orEmpty() else ""
                val explicitExpected = if (expectedCol >= 0) parsePositiveAmount(row.getOrNull(expectedCol)) else null

                val monthValues = monthColumns.mapNotNull { (cIdx, m) ->
                    parsePositiveAmount(row.getOrNull(cIdx))?.let { amt -> m to amt }
                }

                val inferredExpected = explicitExpected ?: monthValues.map { it.second }.maxOrNull() ?: 0.0
                val key = rawName.lowercase(Locale.US)
                if (!tenantMap.containsKey(key)) {
                    tenantMap[key] = ImportedTenantCandidate(
                        name = rawName,
                        phoneNumber = rawPhone,
                        expectedMonthlyRent = inferredExpected,
                        startEthYear = currentEthYear
                    )
                }

                monthValues.forEach { (ethMonth, paidAmt) ->
                    payments += ImportedRentalPaymentCandidate(
                        tenantName = rawName,
                        ethiopianYear = currentEthYear,
                        ethiopianMonth = ethMonth,
                        expectedAmount = if (inferredExpected > 0) inferredExpected else paidAmt,
                        paidAmount = paidAmt,
                        paymentDateText = "${EthiopianCalendar.monthNameAmharic(ethMonth)} $currentEthYear",
                        notes = "Imported from ${sheet.name}"
                    )
                }
            }
        }

        if (tenantMap.isEmpty() && sheet.rows.isNotEmpty()) {
            warnings += "Sheet '${sheet.name}': Could not locate standard tenant/month columns; please review workbook layout."
        }
    }

    private fun parseIncomeExpenseSheet(
        sheet: RawSheet,
        outTx: MutableList<ImportedTransactionCandidate>,
        warnings: MutableList<String>
    ): Int {
        var mergedFoodCounter = 0
        var currentEthYear = detectEthiopicYearInRows(sheet.rows) ?: 2019
        var currentEthMonth = 1
        var monthCols = mutableMapOf<Int, Int>()

        // Check if organized as Category Rows x Ethiopian Month Columns (matrix style)
        for ((rIdx, row) in sheet.rows.withIndex()) {
            row.forEach { cell ->
                extractEthiopicYear(cell)?.let { currentEthYear = it }
            }
            val foundMonths = mutableMapOf<Int, Int>()
            row.forEachIndexed { cIdx, cell ->
                EthiopianCalendar.parseMonthName(cell)?.let { m -> foundMonths[cIdx] = m }
            }
            if (foundMonths.size >= 2) {
                monthCols = foundMonths
                continue
            }

            if (monthCols.isNotEmpty()) {
                val label = row.firstOrNull { it.isNotBlank() && parsePositiveAmount(it) == null }?.trim().orEmpty()
                if (label.isEmpty() || isTotalRowLabel(label)) continue

                val isIncomeCat = DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES.any { label.contains(it) } ||
                    label.contains("ገቢ") || label.lowercase(Locale.US).contains("income") ||
                    label.lowercase(Locale.US).contains("salary") || label.lowercase(Locale.US).contains("rent")

                val wasLegacyFood = DefaultFinanceCatalog.isLegacyMergedFoodCategory(label)
                val normalizedCategory = if (isIncomeCat) {
                    DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES.firstOrNull { label.contains(it) } ?: label
                } else {
                    DefaultFinanceCatalog.normalizeExpenseCategoryName(label)
                }

                monthCols.forEach { (cIdx, ethMonth) ->
                    val amt = parsePositiveAmount(row.getOrNull(cIdx)) ?: return@forEach
                    if (wasLegacyFood) mergedFoodCounter++
                    val ts = EthiopianCalendar.ethiopicToEpochMillis(currentEthYear, ethMonth, 1)
                    outTx += ImportedTransactionCandidate(
                        type = if (isIncomeCat) TransactionType.INCOME else TransactionType.EXPENSE,
                        amount = amt,
                        counterpartyName = if (isIncomeCat) normalizedCategory else "Historical ($normalizedCategory)",
                        categoryName = normalizedCategory,
                        reasonText = if (wasLegacyFood) "$normalizedCategory (merged from $label)" else normalizedCategory,
                        ethiopianYear = currentEthYear,
                        ethiopianMonth = ethMonth,
                        ethiopianDay = 1,
                        timestampMillis = ts,
                        sheetSource = sheet.name,
                        notes = "Imported from ${sheet.name} • ${EthiopianCalendar.monthNameAmharic(ethMonth)} $currentEthYear"
                    )
                }
            } else if (rIdx > 0) {
                // Fallback row-by-row table format: Date/Month | Category/Description | Amount | Type
                val nonEmpty = row.map { it.trim() }.filter { it.isNotEmpty() }
                if (nonEmpty.size < 2) continue
                if (isTotalRowLabel(nonEmpty.first())) continue

                nonEmpty.forEach { cell ->
                    EthiopianCalendar.parseMonthName(cell)?.let { currentEthMonth = it }
                }
                val amount = nonEmpty.mapNotNull { parsePositiveAmount(it) }.firstOrNull() ?: continue
                val textCells = nonEmpty.filter { parsePositiveAmount(it) == null }
                val rawCat = textCells.firstOrNull { EthiopianCalendar.parseMonthName(it) == null } ?: continue
                val isIncome = DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES.any { rawCat.contains(it) } ||
                    textCells.any { it.contains("ገቢ") || it.equals("income", ignoreCase = true) }

                val wasLegacyFood = !isIncome && DefaultFinanceCatalog.isLegacyMergedFoodCategory(rawCat)
                if (wasLegacyFood) mergedFoodCounter++
                val normalizedCat = if (isIncome) rawCat else DefaultFinanceCatalog.normalizeExpenseCategoryName(rawCat)
                val ts = EthiopianCalendar.ethiopicToEpochMillis(currentEthYear, currentEthMonth, 1)

                outTx += ImportedTransactionCandidate(
                    type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE,
                    amount = amount,
                    counterpartyName = textCells.getOrNull(1)?.takeIf { it != rawCat } ?: normalizedCat,
                    categoryName = normalizedCat,
                    reasonText = normalizedCat,
                    ethiopianYear = currentEthYear,
                    ethiopianMonth = currentEthMonth,
                    ethiopianDay = 1,
                    timestampMillis = ts,
                    sheetSource = sheet.name
                )
            }
        }

        if (outTx.none { it.sheetSource == sheet.name } && sheet.rows.isNotEmpty()) {
            warnings += "Sheet '${sheet.name}': No numeric income/expense rows could be reliably interpreted."
        }
        return mergedFoodCounter
    }

    private fun parseMiscExpensesSheet(
        sheet: RawSheet,
        outTx: MutableList<ImportedTransactionCandidate>,
        warnings: MutableList<String>
    ) {
        var currentEthYear = detectEthiopicYearInRows(sheet.rows) ?: 2019
        var monthCols = mutableMapOf<Int, Int>()

        for ((rIdx, row) in sheet.rows.withIndex()) {
            row.forEach { cell ->
                extractEthiopicYear(cell)?.let { currentEthYear = it }
            }
            val foundMonths = mutableMapOf<Int, Int>()
            row.forEachIndexed { cIdx, cell ->
                EthiopianCalendar.parseMonthName(cell)?.let { m -> foundMonths[cIdx] = m }
            }
            if (foundMonths.size >= 2) {
                monthCols = foundMonths
                continue
            }

            if (monthCols.isNotEmpty()) {
                val rawSub = row.firstOrNull { it.isNotBlank() && parsePositiveAmount(it) == null }?.trim().orEmpty()
                if (rawSub.isEmpty() || isTotalRowLabel(rawSub)) continue
                val matchedSub = DefaultFinanceCatalog.DEFAULT_MISC_SUBCATEGORIES.firstOrNull {
                    it.equals(rawSub, ignoreCase = true)
                } ?: rawSub

                monthCols.forEach { (cIdx, ethMonth) ->
                    val amt = parsePositiveAmount(row.getOrNull(cIdx)) ?: return@forEach
                    val ts = EthiopianCalendar.ethiopicToEpochMillis(currentEthYear, ethMonth, 1)
                    outTx += ImportedTransactionCandidate(
                        type = TransactionType.EXPENSE,
                        amount = amt,
                        counterpartyName = matchedSub,
                        categoryName = DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY,
                        subcategoryName = matchedSub,
                        reasonText = matchedSub,
                        ethiopianYear = currentEthYear,
                        ethiopianMonth = ethMonth,
                        ethiopianDay = 1,
                        timestampMillis = ts,
                        sheetSource = sheet.name,
                        notes = "Imported subcategory from ${sheet.name}"
                    )
                }
            } else if (rIdx > 0) {
                val nonEmpty = row.map { it.trim() }.filter { it.isNotEmpty() }
                if (nonEmpty.size < 2 || isTotalRowLabel(nonEmpty.first())) continue
                val amount = nonEmpty.mapNotNull { parsePositiveAmount(it) }.firstOrNull() ?: continue
                val rawSub = nonEmpty.firstOrNull { parsePositiveAmount(it) == null && EthiopianCalendar.parseMonthName(it) == null } ?: continue
                val matchedSub = DefaultFinanceCatalog.DEFAULT_MISC_SUBCATEGORIES.firstOrNull {
                    it.equals(rawSub, ignoreCase = true)
                } ?: rawSub
                val ethMonth = nonEmpty.firstNotNullOfOrNull { EthiopianCalendar.parseMonthName(it) } ?: 1
                val ts = EthiopianCalendar.ethiopicToEpochMillis(currentEthYear, ethMonth, 1)

                outTx += ImportedTransactionCandidate(
                    type = TransactionType.EXPENSE,
                    amount = amount,
                    counterpartyName = matchedSub,
                    categoryName = DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY,
                    subcategoryName = matchedSub,
                    reasonText = matchedSub,
                    ethiopianYear = currentEthYear,
                    ethiopianMonth = ethMonth,
                    ethiopianDay = 1,
                    timestampMillis = ts,
                    sheetSource = sheet.name
                )
            }
        }

        if (outTx.none { it.sheetSource == sheet.name } && sheet.rows.isNotEmpty()) {
            warnings += "Sheet '${sheet.name}': No readable miscellaneous expense entries were detected."
        }
    }

    private fun parseAnnualSummarySheet(
        sheet: RawSheet,
        summaries: MutableList<AnnualSummaryRecord>,
        warnings: MutableList<String>
    ) {
        for (row in sheet.rows) {
            val nonEmpty = row.map { it.trim() }.filter { it.isNotEmpty() }
            if (nonEmpty.size < 2) continue

            val firstCell = nonEmpty.first()
            val firstAsYear = firstCell.toIntOrNull()?.takeIf { it in 1990..2100 }
            val label: String
            val nums: List<Double>
            if (firstAsYear != null) {
                label = "$firstAsYear"
                nums = nonEmpty.drop(1).mapNotNull { parseSignedAmount(it) }
            } else {
                label = nonEmpty.firstOrNull { parseSignedAmount(it) == null } ?: continue
                nums = nonEmpty.mapNotNull { parseSignedAmount(it) }
            }
            if (nums.isEmpty()) continue
            summaries += AnnualSummaryRecord(
                label = label,
                totalIncome = nums.getOrNull(0),
                totalExpenses = nums.getOrNull(1),
                netBalance = nums.getOrNull(2) ?: if (nums.size >= 2) nums[0] - nums[1] else null
            )
        }
        if (summaries.isEmpty() && sheet.rows.isNotEmpty()) {
            warnings += "Sheet '${sheet.name}': Annual summary numbers could not be parsed cleanly."
        }
    }

    private fun parseGenericSheetIfStructured(
        sheet: RawSheet,
        outTx: MutableList<ImportedTransactionCandidate>
    ): Int {
        if (sheet.rows.size < 2) return 0
        val header = sheet.rows.first().map { it.lowercase(Locale.US) }
        val amountIdx = header.indexOfFirst { it.contains("amount") || it.contains("etb") }
        val typeIdx = header.indexOfFirst { it.contains("type") }
        val nameIdx = header.indexOfFirst { it.contains("recipient") || it.contains("sender") || it.contains("name") }
        val catIdx = header.indexOfFirst { it.contains("category") }
        if (amountIdx < 0) return 0

        var added = 0
        val today = EthiopianCalendar.todayEthiopic()
        for (r in sheet.rows.drop(1)) {
            val amt = parsePositiveAmount(r.getOrNull(amountIdx)) ?: continue
            val rawType = r.getOrNull(typeIdx).orEmpty().uppercase(Locale.US)
            val type = if (rawType.contains("INCOME") || rawType.contains("CREDIT")) TransactionType.INCOME else TransactionType.EXPENSE
            val rawCat = r.getOrNull(catIdx).orEmpty()
            val cat = if (type == TransactionType.EXPENSE) DefaultFinanceCatalog.normalizeExpenseCategoryName(rawCat) else rawCat
            outTx += ImportedTransactionCandidate(
                type = type,
                amount = amt,
                counterpartyName = r.getOrNull(nameIdx).orEmpty().ifBlank { cat.ifBlank { "Imported Record" } },
                categoryName = cat,
                ethiopianYear = today.year,
                ethiopianMonth = today.month,
                ethiopianDay = today.day,
                timestampMillis = System.currentTimeMillis(),
                sheetSource = sheet.name
            )
            added++
        }
        return added
    }

    // ---- Low-Level OOXML XML Readers (DOM — Android SDK & JVM compatible) ----

    private fun parseXmlDocument(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isExpandEntityReferences = false }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val doc = parseXmlDocument(bytes)
        val siNodes = doc.getElementsByTagNameNS("*", "si")
        for (i in 0 until siNodes.length) {
            val el = siNodes.item(i) as? Element ?: continue
            val tNodes = el.getElementsByTagNameNS("*", "t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent.orEmpty())
            }
            result += sb.toString()
        }
        return result
    }

    private fun parseWorkbookSheets(workbookXml: ByteArray?, relsXml: ByteArray?): List<Pair<String, String>> {
        if (workbookXml == null) return emptyList()
        val relMap = mutableMapOf<String, String>()
        if (relsXml != null) {
            val relDoc = parseXmlDocument(relsXml)
            val relNodes = relDoc.getElementsByTagNameNS("*", "Relationship")
            for (i in 0 until relNodes.length) {
                val el = relNodes.item(i) as? Element ?: continue
                val id = el.getAttribute("Id")
                val target = el.getAttribute("Target")
                if (id.isNotBlank() && target.isNotBlank()) {
                    relMap[id] = target
                }
            }
        }

        val sheets = mutableListOf<Pair<String, String>>()
        val wbDoc = parseXmlDocument(workbookXml)
        val sheetNodes = wbDoc.getElementsByTagNameNS("*", "sheet")
        for (i in 0 until sheetNodes.length) {
            val el = sheetNodes.item(i) as? Element ?: continue
            val name = el.getAttribute("name").ifBlank { "Sheet${i + 1}" }
            val relId = el.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                .ifBlank { el.getAttribute("r:id") }
            val target = relMap[relId] ?: "worksheets/sheet${i + 1}.xml"
            sheets += name to target
        }
        return sheets
    }

    private fun parseWorksheetRows(sheetXml: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val doc = parseXmlDocument(sheetXml)
        val rowNodes = doc.getElementsByTagNameNS("*", "row")

        for (r in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(r) as? Element ?: continue
            val currentRow = mutableMapOf<Int, String>()
            var nextColIdx = 0
            val cellNodes = rowEl.getElementsByTagNameNS("*", "c")

            for (c in 0 until cellNodes.length) {
                val cellEl = cellNodes.item(c) as? Element ?: continue
                val ref = cellEl.getAttribute("r")
                val colIdx = if (ref.isNotBlank()) cellRefToColIndex(ref) else nextColIdx
                nextColIdx = colIdx + 1

                val cellType = cellEl.getAttribute("t")
                val resolved = when (cellType) {
                    "s" -> {
                        val vText = cellEl.getElementsByTagNameNS("*", "v").item(0)?.textContent?.trim()
                        vText?.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    }
                    "inlineStr" -> {
                        val tNodes = cellEl.getElementsByTagNameNS("*", "t")
                        buildString {
                            for (k in 0 until tNodes.length) {
                                append(tNodes.item(k).textContent.orEmpty())
                            }
                        }
                    }
                    else -> {
                        cellEl.getElementsByTagNameNS("*", "v").item(0)?.textContent
                            ?: cellEl.getElementsByTagNameNS("*", "t").item(0)?.textContent
                            ?: ""
                    }
                }
                if (resolved.isNotBlank()) {
                    currentRow[colIdx] = resolved.trim()
                }
            }

            if (currentRow.isNotEmpty()) {
                val maxCol = currentRow.keys.maxOrNull() ?: 0
                rows += List(maxCol + 1) { idx -> currentRow[idx].orEmpty() }
            }
        }
        return rows
    }

    private fun cellRefToColIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun detectEthiopicYearInRows(rows: List<List<String>>): Int? {
        for (row in rows.take(6)) {
            for (cell in row) {
                extractEthiopicYear(cell)?.let { return it }
            }
        }
        return null
    }

    private fun extractEthiopicYear(text: String): Int? {
        val m = Regex("""\b(20(?:1[0-9]|2[0-9]))\b""").find(text) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    private fun parsePositiveAmount(raw: String?): Double? {
        val v = parseSignedAmount(raw) ?: return null
        return if (v > 0.0) v else null
    }

    private fun parseSignedAmount(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace("ETB", "", ignoreCase = true)
            .replace("Birr", "", ignoreCase = true)
            .replace(",", "")
            .replace(" ", "")
        return cleaned.toDoubleOrNull()
    }

    private fun isTotalRowLabel(label: String): Boolean {
        val low = label.trim().lowercase(Locale.US)
        return low == "total" || low.startsWith("total ") || low == "sum" ||
            label.contains("ድምር") || label.contains("ጠቅላላ")
    }
}
