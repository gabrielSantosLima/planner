package com.planner.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categories",
    indices = [Index(value = ["type", "name"], unique = true), Index("sortOrder")],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val iconKey: String? = null,
    val colorArgb: Int? = null,
    val sortOrder: Int = 0,
    val isDefault: Boolean = false,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["billId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("date"), Index("categoryId"), Index("type"), Index("billId")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val amountCents: Long,
    val date: Long,
    val description: String,
    val categoryId: Long? = null,
    val source: String = "MANUAL",
    val billId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "bill_series",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("categoryId"), Index("kind")],
)
data class BillSeriesEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val description: String,
    val amountCents: Long,
    val installmentCount: Int? = null,
    val frequency: String = "NONE",
    val interval: Int = 1,
    val anchorDate: Long,
    val endDate: Long? = null,
    val categoryId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "bills",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = BillSeriesEntity::class,
            parentColumns = ["id"],
            childColumns = ["seriesId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["dueDate", "status"]), Index("seriesId"), Index("categoryId")],
)
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val description: String,
    val amountCents: Long,
    val dueDate: Long,
    val categoryId: Long? = null,
    val status: String = "PENDING",
    val seriesId: String? = null,
    val installmentIndex: Int? = null,
    val occurrenceIndex: Int = 0,
    val paidAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "notification_drafts",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["suggestedCategoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["resultTransactionId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["status", "capturedAt"]),
        Index("dedupHash"),
        Index("suggestedCategoryId"),
        Index("resultTransactionId"),
    ],
)
data class NotificationDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String? = null,
    val notificationKey: String? = null,
    val title: String? = null,
    val bodyText: String,
    val postedAt: Long,
    val capturedAt: Long,
    val status: String = "PENDING",
    val type: String? = null,
    val amountCents: Long? = null,
    val date: Long? = null,
    val description: String? = null,
    val suggestedCategoryId: Long? = null,
    val confidence: Float? = null,
    val extractorVersion: String? = null,
    val extractorProvider: String = "RULES",
    val fallbackReason: String? = null,
    val dedupHash: String,
    val resultTransactionId: Long? = null,
    val requestTokens: Int? = null,
    val responseTokens: Int? = null,
    val estimatedCostUsd: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "notification_pending",
    indices = [Index(value = ["state", "nextRetryAt"]), Index("dedupHash")],
)
data class NotificationPendingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String? = null,
    val notificationKey: String? = null,
    val title: String? = null,
    val bodyText: String,
    val postedAt: Long,
    val capturedAt: Long,
    val dedupHash: String,
    val state: String = "WAITING",
    val attempts: Int = 0,
    val nextRetryAt: Long? = null,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "notification_dedup", indices = [Index("lastSeenAt")])
data class NotificationDedupEntity(
    @PrimaryKey val hash: String,
    val packageName: String,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)

@Entity(
    tableName = "reminder_log",
    primaryKeys = ["billId", "kind", "sentOn"],
    foreignKeys = [
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["billId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReminderLogEntity(
    val billId: Long,
    val kind: String,
    val sentOn: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val initialBalanceCents: Long = 0,
    val themeMode: String = "SYSTEM",
    val appLockEnabled: Boolean = false,
    val remindDayBefore: Boolean = true,
    val remindDueDay: Boolean = true,
    val remindOverdue: Boolean = true,
    val aiEnabled: Boolean = false,
    val aiConsentAt: Long? = null,
    val aiOnboardingAnswered: Boolean = false,
    val aiModel: String = "deepseek-ai/DeepSeek-V4.1-Flash-1214",
    val aiRequestsCount: Int = 0,
    val aiLastError: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)
