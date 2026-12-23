package com.planner.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.Data
import com.planner.app.MainActivity
import com.planner.app.R
import com.planner.app.ai.DeepSeekClient
import com.planner.app.ai.DeepSeekResult
import com.planner.app.ai.SecretStore
import com.planner.app.data.NotificationPendingEntity
import com.planner.app.data.PlannerRepository
import com.planner.app.domain.BillStatus
import com.planner.app.domain.BillStatus.PAID
import com.planner.app.domain.DateUtils
import com.planner.app.domain.ExtractionKind
import com.planner.app.domain.ExtractionResult
import com.planner.app.domain.FallbackReason
import com.planner.app.domain.NotificationFilter
import com.planner.app.domain.NotificationHash
import com.planner.app.domain.NotificationInput
import com.planner.app.domain.PendingState
import com.planner.app.domain.Provider
import com.planner.app.domain.RulesExtractor
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

fun NotificationPendingEntity.toNotificationInput(): NotificationInput =
    NotificationInput(
        packageName = packageName,
        appLabel = appLabel,
        notificationKey = notificationKey,
        title = title,
        text = bodyText,
        postedAt = postedAt,
        capturedAt = capturedAt,
        referenceEpochDay = DateUtils.today(),
    )

@Singleton
class NotificationScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun scheduleAll() {
        scheduleBillReminders()
        scheduleAiQueuePeriodic()
        scheduleCleanup()
    }

    fun scheduleBillReminders() {
        val request = PeriodicWorkRequestBuilder<BillReminderWorker>(24, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "bill-reminders-scan",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun scheduleAiQueuePeriodic() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<AiQueueWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "ai-queue-periodic",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun scheduleAiRetry(delayMs: Long = 0L) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val builder = OneTimeWorkRequestBuilder<AiQueueWorker>().setConstraints(constraints)
        if (delayMs > 0L) builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        WorkManager.getInstance(context).enqueueUniqueWork(
            "ai-queue-now",
            ExistingWorkPolicy.REPLACE,
            builder.build(),
        )
    }

    fun scheduleCleanup() {
        val request = PeriodicWorkRequestBuilder<DraftCleanupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "draft-cleanup",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}

@Singleton
class NotificationProcessor @Inject constructor(
    private val repository: PlannerRepository,
    private val secretStore: SecretStore,
    private val deepSeekClient: DeepSeekClient,
    private val scheduler: NotificationScheduler,
) {
    suspend fun processNew(input: NotificationInput) {
        if (!NotificationFilter.isCandidate(input)) return
        val hash = NotificationHash.compute(input)
        val now = System.currentTimeMillis()
        if (repository.isDuplicate(hash, now)) return
        repository.recordDedup(input, hash)
        val settings = repository.getSettings()
        val key = secretStore.loadApiKey()
        val rules = RulesExtractor.extract(input)

        if (settings.aiEnabled && settings.aiConsentAt != null && !key.isNullOrBlank()) {
            when (val result = deepSeekClient.extract(input, key, settings.aiModel)) {
                is DeepSeekResult.Success -> {
                    if (result.extraction.kind != ExtractionKind.IGNORE) {
                        repository.insertDraft(
                            input,
                            result.extraction.copy(
                                requestTokens = result.requestTokens,
                                responseTokens = result.responseTokens,
                                estimatedCostUsd = result.estimatedCostUsd,
                            ),
                            hash,
                        )
                    }
                    repository.incrementAiRequests()
                    repository.setAiError(null)
                }
                is DeepSeekResult.Failure -> {
                    if (result.authError) {
                        repository.insertPending(input, hash, PendingState.PAUSED_KEY_INVALID, result.reason)
                        repository.setAiError("KEY_INVALID")
                    } else {
                        repository.insertPending(input, hash, PendingState.WAITING, result.reason)
                        repository.setAiError(result.reason)
                        scheduler.scheduleAiRetry(0L)
                    }
                }
            }
            return
        }

        val reason = when {
            !settings.aiEnabled && settings.aiConsentAt == null -> FallbackReason.AI_NOT_CONSENTED
            !settings.aiEnabled -> FallbackReason.AI_DISABLED
            settings.aiConsentAt == null -> FallbackReason.AI_NOT_CONSENTED
            else -> FallbackReason.KEY_REMOVED
        }
        repository.insertDraft(
            input,
            rules.copy(provider = Provider.RULES, fallbackReason = reason),
            hash,
        )
    }

    suspend fun processPending() {
        val settings = repository.getSettings()
        val key = secretStore.loadApiKey()
        if (!settings.aiEnabled || settings.aiConsentAt == null || key.isNullOrBlank()) {
            val reason = when {
                !settings.aiEnabled && settings.aiConsentAt == null -> FallbackReason.AI_NOT_CONSENTED
                !settings.aiEnabled -> FallbackReason.AI_DISABLED
                settings.aiConsentAt == null -> FallbackReason.AI_NOT_CONSENTED
                else -> FallbackReason.KEY_REMOVED
            }
            repository.drainPendingWithRules(reason)
            return
        }
        val now = System.currentTimeMillis()
        val due = repository.pendingDaoGetDue(now)
        for (item in due) {
            if (repository.draftExistsByHash(item.dedupHash)) {
                repository.pendingDaoDelete(item.id)
                continue
            }
            val input = item.toNotificationInput()
            when (val result = deepSeekClient.extract(input, key, settings.aiModel)) {
                is DeepSeekResult.Success -> {
                    if (result.extraction.kind != ExtractionKind.IGNORE) {
                        repository.insertDraft(
                            input,
                            result.extraction.copy(
                                requestTokens = result.requestTokens,
                                responseTokens = result.responseTokens,
                                estimatedCostUsd = result.estimatedCostUsd,
                            ),
                            item.dedupHash,
                        )
                    }
                    repository.incrementAiRequests()
                    repository.setAiError(null)
                    repository.pendingDaoDelete(item.id)
                }
                is DeepSeekResult.Failure -> {
                    val time = System.currentTimeMillis()
                    if (result.authError) {
                        repository.pendingDaoUpdate(
                            item.copy(
                                state = PendingState.PAUSED_KEY_INVALID,
                                lastError = result.reason,
                                updatedAt = time,
                            ),
                        )
                        repository.pendingDaoPauseAll(time)
                        repository.setAiError("KEY_INVALID")
                        break
                    }
                    val attempts = item.attempts + 1
                    if (attempts >= MAX_AI_ATTEMPTS) {
                        val rules = RulesExtractor.extract(input).copy(
                            provider = Provider.RULES,
                            fallbackReason = FallbackReason.AI_RETRY_EXHAUSTED,
                        )
                        repository.insertDraft(input, rules, item.dedupHash)
                        repository.pendingDaoDelete(item.id)
                    } else {
                        val delay = RETRY_BACKOFF_MS[(attempts - 1).coerceAtMost(RETRY_BACKOFF_MS.lastIndex)]
                        repository.pendingDaoUpdate(
                            item.copy(
                                attempts = attempts,
                                nextRetryAt = time + delay,
                                lastError = result.reason,
                                updatedAt = time,
                            ),
                        )
                        repository.setAiError(result.reason)
                        scheduler.scheduleAiRetry(delay)
                    }
                }
            }
        }
    }

    companion object {
        const val MAX_AI_ATTEMPTS = 5
        val RETRY_BACKOFF_MS = longArrayOf(
            30_000L,
            2 * 60_000L,
            10 * 60_000L,
            60 * 60_000L,
            6 * 60 * 60_000L,
        )
    }
}

@HiltWorker
class NotificationProcessingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: NotificationProcessor,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val text = inputData.getString(KEY_TEXT) ?: return@withContext Result.success()
            val input = NotificationInput(
                packageName = inputData.getString(KEY_PACKAGE).orEmpty(),
                appLabel = inputData.getString(KEY_APP_LABEL),
                notificationKey = inputData.getString(KEY_NOTIFICATION_KEY),
                title = inputData.getString(KEY_TITLE),
                text = text,
                postedAt = inputData.getLong(KEY_POSTED_AT, System.currentTimeMillis()),
                capturedAt = inputData.getLong(KEY_CAPTURED_AT, System.currentTimeMillis()),
                referenceEpochDay = DateUtils.today(),
            )
            processor.processNew(input)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    companion object {
        const val KEY_PACKAGE = "package"
        const val KEY_APP_LABEL = "app_label"
        const val KEY_NOTIFICATION_KEY = "notification_key"
        const val KEY_TITLE = "title"
        const val KEY_TEXT = "text"
        const val KEY_POSTED_AT = "posted_at"
        const val KEY_CAPTURED_AT = "captured_at"

        fun data(input: NotificationInput): Data = Data.Builder()
            .putString(KEY_PACKAGE, input.packageName)
            .putString(KEY_APP_LABEL, input.appLabel)
            .putString(KEY_NOTIFICATION_KEY, input.notificationKey)
            .putString(KEY_TITLE, input.title)
            .putString(KEY_TEXT, input.text)
            .putLong(KEY_POSTED_AT, input.postedAt)
            .putLong(KEY_CAPTURED_AT, input.capturedAt)
            .build()
    }
}

