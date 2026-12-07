package com.xconflictionx.workschelule.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.xconflictionx.workschelule.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Log.d("BootReceiver", "Re-scheduling alarms after reboot")
            val db = AppDatabase.getDatabase(context)
            val scheduler = AlarmScheduler(context)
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
                } catch (e: Exception) {
                    Log.e("BootReceiver", "Failed to reschedule alarms after reboot", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
