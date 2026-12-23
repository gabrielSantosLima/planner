package com.planner.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.planner.app.domain.CategoryCatalog
import com.planner.app.domain.TxType
import java.util.Locale

@Database(
    entities = [
        CategoryEntity::class,
        TransactionEntity::class,
        BillSeriesEntity::class,
        BillEntity::class,
        NotificationDraftEntity::class,
        NotificationPendingEntity::class,
        NotificationDedupEntity::class,
        ReminderLogEntity::class,
        AppSettingsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PlannerDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun billSeriesDao(): BillSeriesDao
    abstract fun billDao(): BillDao
    abstract fun settingsDao(): SettingsDao
    abstract fun notificationDraftDao(): NotificationDraftDao
    abstract fun notificationPendingDao(): NotificationPendingDao
    abstract fun notificationDedupDao(): NotificationDedupDao
    abstract fun reminderLogDao(): ReminderLogDao

    companion object {
        const val NAME = "planner.db"

        fun create(context: Context): PlannerDatabase {
            val language = Locale.getDefault().language
            return Room.databaseBuilder(context.applicationContext, PlannerDatabase::class.java, NAME)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        seed(db, language)
                    }
                })
                .build()
        }

        private fun seed(db: SupportSQLiteDatabase, language: String) {
            val now = System.currentTimeMillis()
            for (spec in CategoryCatalog.defaults) {
                val name = CategoryCatalog.nameFor(spec, language).replace("'", "''")
                val key = spec.key.replace("'", "''")
                db.execSQL(
                    "INSERT INTO categories (name, type, iconKey, sortOrder, isDefault, isArchived, createdAt, updatedAt) " +
                        "VALUES ('$name', '${spec.type}', '$key', ${spec.sortOrder}, 1, 0, $now, $now)",
                )
            }
            db.execSQL(
                "INSERT OR REPLACE INTO app_settings (id, initialBalanceCents, themeMode, appLockEnabled, " +
                    "remindDayBefore, remindDueDay, remindOverdue, aiEnabled, aiConsentAt, aiOnboardingAnswered, " +
                    "aiModel, aiRequestsCount, aiLastError, updatedAt) VALUES " +
                    "(1, 0, 'SYSTEM', 0, 1, 1, 1, 0, NULL, 0, 'deepseek-ai/DeepSeek-V4.1-Flash-1214', 0, NULL, $now)",
            )
        }
    }
}
