package com.planner.app.notifications

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.planner.app.domain.DateUtils
import com.planner.app.domain.NotificationHash
import com.planner.app.domain.NotificationInput

class PlannerNotificationListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            if (sbn.packageName == applicationContext.packageName) return
            val notification = sbn.notification ?: return
            if (sbn.isOngoing) return
            if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            val extras = notification.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.joinToString(" ") { it.toString() }
            val body = listOfNotNull(bigText, text, lines).firstOrNull { !it.isNullOrBlank() } ?: return
            val appLabel = try {
                val info = packageManager.getApplicationInfo(sbn.packageName, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                sbn.packageName
            }
            val now = System.currentTimeMillis()
            val input = NotificationInput(
                packageName = sbn.packageName,
                appLabel = appLabel,
                notificationKey = sbn.key,
                title = title,
                text = body,
                postedAt = sbn.postTime,
                capturedAt = now,
                referenceEpochDay = DateUtils.today(),
            )
            val hash = NotificationHash.compute(input)
            val request = OneTimeWorkRequestBuilder<NotificationProcessingWorker>()
                .setInputData(NotificationProcessingWorker.data(input))
                .build()
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "notif-${hash.take(16)}-${sbn.postTime}",
                ExistingWorkPolicy.KEEP,
                request,
            )
        } catch (_: Exception) {
            // Listener must never crash the system service; unexpected failures are dropped.
        }
    }
}
