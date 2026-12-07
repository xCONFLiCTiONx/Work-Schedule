package com.xconflictionx.workschelule.data

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xconflictionx.workschelule.utils.AlarmScheduler
import com.xconflictionx.workschelule.utils.DismissedAlarmStore
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class SyncWorker(
    context: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(context, workerParameters) {

    private val parser = HarriParser()
    private val database = AppDatabase.getDatabase(context)
    private val alarmScheduler = AlarmScheduler(context)
    private val prefs = PreferencesManager(context)

    override suspend fun doWork(): Result {
        val icsLink = prefs.icsLinkFlow.first()?.trim().orEmpty()
        if (icsLink.isBlank()) {
            Log.d(TAG, "No ICS link configured, skipping sync")
            return Result.success()
        }

        return try {
            val offsetMinutes = prefs.alarmOffsetMinutesFlow.first()
            val filterEnabled = prefs.filterShiftsEnabledFlow.first()
            val maxStartHour = prefs.maxStartTimeHourFlow.first()
            val maxStartMinute = prefs.maxStartTimeMinuteFlow.first()
            val maxStartTime = LocalTime.of(maxStartHour, maxStartMinute)

            val fetchedShifts = parser.fetchAndParse(icsLink)
            val existingByUid = database.shiftDao().getAllShiftsOnce().associateBy { it.uid }
            val now = System.currentTimeMillis()
            val activeUids = mutableListOf<String>()

            for (shift in fetchedShifts) {
                activeUids.add(shift.uid)
                val startMillis = shift.startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val endMillis = shift.endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val existing = existingByUid[shift.uid]

                val isShiftChanged = existing == null ||
                    existing.startTimeMillis != startMillis ||
                    existing.endTimeMillis != endMillis

                // Preserve manual overrides and early dismissals unless the shift time actually changed
                val isDismissed = DismissedAlarmStore.isShiftDismissed(applicationContext, shift.uid)
                val alarmTimeMillis: Long?
                val isManualOverride: Boolean

                if (existing != null && existing.isManualOverride && !isShiftChanged) {
                    alarmTimeMillis = existing.alarmScheduledTimeMillis
                    isManualOverride = true
                } else if (isDismissed && !isShiftChanged) {
                    alarmTimeMillis = null
                    isManualOverride = true
                } else {
                    if (isShiftChanged && isDismissed) {
                        DismissedAlarmStore.clearShiftDismissed(applicationContext, shift.uid)
                    }
                    isManualOverride = false
                    val matchesFilter = !filterEnabled || !shift.startTime.toLocalTime().isAfter(maxStartTime)
                    val computedAlarm = startMillis - offsetMinutes * 60_000L
                    alarmTimeMillis = if (matchesFilter && computedAlarm > now) computedAlarm else null
                }

                val entity = ShiftEntity(
                    uid = shift.uid,
                    summary = shift.summary,
                    startTimeMillis = startMillis,
                    endTimeMillis = endMillis,
                    alarmScheduledTimeMillis = alarmTimeMillis,
                    isManualOverride = isManualOverride,
                    lastSyncedMillis = now
                )
                database.shiftDao().insertShift(entity)

                if (alarmTimeMillis != null && alarmTimeMillis > now) {
                    alarmScheduler.scheduleShiftAlarm(shift, alarmTimeMillis)
                } else {
                    alarmScheduler.cancelShiftAlarm(shift.uid)
                }
            }

            // Cancel and remove stale shifts no longer in calendar
            for ((uid, _) in existingByUid) {
                if (uid !in activeUids) {
                    alarmScheduler.cancelShiftAlarm(uid)
                }
            }
            if (activeUids.isNotEmpty()) {
                database.shiftDao().deleteStaleShifts(activeUids)
            }
            database.shiftDao().deletePastShifts(now)

            // Schedule next daily sync
            scheduleNextDailySync(applicationContext, prefs)

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            Result.failure(
                androidx.work.workDataOf("error" to (e.message ?: "Calendar sync failed"))
            )
        }
    }

    companion object {
        private const val TAG = "SyncWorker"
        const val DAILY_SYNC_WORK_NAME = "daily_calendar_sync"

        suspend fun scheduleNextDailySync(context: Context, prefs: PreferencesManager) {
            val syncHour = prefs.syncTimeHourFlow.first()
            val syncMinute = prefs.syncTimeMinuteFlow.first()
            val now = LocalDateTime.now()
            var nextRun = now.withHour(syncHour).withMinute(syncMinute).withSecond(0).withNano(0)
            if (!nextRun.isAfter(now)) {
                nextRun = nextRun.plusDays(1)
            }
            val delayMillis = Duration.between(now, nextRun).toMillis().coerceAtLeast(60_000L)

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                DAILY_SYNC_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
