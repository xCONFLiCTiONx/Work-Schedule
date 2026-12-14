package com.xconflictionx.workschelule.utils

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.xconflictionx.workschelule.data.AppDatabase
import com.xconflictionx.workschelule.data.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isSupportedAction = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)

        if (!isSupportedAction) return

        Log.d(TAG, "Re-scheduling alarms & daily sync on $action")
        val db = AppDatabase.getDatabase(context)
        val scheduler = AlarmScheduler(context)
        val prefs = PreferencesManager(context)
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                db.shiftDao().getAllShiftsOnce().forEach { shift ->
                    val alarmTime = shift.alarmScheduledTimeMillis
                    if (alarmTime != null && alarmTime > now) {
                        scheduler.scheduleShiftAlarmById(shift.uid, alarmTime)
                    }
                }
                db.customAlarmDao().getAllCustomAlarmsOnce().forEach { alarm ->
                    if (alarm.isEnabled) {
                        scheduler.scheduleCustomAlarm(alarm)
                    }
                }
                db.reminderDao().getAllRemindersOnce().forEach { reminder ->
                    if (reminder.isEnabled) {
                        scheduler.scheduleReminder(reminder)
                    }
                }

                val icsLink = prefs.icsLinkFlow.first()?.trim().orEmpty()
                if (icsLink.isNotBlank()) {
                    val syncHour = prefs.syncTimeHourFlow.first()
                    val syncMinute = prefs.syncTimeMinuteFlow.first()
                    val lastSyncMillis = prefs.lastSyncTimeMillisFlow.first()
                    DailySyncScheduler.scheduleDailySync(context, syncHour, syncMinute)
                    if (DailySyncScheduler.isDailySyncOverdue(syncHour, syncMinute, lastSyncMillis)) {
                        DailySyncScheduler.enqueueBackgroundSyncNow(context)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reschedule alarms/sync on $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
