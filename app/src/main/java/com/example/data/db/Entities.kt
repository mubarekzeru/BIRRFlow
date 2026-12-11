package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object TransactionType {
    const val INCOME = "INCOME"
    const val EXPENSE = "EXPENSE"
}

object TransactionSubtype {
    const val TRANSFER = "TRANSFER"
    const val DEBIT = "DEBIT"
}

object TransactionSource {
    const val CBE_SMS = "CBE_SMS"
    const val MANUAL = "MANUAL"
    const val EXCEL_IMPORT = "EXCEL_IMPORT"
}

object TransactionStatus {
    const val CONFIRMED = "CONFIRMED"
    const val PENDING_REASON = "PENDING_REASON"
    const val FAILED = "FAILED"
}

object RentalStatus {
    const val PAID = "PAID"
    const val PARTIAL = "PARTIAL"
    const val UNPAID = "UNPAID"
    const val OVERDUE = "OVERDUE"
}

object CalendarSystem {
    const val ETHIOPIAN = "ETHIOPIAN"
    const val GREGORIAN = "GREGORIAN"
}

object ThemeMode {
    const val SYSTEM = "SYSTEM"
    const val LIGHT = "LIGHT"
    const val DARK = "DARK"
}

object AppLanguage {
    const val BILINGUAL = "BILINGUAL"
    const val ENGLISH = "EN"
    const val AMHARIC = "AM"
}

object ReportType {
    const val COMPLETE = "COMPLETE"
    const val INCOME_ONLY = "INCOME_ONLY"
    const val EXPENSES_ONLY = "EXPENSES_ONLY"
    const val RENTAL_ONLY = "RENTAL_ONLY"
    const val ANALYTICS_ONLY = "ANALYTICS_ONLY"
}

/**
 * Exact default categories, subcategories, and mandatory category merger rules
 * specified by the CBE Money Tracker specification.
 */
object DefaultFinanceCatalog {
    const val MERGED_FOOD_CATEGORY = "የምግብ"
    const val LEGACY_MORNING_BREAD = "የጧት ዳቦ"
    const val LEGACY_LUNCH_DINNER_BREAD = "የምሳና የራት ዳቦ"
    const val MISC_EXPENSE_CATEGORY = "አንዳንድ ወጪዎች"
    const val RENTAL_INCOME_CATEGORY = "የቤት ኪራይ"
    const val SALARY_INCOME_CATEGORY = "ደመወዝ"
    const val DESSIE_HOUSE_INCOME_CATEGORY = "የደሴው ቤት"

    val DEFAULT_EXPENSE_CATEGORIES: List<String> = listOf(
        "የምግብ",
        "የኢንተርኔት",
        "የ ቮይስ",
        "ለኪስ",
        "የመብራት ካርድ ከነታክሲው",
        "ለመዲ የአስቤዛ",
        "አንዳንድ ወጪዎች",
        "የትምህርት ቤት ክፍያ"
    )

    // Exact spelling and capitalization preserved as required
    val DEFAULT_MISC_SUBCATEGORIES: List<String> = listOf(
        "lenebite",
        "yejemal eda ke alliance",
        "yedabo eda",
        "yeasbieza lejem yetelake",
        "lejem yelakulet",
        "saytawek wetefa",
        "ከደሞዜ የተቀነሰ",
        "ለመዲ የላኩላት",
        "ለቁርስ",
        "ባጠቃላይ ያወጣሁትና የላኩት"
    )

    val DEFAULT_INCOME_CATEGORIES: List<String> = listOf(
        RENTAL_INCOME_CATEGORY,
        SALARY_INCOME_CATEGORY,
        DESSIE_HOUSE_INCOME_CATEGORY
    )

    /**
     * Enforces the mandatory food category merger so the two legacy bread categories
     * from the original Excel workbook are never stored or displayed separately.
     */
    fun normalizeExpenseCategoryName(rawName: String): String {
        val trimmed = rawName.trim()
        val compact = trimmed.replace("\\s+".toRegex(), " ")
        return when {
            compact == LEGACY_MORNING_BREAD ||
                compact == LEGACY_LUNCH_DINNER_BREAD ||
                compact.contains("የጧት ዳቦ") ||
                compact.contains("የጠዋት ዳቦ") ||
                compact.contains("የምሳና የራት ዳቦ") ||
                compact.contains("የምሳ እና የራት ዳቦ") -> MERGED_FOOD_CATEGORY
            else -> trimmed
        }
    }

    fun isLegacyMergedFoodCategory(rawName: String): Boolean {
        val compact = rawName.trim().replace("\\s+".toRegex(), " ")
        return compact == LEGACY_MORNING_BREAD ||
            compact == LEGACY_LUNCH_DINNER_BREAD ||
            compact.contains("የጧት ዳቦ") ||
            compact.contains("የጠዋት ዳቦ") ||
            compact.contains("የምሳና የራት ዳቦ")
    }
}

