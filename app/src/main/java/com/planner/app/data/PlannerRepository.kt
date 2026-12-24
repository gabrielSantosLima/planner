package com.planner.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
import com.planner.app.ai.DeepSeekClient
import com.planner.app.ai.KeyTestResult
import com.planner.app.ai.SecretStore
import com.planner.app.domain.BillStatus
import com.planner.app.domain.CategoryCatalog
import com.planner.app.domain.DateUtils
import com.planner.app.domain.DraftStatus
import com.planner.app.domain.ExtractionKind
import com.planner.app.domain.ExtractionResult
import com.planner.app.domain.FallbackReason
import com.planner.app.domain.Frequency
import com.planner.app.domain.NotificationInput
import com.planner.app.domain.PendingState
import com.planner.app.domain.Provider
import com.planner.app.domain.RecurrenceCalculator
import com.planner.app.domain.RulesExtractor
import com.planner.app.domain.SeriesKind
import com.planner.app.domain.TxSource
import com.planner.app.domain.TxType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlannerRepository @Inject constructor(
    private val db: PlannerDatabase,
    @ApplicationContext private val context: Context,
    private val secretStore: SecretStore,
    private val deepSeekClient: DeepSeekClient,
) {
    private val categoryDao = db.categoryDao()
    private val transactionDao = db.transactionDao()
    private val billSeriesDao = db.billSeriesDao()
    private val billDao = db.billDao()
    private val settingsDao = db.settingsDao()
    private val draftDao = db.notificationDraftDao()
    private val pendingDao = db.notificationPendingDao()
    private val dedupDao = db.notificationDedupDao()
    private val reminderLogDao = db.reminderLogDao()
    private val backupMutex = Mutex()

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeActive()
    fun observeAllCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()
    fun observeTransactions(): Flow<List<TransactionEntity>> = transactionDao.observeAll()
    fun observeBills(): Flow<List<BillEntity>> = billDao.observeAll()
    fun observeDrafts(): Flow<List<NotificationDraftEntity>> = draftDao.observePending()
    fun observePendingDraftCount(): Flow<Int> = draftDao.observePendingCount()
    fun observePendingAi(): Flow<List<NotificationPendingEntity>> = pendingDao.observeAll()
    fun observePendingAiCount(): Flow<Int> = pendingDao.observeCount()
    fun observeSettings(): Flow<AppSettingsEntity?> = settingsDao.observe()

    suspend fun getSettings(): AppSettingsEntity =
        settingsDao.get() ?: AppSettingsEntity().also { settingsDao.upsert(it) }

    suspend fun saveSettings(entity: AppSettingsEntity) {
        settingsDao.upsert(entity.copy(id = 1, updatedAt = System.currentTimeMillis()))
    }

    suspend fun incrementAiRequests() {
        val current = getSettings()
        settingsDao.upsert(current.copy(aiRequestsCount = current.aiRequestsCount + 1, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setAiError(error: String?) {
        val current = getSettings()
        settingsDao.upsert(current.copy(aiLastError = error, updatedAt = System.currentTimeMillis()))
    }

    suspend fun hasApiKey(): Boolean = secretStore.hasKey()
    fun saveApiKey(key: String) = secretStore.saveApiKey(key)
    fun clearApiKey() = secretStore.clear()
    suspend fun testApiKey(key: String): KeyTestResult = deepSeekClient.testKey(key)

    // Categories
    suspend fun addCategory(name: String, type: String): Long {
        val sort = System.currentTimeMillis().toInt() % 100000
        return categoryDao.insert(
            CategoryEntity(name = name.trim(), type = type, iconKey = null, sortOrder = 900 + sort),
        )
    }

    suspend fun renameCategory(id: Long, name: String) {
        val category = categoryDao.getById(id) ?: return
        categoryDao.update(category.copy(name = name.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun removeCategory(id: Long) {
        val category = categoryDao.getById(id) ?: return
        val referenced = categoryDao.countTransactions(id) > 0 ||
            categoryDao.countBills(id) > 0 ||
            categoryDao.countSeries(id) > 0
        if (referenced) {
            categoryDao.archive(id, System.currentTimeMillis())
        } else {
            categoryDao.deleteById(id)
        }
    }

    suspend fun restoreCategory(id: Long) {
        val category = categoryDao.getById(id) ?: return
        categoryDao.update(category.copy(isArchived = false, updatedAt = System.currentTimeMillis()))
    }

    suspend fun resolveCategoryId(categoryName: String?, type: String): Long? {
        val key = CategoryCatalog.categoryName(categoryName, type)
            ?: if (type == TxType.INCOME) "other_income" else "other_expense"
        val active = categoryDao.getActiveByType(type)
        return active.firstOrNull { it.iconKey == key }?.id
            ?: active.firstOrNull { it.iconKey == (if (type == TxType.INCOME) "other_income" else "other_expense") }?.id
            ?: active.firstOrNull()?.id
    }

    // Transactions
    suspend fun saveTransaction(
        id: Long?,
        type: String,
        amountCents: Long,
        date: Long,
        description: String,
        categoryId: Long?,
        source: String = TxSource.MANUAL,
        billId: Long? = null,
    ): Long {
        require(amountCents > 0) { "amount must be positive" }
        val now = System.currentTimeMillis()
        return if (id == null) {
            transactionDao.insert(
                TransactionEntity(
                    type = type,
                    amountCents = amountCents,
                    date = date,
                    description = description.trim(),
                    categoryId = categoryId,
                    source = source,
                    billId = billId,
                ),
            )
        } else {
            val existing = transactionDao.getById(id) ?: error("transaction not found")
            transactionDao.update(
                existing.copy(
                    type = type,
                    amountCents = amountCents,
                    date = date,
                    description = description.trim(),
                    categoryId = categoryId,
                    updatedAt = now,
                ),
            )
            id
        }
    }

    suspend fun deleteTransaction(id: Long) {
        transactionDao.deleteById(id)
    }

    // Bills
    suspend fun saveBill(
        description: String,
        amountCents: Long,
        dueDate: Long,
        categoryId: Long?,
        frequency: String = Frequency.NONE,
        interval: Int = 1,
        endDate: Long? = null,
        installmentCount: Int? = null,
    ): String? {
        require(amountCents > 0)
        val now = System.currentTimeMillis()
        return db.withTransaction {
            when {
                installmentCount != null && installmentCount >= 2 -> {
                    val seriesId = UUID.randomUUID().toString()
                    val series = BillSeriesEntity(
                        id = seriesId,
                        kind = SeriesKind.INSTALLMENT,
                        description = description.trim(),
                        amountCents = amountCents,
                        installmentCount = installmentCount,
                        frequency = Frequency.MONTHLY,
                        interval = 1,
                        anchorDate = dueDate,
                        endDate = null,
                        categoryId = categoryId,
                        createdAt = now,
                        updatedAt = now,
                    )
                    billSeriesDao.upsert(series)
                    val amounts = RecurrenceCalculator.splitInstallments(amountCents, installmentCount)
                    val dates = RecurrenceCalculator.installmentDates(dueDate, installmentCount)
                    val bills = amounts.zip(dates).mapIndexed { index, (value, date) ->
                        BillEntity(
                            description = description.trim(),
                            amountCents = value,
                            dueDate = date,
                            categoryId = categoryId,
                            status = BillStatus.PENDING,
                            seriesId = seriesId,
                            installmentIndex = index + 1,
                            occurrenceIndex = index,
                            createdAt = now,
                            updatedAt = now,
                        )
                    }
                    billDao.insertAll(bills)
                    seriesId
                }
                frequency != Frequency.NONE -> {
                    val seriesId = UUID.randomUUID().toString()
                    val series = BillSeriesEntity(
                        id = seriesId,
                        kind = SeriesKind.RECURRING,
                        description = description.trim(),
                        amountCents = amountCents,
                        installmentCount = null,
                        frequency = frequency,
                        interval = interval.coerceAtLeast(1),
                        anchorDate = dueDate,
                        endDate = endDate,
                        categoryId = categoryId,
                        createdAt = now,
                        updatedAt = now,
                    )
                    billSeriesDao.upsert(series)
                    billDao.insert(
                        BillEntity(
                            description = description.trim(),
                            amountCents = amountCents,
                            dueDate = dueDate,
                            categoryId = categoryId,
                            status = BillStatus.PENDING,
                            seriesId = seriesId,
                            installmentIndex = null,
                            occurrenceIndex = 0,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    seriesId
                }
                else -> {
                    billDao.insert(
                        BillEntity(
                            description = description.trim(),
                            amountCents = amountCents,
                            dueDate = dueDate,
                            categoryId = categoryId,
                            status = BillStatus.PENDING,
                            seriesId = null,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    null
                }
            }
        }
    }

    suspend fun markBillPaid(billId: Long, paidDate: Long = DateUtils.today()) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val bill = billDao.getById(billId) ?: return@withTransaction
            if (bill.status == BillStatus.PAID) return@withTransaction
            transactionDao.insert(
                TransactionEntity(
                    type = TxType.EXPENSE,
                    amountCents = bill.amountCents,
                    date = paidDate,
                    description = bill.description,
                    categoryId = bill.categoryId,
                    source = TxSource.BILL,
                    billId = bill.id,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            billDao.update(bill.copy(status = BillStatus.PAID, paidAt = now, updatedAt = now))
            val series = bill.seriesId?.let { billSeriesDao.getById(it) }
            if (series != null && series.kind == SeriesKind.RECURRING) {
                val nextIndex = bill.occurrenceIndex + 1
                val nextDue = RecurrenceCalculator.nextDate(
                    series.anchorDate,
                    series.frequency,
                    series.interval,
                    nextIndex,
                )
                val withinEnd = series.endDate == null || nextDue <= series.endDate
                if (withinEnd && billDao.getBySeriesOccurrence(series.id, nextIndex) == null) {
                    billDao.insert(
                        BillEntity(
                            description = series.description,
                            amountCents = series.amountCents,
                            dueDate = nextDue,
                            categoryId = series.categoryId,
                            status = BillStatus.PENDING,
                            seriesId = series.id,
                            occurrenceIndex = nextIndex,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
        }
    }

    suspend fun unmarkBillPaid(billId: Long) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val bill = billDao.getById(billId) ?: return@withTransaction
            transactionDao.deleteByBillId(bill.id)
            billDao.update(bill.copy(status = BillStatus.PENDING, paidAt = null, updatedAt = now))
            val series = bill.seriesId?.let { billSeriesDao.getById(it) }
            if (series != null && series.kind == SeriesKind.RECURRING) {
                val next = billDao.getBySeriesOccurrence(series.id, bill.occurrenceIndex + 1)
                if (next != null && next.status == BillStatus.PENDING) {
                    billDao.deleteById(next.id)
                    reminderLogDao.deleteForBill(next.id)
                }
            }
        }
    }

    suspend fun updateBill(bill: BillEntity) {
        val existing = billDao.getById(bill.id) ?: return
        if (existing.status == BillStatus.PAID) return
        billDao.update(bill.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteBill(billId: Long) {
        db.withTransaction {
            val bill = billDao.getById(billId) ?: return@withTransaction
            reminderLogDao.deleteForBill(bill.id)
            val series = bill.seriesId?.let { billSeriesDao.getById(it) }
            if (series != null && series.kind == SeriesKind.RECURRING && bill.status == BillStatus.PENDING) {
                // Deleting the pending occurrence of a recurring series ends that series,
                // while paid history stays as transactions.
                val pending = billDao.getBySeries(series.id).filter { it.status == BillStatus.PENDING }
                pending.forEach { reminderLogDao.deleteForBill(it.id) }
                billDao.deletePendingBySeries(series.id)
                billSeriesDao.deleteById(series.id)
            } else {
                billDao.deleteById(bill.id)
                val seriesId = bill.seriesId
                if (seriesId != null && billDao.getBySeries(seriesId).isEmpty()) {
                    billSeriesDao.deleteById(seriesId)
                }
            }
        }
    }

    suspend fun getPendingBillsDueUpTo(cutoff: Long): List<BillEntity> = billDao.getPendingDueUpTo(cutoff)
    suspend fun getPendingBills(): List<BillEntity> = billDao.getPending()
    suspend fun reminderSent(billId: Long, kind: String, day: Long): Boolean =
        reminderLogDao.exists(billId, kind, day) > 0
    suspend fun markReminderSent(billId: Long, kind: String, day: Long) =
        reminderLogDao.insert(ReminderLogEntity(billId, kind, day))
    suspend fun clearReminderLog(billId: Long) = reminderLogDao.deleteForBill(billId)

    // Notification drafts / pending / dedup
    suspend fun insertDraft(
        input: NotificationInput,
        extraction: ExtractionResult,
        dedupHash: String,
    ): Long? {
        if (extraction.kind == ExtractionKind.IGNORE) return null
        val amount = extraction.amountCents ?: return null
        if (amount <= 0) return null
        if (draftDao.getByHash(dedupHash) != null) return null
        val type = if (extraction.kind == ExtractionKind.INCOME) TxType.INCOME else TxType.EXPENSE
        val categoryId = resolveCategoryId(extraction.categoryName, type)
        return draftDao.insert(
            NotificationDraftEntity(
                packageName = input.packageName,
                appLabel = input.appLabel,
                notificationKey = input.notificationKey,
                title = input.title,
                bodyText = input.text,
                postedAt = input.postedAt,
                capturedAt = input.capturedAt,
                status = DraftStatus.PENDING,
                type = type,
                amountCents = amount,
                date = extraction.dateEpochDay ?: input.referenceEpochDay,
                description = extraction.description,
                suggestedCategoryId = categoryId,
                extractorVersion = extraction.extractorVersion,
                extractorProvider = extraction.provider,
                fallbackReason = extraction.fallbackReason,
                dedupHash = dedupHash,
                requestTokens = extraction.requestTokens,
                responseTokens = extraction.responseTokens,
                estimatedCostUsd = extraction.estimatedCostUsd,
            ),
        )
    }

    suspend fun insertPending(
        input: NotificationInput,
        dedupHash: String,
        state: String = PendingState.WAITING,
        lastError: String? = null,
    ): Long? {
        if (pendingDao.getByHash(dedupHash) != null || draftDao.getByHash(dedupHash) != null) return null
        val now = System.currentTimeMillis()
        return pendingDao.insert(
            NotificationPendingEntity(
                packageName = input.packageName,
                appLabel = input.appLabel,
                notificationKey = input.notificationKey,
                title = input.title,
                bodyText = input.text,
                postedAt = input.postedAt,
                capturedAt = input.capturedAt,
                dedupHash = dedupHash,
                state = state,
                attempts = 0,
                nextRetryAt = if (state == PendingState.WAITING) now else null,
                lastError = lastError,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun recordDedup(input: NotificationInput, dedupHash: String) {
        val now = System.currentTimeMillis()
        val existing = dedupDao.get(dedupHash)
        dedupDao.upsert(
            NotificationDedupEntity(
                hash = dedupHash,
                packageName = input.packageName,
                firstSeenAt = existing?.firstSeenAt ?: now,
                lastSeenAt = now,
            ),
        )
    }

    suspend fun isDuplicate(dedupHash: String, now: Long = System.currentTimeMillis()): Boolean {
        val existing = dedupDao.get(dedupHash) ?: return false
        return now - existing.lastSeenAt < DEDUP_WINDOW_MS
    }

    suspend fun pendingDaoGetDue(now: Long): List<NotificationPendingEntity> = pendingDao.getDue(now)
    suspend fun pendingDaoGetByHash(hash: String): NotificationPendingEntity? = pendingDao.getByHash(hash)
    suspend fun pendingDaoUpdate(entity: NotificationPendingEntity) = pendingDao.update(entity)
    suspend fun pendingDaoDelete(id: Long) = pendingDao.deleteById(id)
    suspend fun pendingDaoAll(): List<NotificationPendingEntity> = pendingDao.getAll()
    suspend fun pendingDaoPauseAll(now: Long) {
        pendingDao.getAll().forEach { pending ->
            if (pending.state == PendingState.WAITING) {
                pendingDao.update(pending.copy(state = PendingState.PAUSED_KEY_INVALID, updatedAt = now))
            }
        }
    }
    suspend fun pendingDaoResumePaused() = pendingDao.resumePaused(System.currentTimeMillis())
    suspend fun discardPendingAll() = pendingDao.deleteAll()
    suspend fun draftExistsByHash(hash: String): Boolean = draftDao.getByHash(hash) != null

    suspend fun updateDraft(
        draftId: Long,
        type: String,
        amountCents: Long,
        date: Long,
        description: String,
        categoryId: Long?,
    ) {
        val draft = draftDao.getById(draftId) ?: return
        if (draft.status != DraftStatus.PENDING) return
        draftDao.update(
            draft.copy(
                type = type,
                amountCents = amountCents,
                date = date,
                description = description,
                suggestedCategoryId = categoryId,
            ),
        )
    }

    suspend fun confirmDraft(
        draftId: Long,
        type: String,
        amountCents: Long,
        date: Long,
        description: String,
        categoryId: Long?,
    ): Boolean {
        require(amountCents > 0)
        return db.withTransaction {
            val draft = draftDao.getById(draftId) ?: return@withTransaction false
            if (draft.status != DraftStatus.PENDING) return@withTransaction false
            val now = System.currentTimeMillis()
            val txId = transactionDao.insert(
                TransactionEntity(
                    type = type,
                    amountCents = amountCents,
                    date = date,
                    description = description.trim(),
                    categoryId = categoryId,
                    source = TxSource.NOTIFICATION,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            draftDao.update(
                draft.copy(
                    status = DraftStatus.CONFIRMED,
                    type = type,
                    amountCents = amountCents,
                    date = date,
                    description = description.trim(),
                    suggestedCategoryId = categoryId,
                    resultTransactionId = txId,
                    bodyText = "",
                ),
            )
            true
        }
    }

    suspend fun discardDraft(draftId: Long) {
        val draft = draftDao.getById(draftId) ?: return
        draftDao.update(draft.copy(status = DraftStatus.DISCARDED, bodyText = ""))
    }

    suspend fun drainPendingWithRules(reason: String): Int {
        val pending = pendingDao.getAll()
        var created = 0
        for (item in pending) {
            val input = item.toInput()
            val extraction = RulesExtractor.extract(input).copy(
                fallbackReason = reason,
                provider = Provider.RULES,
            )
            if (insertDraft(input, extraction, item.dedupHash) != null) created += 1
            pendingDao.deleteById(item.id)
        }
        return created
    }

    suspend fun pruneOldData() {
        val now = System.currentTimeMillis()
        val thirtyDays = now - 30L * 24 * 60 * 60 * 1000
        val sevenDays = now - 7L * 24 * 60 * 60 * 1000
        draftDao.deleteResolvedOlderThan(thirtyDays)
        draftDao.deletePendingOlderThan(thirtyDays)
        pendingDao.deleteOlderThan(thirtyDays)
        dedupDao.deleteOlderThan(sevenDays)
    }

    // Backup / restore
    suspend fun exportBackup(uri: Uri) = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                if (cursor.moveToFirst()) Unit
            }
            val dbFile = context.getDatabasePath(PlannerDatabase.NAME)
            require(dbFile.exists()) { "database file not found" }
            val temp = File(context.cacheDir, "export-${System.currentTimeMillis()}.sqlite")
            try {
                dbFile.inputStream().use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    temp.inputStream().use { input -> input.copyTo(output) }
                } ?: error("cannot open output")
            } finally {
                temp.delete()
            }
        }
    }

    suspend fun importBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            val stamp = System.currentTimeMillis()
            val temp = File(context.cacheDir, "import-$stamp.sqlite")
            val safety = File(context.cacheDir, "safety-$stamp.sqlite")
            val dbFile = context.getDatabasePath(PlannerDatabase.NAME)
            var replaced = false
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withLock false
                if (!validateSqlite(temp)) return@withLock false
                if (!resetAiOnFile(temp)) return@withLock false
                if (dbFile.exists()) {
                    db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                    dbFile.copyTo(safety, overwrite = true)
                }
                db.close()
                File(dbFile.path + "-wal").delete()
                File(dbFile.path + "-shm").delete()
                temp.inputStream().use { input -> dbFile.outputStream().use { output -> input.copyTo(output) } }
                replaced = true
                secretStore.clear()
                true
            } catch (_: Exception) {
                if (replaced && safety.exists()) {
                    runCatching {
                        File(dbFile.path + "-wal").delete()
                        File(dbFile.path + "-shm").delete()
                        safety.copyTo(dbFile, overwrite = true)
                    }
                }
                false
            } finally {
                temp.delete()
                safety.delete()
            }
        }
    }

    private fun validateSqlite(file: File): Boolean {
        val header = ByteArray(16)
        file.inputStream().use { it.read(header) }
        if (String(header, Charsets.US_ASCII) != "SQLite format 3\u0000") return false
        val sqlite = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return sqlite.use { db ->
            val integrity = db.rawQuery("PRAGMA integrity_check", null).use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            if (integrity != "ok") return@use false
            val version = db.rawQuery("PRAGMA user_version", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else -1
            }
            if (version != SCHEMA_VERSION) return@use false
            val tables = mutableSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            val required = listOf(
                "categories",
                "transactions",
                "bill_series",
                "bills",
                "notification_drafts",
                "notification_pending",
                "notification_dedup",
                "reminder_log",
                "app_settings",
            )
            if (!required.all { it in tables }) return@use false
            val draftColumns = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(notification_drafts)", null).use { c ->
                while (c.moveToNext()) draftColumns.add(c.getString(1))
            }
            listOf("extractorProvider", "fallbackReason", "bodyText", "dedupHash").all { it in draftColumns }
        }
    }

    private fun resetAiOnFile(file: File): Boolean {
        return runCatching {
            val sqlite = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            sqlite.use { db ->
                db.execSQL(
                    "UPDATE app_settings SET aiEnabled = 0, aiConsentAt = NULL, aiOnboardingAnswered = 0, " +
                        "aiRequestsCount = 0, aiLastError = NULL, updatedAt = ${System.currentTimeMillis()} WHERE id = 1",
                )
                db.execSQL("DELETE FROM notification_pending")
            }
            true
        }.getOrDefault(false)
    }

    private fun NotificationPendingEntity.toInput(epochDay: Long = DateUtils.today()): NotificationInput =
        NotificationInput(
            packageName = packageName,
            appLabel = appLabel,
            notificationKey = notificationKey,
            title = title,
            text = bodyText,
            postedAt = postedAt,
            capturedAt = capturedAt,
            referenceEpochDay = epochDay,
        )

    companion object {
        const val DEDUP_WINDOW_MS = 30L * 60 * 1000
        const val SCHEMA_VERSION = 1
    }
}