@HiltWorker
class AiQueueWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: NotificationProcessor,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            processor.processPending()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

@HiltWorker
class BillReminderWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val repository: PlannerRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val settings = repository.getSettings()
            val today = DateUtils.today()
            val tomorrow = DateUtils.addDays(today, 1)
            val pending = repository.getPendingBillsDueUpTo(tomorrow)
            for (bill in pending) {
                val kind = when {
                    bill.dueDate < today -> "OVERDUE"
                    bill.dueDate == today -> "DUE_DAY"
                    bill.dueDate == tomorrow -> "DAY_BEFORE"
                    else -> continue
                }
                val enabled = when (kind) {
                    "OVERDUE" -> settings.remindOverdue
                    "DUE_DAY" -> settings.remindDueDay
                    "DAY_BEFORE" -> settings.remindDayBefore
                    else -> false
                }
                if (!enabled) continue
                if (repository.reminderSent(bill.id, kind, today)) continue
                postReminder(context, bill.id, bill.description, bill.amountCents, bill.dueDate, kind)
                repository.markReminderSent(bill.id, kind, today)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun postReminder(
        context: Context,
        billId: Long,
        description: String,
        amountCents: Long,
        dueDate: Long,
        kind: String,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val title = when (kind) {
            "OVERDUE" -> "Conta atrasada"
            "DUE_DAY" -> "Conta vence hoje"
            else -> "Conta vence amanhã"
        }
        val text = "$description · ${com.planner.app.domain.MoneyFormat.format(amountCents)} · ${DateUtils.format(dueDate)}"
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            billId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_BILLS)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(billId.toInt(), notification)
        } catch (_: SecurityException) {
            // Permission was revoked between check and notify.
        }
    }

    companion object {
        const val CHANNEL_BILLS = "bill_reminders"
    }
}

@HiltWorker
class DraftCleanupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: PlannerRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            repository.pruneOldData()
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}

fun createNotificationChannels(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            BillReminderWorker.CHANNEL_BILLS,
            "Bill reminders",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        channel.description = "Reminders for upcoming and overdue bills"
        manager.createNotificationChannel(channel)
    }
}
