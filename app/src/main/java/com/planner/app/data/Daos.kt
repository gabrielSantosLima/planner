package com.planner.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE isArchived = 0 ORDER BY sortOrder, id")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY type, sortOrder, id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE type = :type AND isArchived = 0 ORDER BY sortOrder, id")
    suspend fun getActiveByType(type: String): List<CategoryEntity>

    @Insert
    suspend fun insert(entity: CategoryEntity): Long

    @Update
    suspend fun update(entity: CategoryEntity)

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :id")
    suspend fun countTransactions(id: Long): Int

    @Query("SELECT COUNT(*) FROM bills WHERE categoryId = :id")
    suspend fun countBills(id: Long): Int

    @Query("SELECT COUNT(*) FROM bill_series WHERE categoryId = :id")
    suspend fun countSeries(id: Long): Int

    @Query("UPDATE categories SET isArchived = 1, updatedAt = :now WHERE id = :id")
    suspend fun archive(id: Long, now: Long)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE billId = :billId LIMIT 1")
    suspend fun getByBillId(billId: Long): TransactionEntity?

    @Insert
    suspend fun insert(entity: TransactionEntity): Long

    @Update
    suspend fun update(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions WHERE billId = :billId")
    suspend fun deleteByBillId(billId: Long)
}

@Dao
interface BillSeriesDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BillSeriesEntity)

    @Query("SELECT * FROM bill_series WHERE id = :id")
    suspend fun getById(id: String): BillSeriesEntity?

    @Query("DELETE FROM bill_series WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BillDao {
    @Query("SELECT * FROM bills ORDER BY dueDate ASC, id ASC")
    fun observeAll(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bills WHERE id = :id")
    suspend fun getById(id: Long): BillEntity?

    @Query("SELECT * FROM bills WHERE seriesId = :seriesId ORDER BY occurrenceIndex ASC")
    suspend fun getBySeries(seriesId: String): List<BillEntity>

    @Query("SELECT * FROM bills WHERE seriesId = :seriesId AND occurrenceIndex = :index LIMIT 1")
    suspend fun getBySeriesOccurrence(seriesId: String, index: Int): BillEntity?

    @Query("SELECT * FROM bills WHERE status = 'PENDING' AND dueDate <= :cutoff ORDER BY dueDate ASC")
    suspend fun getPendingDueUpTo(cutoff: Long): List<BillEntity>

    @Query("SELECT * FROM bills WHERE status = 'PENDING' ORDER BY dueDate ASC")
    suspend fun getPending(): List<BillEntity>

    @Insert
    suspend fun insert(entity: BillEntity): Long

    @Insert
    suspend fun insertAll(entities: List<BillEntity>)

    @Update
    suspend fun update(entity: BillEntity)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bills WHERE seriesId = :seriesId AND status = 'PENDING'")
    suspend fun deletePendingBySeries(seriesId: String)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observe(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun get(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppSettingsEntity)
}

@Dao
interface NotificationDraftDao {
    @Query("SELECT * FROM notification_drafts WHERE status = 'PENDING' ORDER BY capturedAt DESC")
    fun observePending(): Flow<List<NotificationDraftEntity>>

    @Query("SELECT COUNT(*) FROM notification_drafts WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notification_drafts WHERE status = 'PENDING'")
    suspend fun countPending(): Int

    @Query("SELECT * FROM notification_drafts WHERE id = :id")
    suspend fun getById(id: Long): NotificationDraftEntity?

    @Query("SELECT * FROM notification_drafts WHERE dedupHash = :hash LIMIT 1")
    suspend fun getByHash(hash: String): NotificationDraftEntity?

    @Insert
    suspend fun insert(entity: NotificationDraftEntity): Long

    @Update
    suspend fun update(entity: NotificationDraftEntity)

    @Query("DELETE FROM notification_drafts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notification_drafts WHERE status != 'PENDING' AND capturedAt < :cutoff")
    suspend fun deleteResolvedOlderThan(cutoff: Long)

    @Query("DELETE FROM notification_drafts WHERE status = 'PENDING' AND capturedAt < :cutoff")
    suspend fun deletePendingOlderThan(cutoff: Long)
}

@Dao
interface NotificationPendingDao {
    @Query("SELECT * FROM notification_pending WHERE state = 'WAITING' AND (nextRetryAt IS NULL OR nextRetryAt <= :now) ORDER BY createdAt ASC")
    suspend fun getDue(now: Long): List<NotificationPendingEntity>

    @Query("SELECT * FROM notification_pending ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<NotificationPendingEntity>>

    @Query("SELECT * FROM notification_pending ORDER BY createdAt ASC")
    suspend fun getAll(): List<NotificationPendingEntity>

    @Query("SELECT COUNT(*) FROM notification_pending")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM notification_pending")
    suspend fun count(): Int

    @Query("SELECT * FROM notification_pending WHERE dedupHash = :hash LIMIT 1")
    suspend fun getByHash(hash: String): NotificationPendingEntity?

    @Insert
    suspend fun insert(entity: NotificationPendingEntity): Long

    @Update
    suspend fun update(entity: NotificationPendingEntity)

    @Query("DELETE FROM notification_pending WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notification_pending")
    suspend fun deleteAll()

    @Query("UPDATE notification_pending SET state = 'WAITING', nextRetryAt = NULL, updatedAt = :now WHERE state = 'PAUSED_KEY_INVALID'")
    suspend fun resumePaused(now: Long)

    @Query("DELETE FROM notification_pending WHERE createdAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface NotificationDedupDao {
    @Query("SELECT * FROM notification_dedup WHERE hash = :hash")
    suspend fun get(hash: String): NotificationDedupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NotificationDedupEntity)

    @Query("DELETE FROM notification_dedup WHERE lastSeenAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface ReminderLogDao {
    @Query("SELECT COUNT(*) FROM reminder_log WHERE billId = :billId AND kind = :kind AND sentOn = :sentOn")
    suspend fun exists(billId: Long, kind: String, sentOn: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ReminderLogEntity)

    @Query("DELETE FROM reminder_log WHERE billId = :billId")
    suspend fun deleteForBill(billId: Long)
}
