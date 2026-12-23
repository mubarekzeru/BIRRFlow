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
        AccountEntity::class,
        IncomeCategoryEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseSubcategoryEntity::class,
        RecipientEntity::class,
        SenderEntity::class,
        ReasonHistoryEntity::class,
        TenantEntity::class,
        RentalPaymentEntity::class,
        ReportRecordEntity::class,
        UserPreferenceEntity::class,
        AdditionalRecordEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun accountDao(): AccountDao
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
    abstract fun additionalRecordDao(): AdditionalRecordDao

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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create multi-bank & digital wallet accounts table
                db.execSQL(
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
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_institutionId` ON `accounts` (`institutionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_institutionKind` ON `accounts` (`institutionKind`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_accountStatus` ON `accounts` (`accountStatus`)")

                // 2. Extend transactions table cleanly (preserving 100% of existing rows)
                db.execSQL("ALTER TABLE transactions ADD COLUMN accountId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE transactions ADD COLUMN institutionId TEXT NOT NULL DEFAULT 'cbe'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN currency TEXT NOT NULL DEFAULT 'ETB'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN isInternalTransfer INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN linkedTransferId INTEGER DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_institutionId` ON `transactions` (`institutionId`)")

                // 3. Migrate existing CBE transactions / authoritative balance into a real primary CBE account
                //    ONLY if the user already has real CBE data (fresh empty DB stays completely empty).
                var existingCbeCount = 0
                db.query("SELECT COUNT(*) FROM transactions WHERE bankName = 'CBE' OR source = 'CBE_SMS'").use { c ->
                    if (c.moveToFirst()) existingCbeCount = c.getInt(0)
                }

                var latestBal: Double? = null
                var latestTs = 0L
                db.query("SELECT latestCbeBalance, latestCbeBalanceTimestamp FROM user_preferences WHERE id = 1").use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) latestBal = c.getDouble(0)
                        latestTs = c.getLong(1)
                    }
                }
                if (latestBal == null) {
                    db.query(
                        """
                        SELECT accountBalanceAfter, timestampEpochMillis FROM transactions
                        WHERE status != 'FAILED'
                          AND source = 'CBE_SMS'
                          AND accountBalanceAfter IS NOT NULL
                        ORDER BY timestampEpochMillis DESC, id DESC
                        LIMIT 1
                        """.trimIndent()
                    ).use { c ->
                        if (c.moveToFirst()) {
                            latestBal = c.getDouble(0)
                            latestTs = c.getLong(1)
                        }
                    }
                }

                if (existingCbeCount > 0 || latestBal != null) {
                    var maskedAcct = ""
                    db.query(
                        """
                        SELECT CASE
                            WHEN type = 'EXPENSE' AND sourceAccount != '' THEN sourceAccount
                            WHEN type = 'INCOME' AND destinationAccount != '' THEN destinationAccount
                            ELSE ''
                        END AS acct
                        FROM transactions
                        WHERE source = 'CBE_SMS'
                        ORDER BY timestampEpochMillis DESC, id DESC
                        LIMIT 1
                        """.trimIndent()
                    ).use { c ->
                        if (c.moveToFirst()) maskedAcct = c.getString(0).orEmpty()
                    }

                    val balSource = if (latestBal != null) BalanceSource.BANK_REPORTED else BalanceSource.UNKNOWN
                    val now = System.currentTimeMillis()
                    db.execSQL(
                        """
                        INSERT INTO accounts (
                            institutionId, institutionName, institutionKind, nickname, accountType,
                            maskedAccountNumber, currentBalance, currency, balanceSource, lastSyncedAt,
                            accountStatus, includeInTotal, isPrimary, openingBalance, createdAt
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            "cbe",
                            "Commercial Bank of Ethiopia",
                            "BANK",
                            "CBE Primary Account",
                            AccountType.SAVINGS,
                            maskedAcct,
                            latestBal,
                            "ETB",
                            balSource,
                            latestTs,
                            AccountStatus.ACTIVE,
                            1,
                            1,
                            0.0,
                            now
                        )
                    )
                    db.query("SELECT last_insert_rowid()").use { c ->
                        if (c.moveToFirst()) {
                            val acctId = c.getLong(0)
                            db.execSQL(
                                "UPDATE transactions SET accountId = ?, institutionId = 'cbe' WHERE bankName = 'CBE' OR source = 'CBE_SMS'",
                                arrayOf<Any>(acctId)
                            )
                        }
                    }
                }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN reasonSkippedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_preferences ADD COLUMN hasCompletedReasonOnboarding INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_preferences ADD COLUMN askTransactionReasonEnabled INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `additional_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `recordType` TEXT NOT NULL,
                        `reasonsEncoded` TEXT NOT NULL,
                        `primaryCategory` TEXT NOT NULL,
                        `counterpartyName` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `currency` TEXT NOT NULL,
                        `calendarSystem` TEXT NOT NULL,
                        `periodYear` INTEGER NOT NULL,
                        `periodMonth` INTEGER NOT NULL,
                        `transactionDateMillis` INTEGER NOT NULL,
                        `institutionId` TEXT NOT NULL,
                        `institutionName` TEXT NOT NULL,
                        `accountId` INTEGER DEFAULT NULL,
                        `linkedTransactionId` INTEGER DEFAULT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_additional_records_recordType` ON `additional_records` (`recordType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_additional_records_transactionDateMillis` ON `additional_records` (`transactionDateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_additional_records_accountId` ON `additional_records` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_additional_records_linkedTransactionId` ON `additional_records` (`linkedTransactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_additional_records_calendarSystem_periodYear_periodMonth` ON `additional_records` (`calendarSystem`, `periodYear`, `periodMonth`)")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7
        )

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
                    (id, themeMode, calendarSystem, language, currencyCode, openingTrackedBalance, smsAutoDetectEnabled, notificationsEnabled, lastSmsSyncMillis, latestCbeBalance, latestCbeBalanceTimestamp, hasCompletedReasonOnboarding, askTransactionReasonEnabled)
                    VALUES (1, 'SYSTEM', 'ETHIOPIAN', 'BILINGUAL', 'ETB', 0.0, 1, 1, 0, NULL, 0, 0, 1)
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