// 1. Transactions
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["timestampEpochMillis"]),
        Index(value = ["type"]),
        Index(value = ["referenceNumber"]),
        Index(value = ["smsHash"]),
        Index(value = ["status"]),
        Index(value = ["categoryId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val referenceNumber: String = "",
    val type: String, // INCOME or EXPENSE
    val transactionSubtype: String = TransactionSubtype.TRANSFER, // TRANSFER or DEBIT
    val amount: Double,
    val baseAmount: Double = amount,
    val totalAmount: Double = amount,
    val serviceCharge: Double = 0.0,
    val vatAmount: Double = 0.0,
    val disasterRecoveryCharge: Double = 0.0,
    val sourceAccount: String = "",
    val destinationAccount: String = "",
    val bankName: String = "CBE",
    val counterpartyName: String,
    val counterpartyKey: String = counterpartyName.trim().lowercase(),
    val timestampEpochMillis: Long,
    val dateString: String = "",
    val timeString: String = "",
    val ethiopianYear: Int = 0,
    val ethiopianMonth: Int = 0,
    val ethiopianDay: Int = 0,
    val accountBalanceAfter: Double? = null,
    val categoryId: Long? = null,
    val categoryNameSnapshot: String = "",
    val subcategoryId: Long? = null,
    val subcategoryNameSnapshot: String = "",
    val reasonText: String = "",
    val notes: String = "",
    val source: String = TransactionSource.MANUAL,
    val smsSender: String = "",
    val smsHash: String = "",
    val debugSmsRedacted: String = "",
    val status: String = TransactionStatus.CONFIRMED,
    val isRentalRelated: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val displayCounterpartyName: String
        get() = counterpartyName.trim().ifEmpty {
            when {
                type == TransactionType.EXPENSE && transactionSubtype == TransactionSubtype.DEBIT ->
                    "CBE Debit Transaction"
                type == TransactionType.EXPENSE -> "CBE Outgoing Transfer"
                else -> "CBE Incoming Transfer"
            }
        }
}

// 2. Income Categories
@Entity(
    tableName = "income_categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class IncomeCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val isDefault: Boolean = false,
    val sortOrder: Int = 0
)

// 3. Expense Categories
@Entity(
    tableName = "expense_categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class ExpenseCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val isDefault: Boolean = false,
    val sortOrder: Int = 0
)

// 4. Expense Subcategories
@Entity(
    tableName = "expense_subcategories",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["categoryId", "name"], unique = true)
    ]
)
data class ExpenseSubcategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val categoryId: Long,
    val name: String,
    val isDefault: Boolean = false
)

// 5. Recipients
@Entity(
    tableName = "recipients",
    indices = [Index(value = ["normalizedName"], unique = true)]
)
data class RecipientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val normalizedName: String,
    val displayName: String,
    val phoneNumber: String = "",
    val totalSent: Double = 0.0,
    val transactionCount: Int = 0,
    val lastTransactionAt: Long = 0L,
    val notes: String = ""
)

// 6. Senders
@Entity(
    tableName = "senders",
    indices = [Index(value = ["normalizedName"], unique = true)]
)
data class SenderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val normalizedName: String,
    val displayName: String,
    val phoneNumber: String = "",
    val totalReceived: Double = 0.0,
    val transactionCount: Int = 0,
    val lastTransactionAt: Long = 0L,
    val preferredIncomeCategoryId: Long? = null,
    val notes: String = ""
)

// 7. Reason History (Smart Reason Memory)
@Entity(
    tableName = "reason_history",
    indices = [
        Index(value = ["recipientKey"]),
        Index(value = ["recipientKey", "categoryId", "subcategoryId", "reasonText"], unique = true)
    ]
)
data class ReasonHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val recipientKey: String,
    val recipientDisplayName: String,
    val categoryId: Long,
    val categoryName: String,
    val subcategoryId: Long? = null,
    val subcategoryName: String = "",
    val reasonText: String = "",
    val usageCount: Int = 1,
    val lastUsedAt: Long = System.currentTimeMillis()
)

// 8. Tenants
@Entity(
    tableName = "tenants",
    indices = [Index(value = ["name"])]
)
data class TenantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val phoneNumber: String = "",
    val unitLabel: String = "",
    val expectedMonthlyRent: Double,
    val startEthYear: Int = 2019,
    val startEthMonth: Int = 1,
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// 9. Rental Payments
@Entity(
    tableName = "rental_payments",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["ethiopianYear", "ethiopianMonth"])
    ]
)
data class RentalPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tenantId: Long,
    val ethiopianYear: Int,
    val ethiopianMonth: Int,
    val expectedAmount: Double,
    val paidAmount: Double,
    val paymentDateMillis: Long? = null,
    val paymentDateText: String = "",
    val transactionId: Long? = null,
    val status: String = RentalStatus.UNPAID,
    val source: String = TransactionSource.MANUAL,
    val notes: String = ""
)

// 10. Reports
@Entity(
    tableName = "reports",
    indices = [Index(value = ["generatedAt"])]
)
data class ReportRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val reportType: String = ReportType.COMPLETE,
    val calendarSystem: String = CalendarSystem.ETHIOPIAN,
    val periodLabel: String,
    val startMillis: Long,
    val endMillis: Long,
    val filePath: String,
    val rowCount: Int = 0,
    val generatedAt: Long = System.currentTimeMillis()
)

// 11. User Preferences
@Entity(tableName = "user_preferences")
data class UserPreferenceEntity(
    @PrimaryKey val id: Int = 1,
    val themeMode: String = ThemeMode.DARK,
    val calendarSystem: String = CalendarSystem.ETHIOPIAN,
    val language: String = AppLanguage.BILINGUAL,
    val currencyCode: String = "ETB",
    val openingTrackedBalance: Double = 0.0,
    val smsAutoDetectEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val lastSmsSyncMillis: Long = 0L,
    val latestCbeBalance: Double? = null,
    val latestCbeBalanceTimestamp: Long = 0L
)
