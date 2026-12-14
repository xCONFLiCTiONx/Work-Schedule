package com.xconflictionx.workschelule.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.xconflictionx.workschelule.data.SyncWorker
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object DailySyncScheduler {
    private const val TAG = "DailySyncScheduler"
    const val DAILY_SYNC_REQ_CODE = 3_500_000
    const val DAILY_SYNC_BACKUP_WORK_NAME = "daily_calendar_sync_backup"
    const val BACKUP_GRACE_MS = 15L * 60L * 1000L
    const val OVERDUE_TOLERANCE_MS = 2L * 60L * 1000L

    fun calculateNextSyncTimeMillis(
        syncHour: Int,
        syncMinute: Int,
        now: LocalDateTime = LocalDateTime.now(),
        minLeadSeconds: Long = 0L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val threshold = now.plusSeconds(minLeadSeconds)
        var nextRun = now.withHour(syncHour).withMinute(syncMinute).withSecond(0).withNano(0)
        if (!nextRun.isAfter(threshold)) {
            nextRun = nextRun.plusDays(1)
        }
        return nextRun.atZone(zoneId).toInstant().toEpochMilli()
    }

    fun isDailySyncOverdue(
        syncHour: Int,
        syncMinute: Int,
        lastSyncMillis: Long,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (lastSyncMillis <= 0L) return true
        val todaySync = now.withHour(syncHour).withMinute(syncMinute).withSecond(0).withNano(0)
        val mostRecentScheduled = if (!now.isBefore(todaySync)) todaySync else todaySync.minusDays(1)
        val mostRecentScheduledMillis = mostRecentScheduled.atZone(zoneId).toInstant().toEpochMilli()
        return lastSyncMillis + OVERDUE_TOLERANCE_MS < mostRecentScheduledMillis
    }

    fun scheduleDailySync(
        context: Context,
        syncHour: Int,
        syncMinute: Int,
        minLeadSeconds: Long = 0L
    ): Long {
        val appContext = context.applicationContext
        val nextTriggerMillis = calculateNextSyncTimeMillis(
            syncHour = syncHour,
            syncMinute = syncMinute,
            minLeadSeconds = minLeadSeconds
        )

        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val syncIntent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_DAILY_SYNC
        }
        val pi = PendingIntent.getBroadcast(
            appContext,
            DAILY_SYNC_REQ_CODE,
            syncIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pi)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm unavailable for daily sync, falling back to setAndAllowWhileIdle", e)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pi)
        }

        val backupDelayMillis = (nextTriggerMillis + BACKUP_GRACE_MS - System.currentTimeMillis())
            .coerceAtLeast(60_000L)
        val backupRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInitialDelay(backupDelayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(
                workDataOf(
                    SyncWorker.KEY_IS_BACKGROUND_SYNC to true,
                    SyncWorker.KEY_ONLY_IF_OVERDUE to true
                )
            )
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            DAILY_SYNC_BACKUP_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            backupRequest
        )

        Log.d(TAG, "Scheduled daily sync for $syncHour:${syncMinute.toString().padStart(2, '0')} at $nextTriggerMillis")
        return nextTriggerMillis
    }

    fun enqueueBackgroundSyncNow(context: Context, replaceExisting: Boolean = false) {
        val appContext = context.applicationContext
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(
                workDataOf(SyncWorker.KEY_IS_BACKGROUND_SYNC to true)
            )
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            SyncWorker.DAILY_SYNC_WORK_NAME,
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelDailySync(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        val syncIntent = Intent(appContext, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_DAILY_SYNC
        }
        val pi = PendingIntent.getBroadcast(
            appContext,
            DAILY_SYNC_REQ_CODE,
            syncIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
        val wm = WorkManager.getInstance(appContext)
        wm.cancelUniqueWork(DAILY_SYNC_BACKUP_WORK_NAME)
        wm.cancelUniqueWork(SyncWorker.DAILY_SYNC_WORK_NAME)
    }
}
