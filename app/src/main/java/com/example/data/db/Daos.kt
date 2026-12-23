package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestampEpochMillis DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY timestampEpochMillis DESC, id DESC")
    suspend fun getAllOnce(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE status = 'PENDING_REASON' AND type = 'EXPENSE' AND isInternalTransfer = 0 AND reasonSkippedAt = 0 ORDER BY timestampEpochMillis DESC, id DESC")
    fun observePendingExpenses(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE status = 'PENDING_REASON'
          AND isInternalTransfer = 0
          AND reasonSkippedAt = 0
        ORDER BY timestampEpochMillis DESC,
                 id DESC
        """
    )
    fun observePendingReasons(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE status = 'PENDING_REASON'
          AND isInternalTransfer = 0
          AND reasonSkippedAt = 0
        ORDER BY timestampEpochMillis DESC,
                 id DESC
        """
    )
    suspend fun getPendingReasonsOnce(): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE status = 'PENDING_REASON'
          AND isInternalTransfer = 0
          AND reasonSkippedAt > 0
        ORDER BY reasonSkippedAt DESC,
                 timestampEpochMillis DESC,
                 id DESC
        """
    )
    fun observeSkippedReasons(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE status = 'PENDING_REASON'
          AND isInternalTransfer = 0
          AND reasonSkippedAt > 0
        ORDER BY reasonSkippedAt DESC,
                 timestampEpochMillis DESC,
                 id DESC
        """
    )
    suspend fun getSkippedReasonsOnce(): List<TransactionEntity>

    @Query("UPDATE transactions SET reasonSkippedAt = :skippedAt WHERE id = :txId")
    suspend fun markReasonSkipped(txId: Long, skippedAt: Long)

    @Query(
        """
        UPDATE transactions
        SET reasonSkippedAt = :skippedAt
        WHERE status = 'PENDING_REASON'
          AND isInternalTransfer = 0
          AND reasonSkippedAt = 0
        """
    )
    suspend fun passAllPendingReasons(skippedAt: Long): Int

    @Query(
        """
        SELECT * FROM transactions
        WHERE status != 'FAILED'
          AND (source = 'CBE_SMS' OR (source = 'BANK_SMS' AND institutionId = 'cbe'))
          AND accountBalanceAfter IS NOT NULL
        ORDER BY timestampEpochMillis DESC, id DESC
        LIMIT 1
        """
    )
    suspend fun getLatestCbeBalanceTransaction(): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE status != 'FAILED'
          AND (source = 'CBE_SMS' OR source = 'BANK_SMS')
          AND accountId = :accountId
          AND accountBalanceAfter IS NOT NULL
        ORDER BY timestampEpochMillis DESC, id DESC
        LIMIT 1
        """
    )
    suspend fun getLatestSmsBalanceForAccount(accountId: Long): TransactionEntity?

    @Query("UPDATE transactions SET accountId = NULL WHERE accountId = :accountId")
    suspend fun unlinkAccountFromTransactions(accountId: Long)

    @Query("UPDATE transactions SET isInternalTransfer = :isInternal, linkedTransferId = :linkedId, status = CASE WHEN :isInternal = 1 THEN 'CONFIRMED' ELSE status END, reasonSkippedAt = CASE WHEN :isInternal = 1 THEN 0 ELSE reasonSkippedAt END WHERE id = :txId")
    suspend fun setInternalTransferLink(txId: Long, isInternal: Boolean, linkedId: Long?)

    @Query(
        """
        SELECT * FROM transactions
        WHERE status != 'FAILED'
          AND id != :excludeId
          AND type = :oppositeType
          AND currency = :currency
          AND isInternalTransfer = 0
          AND ABS(timestampEpochMillis - :timestampMillis) <= :windowMillis
        ORDER BY ABS(timestampEpochMillis - :timestampMillis) ASC
        LIMIT 25
        """
    )
    suspend fun findPotentialTransferCounterparts(
        excludeId: Long,
        oppositeType: String,
        currency: String,
        timestampMillis: Long,
        windowMillis: Long
    ): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE referenceNumber = :ref AND referenceNumber != '' LIMIT 1")
    suspend fun findByReference(ref: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE referenceNumber = :ref AND referenceNumber != '' AND status != 'FAILED'")
    suspend fun findAllByReference(ref: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE smsHash = :hash AND smsHash != '' LIMIT 1")
    suspend fun findBySmsHash(hash: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE type = :type
          AND ABS(amount - :amount) < 0.01
          AND counterpartyKey = :counterpartyKey
          AND ABS(timestampEpochMillis - :timestampMillis) <= :windowMillis
        LIMIT 1
        """
    )
    suspend fun findNearDuplicate(
        type: String,
        amount: Double,
        counterpartyKey: String,
        timestampMillis: Long,
        windowMillis: Long = 120_000L
    ): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TransactionEntity>)

    @Update
    suspend fun update(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface IncomeCategoryDao {
    @Query("SELECT * FROM income_categories ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<IncomeCategoryEntity>>

    @Query("SELECT * FROM income_categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<IncomeCategoryEntity>

    @Query("SELECT * FROM income_categories WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): IncomeCategoryEntity?

    @Query("SELECT * FROM income_categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): IncomeCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: IncomeCategoryEntity): Long

    @Update
    suspend fun update(entity: IncomeCategoryEntity)

    @Delete
    suspend fun delete(entity: IncomeCategoryEntity)

    @Query("DELETE FROM income_categories")
    suspend fun deleteAll()
}

@Dao
interface ExpenseCategoryDao {
    @Query("SELECT * FROM expense_categories ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<ExpenseCategoryEntity>>

    @Query("SELECT * FROM expense_categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<ExpenseCategoryEntity>

    @Query("SELECT * FROM expense_categories WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): ExpenseCategoryEntity?

    @Query("SELECT * FROM expense_categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ExpenseCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ExpenseCategoryEntity): Long

    @Update
    suspend fun update(entity: ExpenseCategoryEntity)

    @Delete
    suspend fun delete(entity: ExpenseCategoryEntity)

    @Query("DELETE FROM expense_categories")
    suspend fun deleteAll()
}

@Dao
interface ExpenseSubcategoryDao {
    @Query("SELECT * FROM expense_subcategories ORDER BY id ASC")
    fun observeAll(): Flow<List<ExpenseSubcategoryEntity>>

    @Query("SELECT * FROM expense_subcategories ORDER BY id ASC")
    suspend fun getAllOnce(): List<ExpenseSubcategoryEntity>

    @Query("SELECT * FROM expense_subcategories WHERE categoryId = :categoryId ORDER BY id ASC")
    fun observeForCategory(categoryId: Long): Flow<List<ExpenseSubcategoryEntity>>

    @Query("SELECT * FROM expense_subcategories WHERE categoryId = :categoryId AND name = :name LIMIT 1")
    suspend fun findByName(categoryId: Long, name: String): ExpenseSubcategoryEntity?

    @Query("SELECT * FROM expense_subcategories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ExpenseSubcategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ExpenseSubcategoryEntity): Long

    @Update
    suspend fun update(entity: ExpenseSubcategoryEntity)

    @Delete
    suspend fun delete(entity: ExpenseSubcategoryEntity)

    @Query("DELETE FROM expense_subcategories")
    suspend fun deleteAll()
}

@Dao
interface RecipientDao {
    @Query("SELECT * FROM recipients ORDER BY totalSent DESC, displayName ASC")
    fun observeAll(): Flow<List<RecipientEntity>>

    @Query("SELECT * FROM recipients ORDER BY totalSent DESC, displayName ASC")
    suspend fun getAllOnce(): List<RecipientEntity>

    @Query("SELECT * FROM recipients WHERE normalizedName = :key LIMIT 1")
    suspend fun findByKey(key: String): RecipientEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecipientEntity): Long

    @Update
    suspend fun update(entity: RecipientEntity)

    @Delete
    suspend fun delete(entity: RecipientEntity)

    @Query("DELETE FROM recipients")
    suspend fun deleteAll()
}

@Dao
interface SenderDao {
    @Query("SELECT * FROM senders ORDER BY totalReceived DESC, displayName ASC")
    fun observeAll(): Flow<List<SenderEntity>>

    @Query("SELECT * FROM senders ORDER BY totalReceived DESC, displayName ASC")
    suspend fun getAllOnce(): List<SenderEntity>

    @Query("SELECT * FROM senders WHERE normalizedName = :key LIMIT 1")
    suspend fun findByKey(key: String): SenderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SenderEntity): Long

    @Update
    suspend fun update(entity: SenderEntity)

    @Delete
    suspend fun delete(entity: SenderEntity)

    @Query("DELETE FROM senders")
    suspend fun deleteAll()
}

@Dao
interface ReasonHistoryDao {
    @Query("SELECT * FROM reason_history ORDER BY lastUsedAt DESC, usageCount DESC")
    fun observeAll(): Flow<List<ReasonHistoryEntity>>

    @Query("SELECT * FROM reason_history ORDER BY lastUsedAt DESC, usageCount DESC")
    suspend fun getAllOnce(): List<ReasonHistoryEntity>

    @Query("SELECT * FROM reason_history WHERE recipientKey = :recipientKey ORDER BY usageCount DESC, lastUsedAt DESC")
    suspend fun getForRecipient(recipientKey: String): List<ReasonHistoryEntity>

    @Query(
        """
        SELECT * FROM reason_history
        WHERE recipientKey = :recipientKey
          AND categoryId = :categoryId
          AND ((subcategoryId IS NULL AND :subcategoryId IS NULL) OR subcategoryId = :subcategoryId)
          AND reasonText = :reasonText
        LIMIT 1
        """
    )
    suspend fun findExact(
        recipientKey: String,
        categoryId: Long,
        subcategoryId: Long?,
        reasonText: String
    ): ReasonHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReasonHistoryEntity): Long

    @Update
    suspend fun update(entity: ReasonHistoryEntity)

    @Query("DELETE FROM reason_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reason_history WHERE recipientKey = :recipientKey")
    suspend fun deleteForRecipient(recipientKey: String)

    @Query("DELETE FROM reason_history")
    suspend fun deleteAll()
}

@Dao
interface TenantDao {
    @Query("SELECT * FROM tenants ORDER BY isActive DESC, name ASC")
    fun observeAll(): Flow<List<TenantEntity>>

    @Query("SELECT * FROM tenants ORDER BY isActive DESC, name ASC")
    suspend fun getAllOnce(): List<TenantEntity>

    @Query("SELECT * FROM tenants WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TenantEntity?

    @Query("SELECT * FROM tenants WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): TenantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TenantEntity): Long

    @Update
    suspend fun update(entity: TenantEntity)

    @Delete
    suspend fun delete(entity: TenantEntity)

    @Query("DELETE FROM tenants")
    suspend fun deleteAll()
}

@Dao
interface RentalPaymentDao {
    @Query("SELECT * FROM rental_payments ORDER BY ethiopianYear DESC, ethiopianMonth DESC, id DESC")
    fun observeAll(): Flow<List<RentalPaymentEntity>>

    @Query("SELECT * FROM rental_payments ORDER BY ethiopianYear DESC, ethiopianMonth DESC, id DESC")
    suspend fun getAllOnce(): List<RentalPaymentEntity>

    @Query("SELECT * FROM rental_payments WHERE tenantId = :tenantId ORDER BY ethiopianYear DESC, ethiopianMonth DESC")
    fun observeForTenant(tenantId: Long): Flow<List<RentalPaymentEntity>>

    @Query("SELECT * FROM rental_payments WHERE tenantId = :tenantId AND ethiopianYear = :ethYear AND ethiopianMonth = :ethMonth LIMIT 1")
    suspend fun findForTenantMonth(tenantId: Long, ethYear: Int, ethMonth: Int): RentalPaymentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RentalPaymentEntity): Long

    @Update
    suspend fun update(entity: RentalPaymentEntity)

    @Query("DELETE FROM rental_payments WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM rental_payments")
    suspend fun deleteAll()
}

@Dao
interface ReportRecordDao {
    @Query("SELECT * FROM reports ORDER BY generatedAt DESC")
    fun observeAll(): Flow<List<ReportRecordEntity>>

    @Query("SELECT * FROM reports ORDER BY generatedAt DESC")
    suspend fun getAllOnce(): List<ReportRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ReportRecordEntity): Long

    @Query("DELETE FROM reports WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reports")
    suspend fun deleteAll()
}

@Dao
interface UserPreferenceDao {
    @Query("SELECT * FROM user_preferences WHERE id = 1 LIMIT 1")
    fun observe(): Flow<UserPreferenceEntity?>

    @Query("SELECT * FROM user_preferences WHERE id = 1 LIMIT 1")
    suspend fun getOnce(): UserPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: UserPreferenceEntity)
}

@Dao
interface AccountDao {
    @Query(
        """
        SELECT * FROM accounts
        ORDER BY isPrimary DESC,
                 CASE accountStatus WHEN 'ACTIVE' THEN 0 WHEN 'HIDDEN' THEN 1 ELSE 2 END ASC,
                 institutionName ASC,
                 id ASC
        """
    )
    fun observeAll(): Flow<List<AccountEntity>>

    @Query(
        """
        SELECT * FROM accounts
        ORDER BY isPrimary DESC,
                 CASE accountStatus WHEN 'ACTIVE' THEN 0 WHEN 'HIDDEN' THEN 1 ELSE 2 END ASC,
                 institutionName ASC,
                 id ASC
        """
    )
    suspend fun getAllOnce(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE institutionId = :institutionId ORDER BY isPrimary DESC, id ASC")
    suspend fun getByInstitution(institutionId: String): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE institutionId = :institutionId AND maskedAccountNumber = :masked LIMIT 1")
    suspend fun findByInstitutionAndMask(institutionId: String, masked: String): AccountEntity?

    @Query("UPDATE accounts SET isPrimary = 0")
    suspend fun clearPrimaryFlags()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AccountEntity): Long

    @Update
    suspend fun update(entity: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface AdditionalRecordDao {
    @Query("SELECT * FROM additional_records ORDER BY transactionDateMillis DESC, id DESC")
    fun observeAll(): Flow<List<AdditionalRecordEntity>>

    @Query("SELECT * FROM additional_records ORDER BY transactionDateMillis DESC, id DESC")
    suspend fun getAllOnce(): List<AdditionalRecordEntity>

    @Query("SELECT * FROM additional_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AdditionalRecordEntity?

    @Query("UPDATE additional_records SET accountId = NULL WHERE accountId = :accountId")
    suspend fun unlinkAccount(accountId: Long)

    @Query("UPDATE additional_records SET linkedTransactionId = NULL WHERE linkedTransactionId = :transactionId")
    suspend fun unlinkTransaction(transactionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AdditionalRecordEntity): Long

    @Update
    suspend fun update(entity: AdditionalRecordEntity)

    @Query("DELETE FROM additional_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM additional_records")
    suspend fun deleteAll()
}


