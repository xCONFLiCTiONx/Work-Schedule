package com.xconflictionx.workschelule.data

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.xconflictionx.workschelule.utils.AlarmScheduler
import com.xconflictionx.workschelule.utils.DailySyncScheduler
import com.xconflictionx.workschelule.utils.DismissedAlarmStore
import kotlinx.coroutines.flow.first
import java.time.LocalTime
import java.time.ZoneId

class SyncWorker(
    context: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(context, workerParameters) {

    private val parser = HarriParser()
    private val database = AppDatabase.getDatabase(context)
    private val alarmScheduler = AlarmScheduler(context)
    private val prefs = PreferencesManager(context)

    override suspend fun doWork(): Result {
        val isBackgroundSync = inputData.getBoolean(KEY_IS_BACKGROUND_SYNC, false)
        val onlyIfOverdue = inputData.getBoolean(KEY_ONLY_IF_OVERDUE, false)

        val icsLink = prefs.icsLinkFlow.first()?.trim().orEmpty()
        if (icsLink.isBlank()) {
            Log.d(TAG, "No ICS link configured, skipping sync")
            DailySyncScheduler.cancelDailySync(applicationContext)
            return Result.success()
        }

        val syncHour = prefs.syncTimeHourFlow.first()
        val syncMinute = prefs.syncTimeMinuteFlow.first()
        val lastSyncMillis = prefs.lastSyncTimeMillisFlow.first()

        if (onlyIfOverdue && !DailySyncScheduler.isDailySyncOverdue(syncHour, syncMinute, lastSyncMillis)) {
            Log.d(TAG, "Daily sync already completed recently, skipping backup run")
            DailySyncScheduler.scheduleDailySync(applicationContext, syncHour, syncMinute)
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

            // Record sync success & schedule next daily sync
            prefs.recordSyncSuccess(now)
            DailySyncScheduler.scheduleDailySync(
                context = applicationContext,
                syncHour = syncHour,
                syncMinute = syncMinute,
                minLeadSeconds = if (isBackgroundSync) 120L else 0L
            )

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            val message = e.message ?: "Calendar sync failed"
            runCatching { prefs.recordSyncFailure(message) }
            runCatching {
                DailySyncScheduler.scheduleDailySync(
                    context = applicationContext,
                    syncHour = syncHour,
                    syncMinute = syncMinute,
                    minLeadSeconds = 120L
                )
            }
            if (isBackgroundSync && runAttemptCount < MAX_BACKGROUND_RETRIES) {
                Result.retry()
            } else {
                Result.failure(workDataOf("error" to message))
            }
        }
    }

    companion object {
        private const val TAG = "SyncWorker"
        const val DAILY_SYNC_WORK_NAME = "daily_calendar_sync"
        const val KEY_IS_BACKGROUND_SYNC = "is_background_sync"
        const val KEY_ONLY_IF_OVERDUE = "only_if_overdue"
        const val MAX_BACKGROUND_RETRIES = 4

        suspend fun scheduleNextDailySync(context: Context, prefs: PreferencesManager) {
            val syncHour = prefs.syncTimeHourFlow.first()
            val syncMinute = prefs.syncTimeMinuteFlow.first()
            DailySyncScheduler.scheduleDailySync(context, syncHour, syncMinute)
        }
    }
}
