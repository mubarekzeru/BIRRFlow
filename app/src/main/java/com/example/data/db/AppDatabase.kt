package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class,
        IncomeCategoryEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseSubcategoryEntity::class,
        RecipientEntity::class,
        SenderEntity::class,
        ReasonHistoryEntity::class,
        TenantEntity::class,
        RentalPaymentEntity::class,
        ReportRecordEntity::class,
        UserPreferenceEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun incomeCategoryDao(): IncomeCategoryDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun expenseSubcategoryDao(): ExpenseSubcategoryDao
    abstract fun recipientDao(): RecipientDao
    abstract fun senderDao(): SenderDao
    abstract fun reasonHistoryDao(): ReasonHistoryDao
    abstract fun tenantDao(): TenantDao
    abstract fun rentalPaymentDao(): RentalPaymentDao
    abstract fun reportRecordDao(): ReportRecordDao
    abstract fun userPreferenceDao(): UserPreferenceDao

    companion object {
        private const val DB_NAME = "cbe_money_tracker.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        // Lossless schema migration preserving all existing financial records
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN baseAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN totalAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("UPDATE transactions SET baseAmount = amount, totalAmount = amount")
                db.execSQL("ALTER TABLE transactions ADD COLUMN serviceCharge REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN vatAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN disasterRecoveryCharge REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN sourceAccount TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN destinationAccount TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN bankName TEXT NOT NULL DEFAULT 'CBE'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN debugSmsRedacted TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN transactionSubtype TEXT NOT NULL DEFAULT 'TRANSFER'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_preferences ADD COLUMN latestCbeBalance REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE user_preferences ADD COLUMN latestCbeBalanceTimestamp INTEGER NOT NULL DEFAULT 0")
                // Immediately synchronize persisted CBE account balance from the newest valid CBE SMS in DB
                db.execSQL(
                    """
                    UPDATE user_preferences
                    SET latestCbeBalance = (
                        SELECT accountBalanceAfter FROM transactions
                        WHERE status != 'FAILED'
                          AND source = 'CBE_SMS'
                          AND accountBalanceAfter IS NOT NULL
                        ORDER BY timestampEpochMillis DESC, id DESC
                        LIMIT 1
                    ),
                    latestCbeBalanceTimestamp = COALESCE((
                        SELECT timestampEpochMillis FROM transactions
                        WHERE status != 'FAILED'
                          AND source = 'CBE_SMS'
                          AND accountBalanceAfter IS NOT NULL
                        ORDER BY timestampEpochMillis DESC, id DESC
                        LIMIT 1
                    ), 0)
                    WHERE id = 1
                    """.trimIndent()
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .addMigrations(*ALL_MIGRATIONS)
                .addCallback(SeedCallback)
                .build()
        }

        fun createInMemory(context: Context): AppDatabase {
            return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(SeedCallback)
                .build()
        }

        private val SeedCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedInitialDataSync(db)
            }
        }

        fun seedInitialDataSync(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                // Default User Preferences
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO user_preferences
                    (id, themeMode, calendarSystem, language, currencyCode, openingTrackedBalance, smsAutoDetectEnabled, notificationsEnabled, lastSmsSyncMillis, latestCbeBalance, latestCbeBalanceTimestamp)
                    VALUES (1, 'DARK', 'ETHIOPIAN', 'BILINGUAL', 'ETB', 0.0, 1, 1, 0, NULL, 0)
                    """.trimIndent()
                )

                // Default Income Categories
                DefaultFinanceCatalog.DEFAULT_INCOME_CATEGORIES.forEachIndexed { index, name ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO income_categories (name, isDefault, sortOrder) VALUES (?, 1, ?)",
                        arrayOf<Any>(name, index)
                    )
                }

                // Default Expense Categories (with old bread categories merged into የምግብ)
                DefaultFinanceCatalog.DEFAULT_EXPENSE_CATEGORIES.forEachIndexed { index, name ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO expense_categories (name, isDefault, sortOrder) VALUES (?, 1, ?)",
                        arrayOf<Any>(name, index)
                    )
                }

                // Fetch ID of አንዳንድ ወጪዎች and seed exact 10 predefined subcategories
                db.query(
                    "SELECT id FROM expense_categories WHERE name = ?",
                    arrayOf<Any>(DefaultFinanceCatalog.MISC_EXPENSE_CATEGORY)
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        val miscCategoryId = cursor.getLong(0)
                        DefaultFinanceCatalog.DEFAULT_MISC_SUBCATEGORIES.forEach { subName ->
                            db.execSQL(
                                "INSERT OR IGNORE INTO expense_subcategories (categoryId, name, isDefault) VALUES (?, ?, 1)",
                                arrayOf<Any>(miscCategoryId, subName)
                            )
                        }
                    }
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
