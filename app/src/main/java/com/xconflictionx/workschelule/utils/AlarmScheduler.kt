package com.xconflictionx.workschelule.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.xconflictionx.workschelule.data.CustomAlarmEntity
import com.xconflictionx.workschelule.data.ReminderEntity
import com.xconflictionx.workschelule.data.ReminderType
import com.xconflictionx.workschelule.data.Shift
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar

class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun scheduleShiftAlarm(shift: Shift, triggerAtMillis: Long) {
        scheduleShiftAlarmById(shift.uid, triggerAtMillis)
    }

    fun scheduleShiftAlarmById(shiftId: String, triggerAtMillis: Long) {
        val now = System.currentTimeMillis()
        if (triggerAtMillis <= now) {
            Log.w(TAG, "Skipping shift alarm in the past: $shiftId")
            return
        }
        if (DismissedAlarmStore.isShiftDismissed(context, shiftId)) {
            Log.i(TAG, "Skipping shift alarm already dismissed by user: $shiftId")
            return
        }

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "Work")
            putExtra(EXTRA_SHIFT_ID, shiftId)
            putExtra(EXTRA_ALARM_TIME, triggerAtMillis)
            putExtra(EXTRA_SNOOZE_ENABLED, true)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            shiftId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtMillis, pendingIntent),
                pendingIntent
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to schedule shift alarm: exact alarm permission missing", e)
        }

        val preAlarmTime = triggerAtMillis - PRE_ALARM_LEAD_MS
        if (preAlarmTime > now) {
            val preIntent = Intent(context, AlarmReceiver::class.java).apply {
                putExtra(EXTRA_TITLE, "Work")
                putExtra(EXTRA_SHIFT_ID, shiftId)
                putExtra(EXTRA_IS_PRE_ALARM, true)
                putExtra(EXTRA_ALARM_TIME, triggerAtMillis)
                putExtra(EXTRA_SNOOZE_ENABLED, true)
            }
            val prePendingIntent = PendingIntent.getBroadcast(
                context,
                shiftId.hashCode() + PRE_ALARM_SHIFT_OFFSET,
                preIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setWindow(
                AlarmManager.RTC_WAKEUP,
                preAlarmTime,
                PRE_ALARM_WINDOW_MS,
                prePendingIntent
            )
        }
    }

    fun cancelShiftAlarm(shiftId: String) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val mainPi = PendingIntent.getBroadcast(
            context,
            shiftId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (mainPi != null) {
            alarmManager.cancel(mainPi)
            mainPi.cancel()
        }

        val prePi = PendingIntent.getBroadcast(
            context,
            shiftId.hashCode() + PRE_ALARM_SHIFT_OFFSET,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (prePi != null) {
            alarmManager.cancel(prePi)
            prePi.cancel()
        }
    }

    fun scheduleCustomAlarm(alarm: CustomAlarmEntity, afterMillis: Long = System.currentTimeMillis()) {
        if (!alarm.isEnabled) return

        var triggerAtMillis = calculateNextTriggerTime(alarm, afterMillis) ?: return
        if (triggerAtMillis <= System.currentTimeMillis()) return

        // If this exact occurrence was already dismissed (e.g., from the 1-hour pre-alarm notification),
        // advance repeating alarms to the next occurrence after the dismissed time, or skip one-shot alarms.
        if (DismissedAlarmStore.isCustomAlarmOccurrenceDismissed(context, alarm.id, triggerAtMillis)) {
            if (alarm.daysOfWeek.isNotEmpty()) {
                val nextAfterDismissed = calculateNextTriggerTime(alarm, triggerAtMillis + 60_000L)
                if (nextAfterDismissed == null || nextAfterDismissed <= System.currentTimeMillis()) {
                    return
                }
                triggerAtMillis = nextAfterDismissed
            } else {
                Log.i(TAG, "Skipping custom alarm already dismissed by user: id=${alarm.id}")
                return
            }
        }

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, alarm.label)
            putExtra(EXTRA_CUSTOM_ALARM_ID, alarm.id)
            putExtra(EXTRA_ALARM_TIME, triggerAtMillis)
            putExtra(EXTRA_SNOOZE_ENABLED, alarm.isSnoozeEnabled)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            CUSTOM_ALARM_REQ_OFFSET + alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtMillis, pendingIntent),
                pendingIntent
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to schedule custom alarm: exact alarm permission missing", e)
        }

        val preAlarmTime = triggerAtMillis - PRE_ALARM_LEAD_MS
        if (preAlarmTime > System.currentTimeMillis()) {
            val preIntent = Intent(context, AlarmReceiver::class.java).apply {
                putExtra(EXTRA_TITLE, alarm.label)
                putExtra(EXTRA_CUSTOM_ALARM_ID, alarm.id)
                putExtra(EXTRA_IS_PRE_ALARM, true)
                putExtra(EXTRA_ALARM_TIME, triggerAtMillis)
                putExtra(EXTRA_SNOOZE_ENABLED, alarm.isSnoozeEnabled)
            }
            val prePendingIntent = PendingIntent.getBroadcast(
                context,
                alarm.id + PRE_ALARM_CUSTOM_OFFSET,
                preIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setWindow(
                AlarmManager.RTC_WAKEUP,
                preAlarmTime,
                PRE_ALARM_WINDOW_MS,
                prePendingIntent
            )
        }
    }

    fun cancelCustomAlarm(alarmId: Int) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val mainPi = PendingIntent.getBroadcast(
            context,
            CUSTOM_ALARM_REQ_OFFSET + alarmId,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (mainPi != null) {
            alarmManager.cancel(mainPi)
            mainPi.cancel()
        }

        val prePi = PendingIntent.getBroadcast(
            context,
            alarmId + PRE_ALARM_CUSTOM_OFFSET,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (prePi != null) {
            alarmManager.cancel(prePi)
            prePi.cancel()
        }
    }

    fun scheduleReminder(reminder: ReminderEntity) {
        if (!reminder.isEnabled) return

        val triggerAtMillis = calculateNextReminderTriggerTime(reminder) ?: return
        if (triggerAtMillis <= System.currentTimeMillis()) return

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, reminder.label)
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_IS_REMINDER, true)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REMINDER_REQ_OFFSET + reminder.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtMillis, pendingIntent),
                pendingIntent
            )
            Log.d(TAG, "Scheduled reminder: ${reminder.label} at $triggerAtMillis")
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to schedule reminder: exact alarm permission missing", e)
        }
    }

    fun cancelReminder(reminderId: Int) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REMINDER_REQ_OFFSET + reminderId,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    companion object {
        private const val TAG = "AlarmScheduler"
        const val PRE_ALARM_LEAD_MS = 3_600_000L // 1 hour
        const val PRE_ALARM_WINDOW_MS = 600_000L // 10 minutes
        const val PRE_ALARM_SHIFT_OFFSET = 500_000
        const val CUSTOM_ALARM_REQ_OFFSET = 1_000_000
        const val PRE_ALARM_CUSTOM_OFFSET = 1_500_000
        const val REMINDER_REQ_OFFSET = 2_000_000

        const val EXTRA_TITLE = "EXTRA_TITLE"
        const val EXTRA_SHIFT_ID = "EXTRA_SHIFT_ID"
        const val EXTRA_CUSTOM_ALARM_ID = "EXTRA_CUSTOM_ALARM_ID"
        const val EXTRA_REMINDER_ID = "EXTRA_REMINDER_ID"
        const val EXTRA_IS_REMINDER = "EXTRA_IS_REMINDER"
        const val EXTRA_IS_PRE_ALARM = "EXTRA_IS_PRE_ALARM"
        const val EXTRA_ALARM_TIME = "EXTRA_ALARM_TIME"
        const val EXTRA_SNOOZE_ENABLED = "EXTRA_SNOOZE_ENABLED"
        const val EXTRA_SNOOZE_MINUTES = "EXTRA_SNOOZE_MINUTES"

        fun calculateNextTriggerTime(
            alarm: CustomAlarmEntity,
            referenceMillis: Long = System.currentTimeMillis()
        ): Long? {
            if (!alarm.isEnabled) return null

            if (alarm.dateMillis != null) {
                val date = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(alarm.dateMillis),
                    ZoneId.systemDefault()
                ).toLocalDate()
                return LocalDateTime.of(date, LocalTime.of(alarm.hour, alarm.minute))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }

            if (alarm.daysOfWeek.isEmpty()) {
                val ref = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(referenceMillis),
                    ZoneId.systemDefault()
                )
                var candidate = LocalDateTime.of(ref.toLocalDate(), LocalTime.of(alarm.hour, alarm.minute))
                if (!candidate.isAfter(ref)) {
                    candidate = candidate.plusDays(1)
                }
                return candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }

            val days = alarm.daysOfWeek
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
            if (days.isEmpty()) return null

            val refCal = Calendar.getInstance().apply { timeInMillis = referenceMillis }
            val targetCal = Calendar.getInstance().apply {
                timeInMillis = referenceMillis
                set(Calendar.HOUR_OF_DAY, alarm.hour)
                set(Calendar.MINUTE, alarm.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val refDow = refCal.get(Calendar.DAY_OF_WEEK)
            var daysToAdd = 0
            if (!days.contains(refDow) || !targetCal.after(refCal)) {
                daysToAdd = -1
                for (offset in 1..7) {
                    val candidateDow = ((refDow - 1 + offset) % 7) + 1
                    if (days.contains(candidateDow)) {
                        daysToAdd = offset
                        break
                    }
                }
            }
            if (daysToAdd == -1) return null

            targetCal.add(Calendar.DAY_OF_YEAR, daysToAdd)
            return targetCal.timeInMillis
        }

        fun calculateNextReminderTriggerTime(reminder: ReminderEntity): Long? {
            if (!reminder.isEnabled) return null
            return when (reminder.type) {
                ReminderType.ONE_TIME -> {
                    val dateMillis = reminder.dateMillis
                    if (dateMillis != null) {
                        val date = LocalDateTime.ofInstant(
                            Instant.ofEpochMilli(dateMillis),
                            ZoneId.systemDefault()
                        ).toLocalDate()
                        LocalDateTime.of(date, LocalTime.of(reminder.hour, reminder.minute))
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    } else {
                        val now = LocalDateTime.now()
                        var candidate = LocalDateTime.of(now.toLocalDate(), LocalTime.of(reminder.hour, reminder.minute))
                        if (candidate.isBefore(now)) candidate = candidate.plusDays(1)
                        candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                }
                ReminderType.DAILY, ReminderType.DAY_OFF -> {
                    val now = LocalDateTime.now()
                    var candidate = LocalDateTime.of(now.toLocalDate(), LocalTime.of(reminder.hour, reminder.minute))
                    if (candidate.isBefore(now)) candidate = candidate.plusDays(1)
                    candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }
                ReminderType.WEEKLY -> {
                    val days = reminder.daysOfWeek
                        .split(",")
                        .mapNotNull { it.trim().toIntOrNull() }
                    if (days.isEmpty()) return null

                    val nowCal = Calendar.getInstance()
                    val targetCal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, reminder.hour)
                        set(Calendar.MINUTE, reminder.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val currentDow = nowCal.get(Calendar.DAY_OF_WEEK)
                    var daysToAdd = 0
                    if (!days.contains(currentDow) || !targetCal.after(nowCal)) {
                        daysToAdd = -1
                        for (offset in 1..7) {
                            val candidateDow = ((currentDow - 1 + offset) % 7) + 1
                            if (days.contains(candidateDow)) {
                                daysToAdd = offset
                                break
                            }
                        }
                    }
                    if (daysToAdd == -1) return null
                    targetCal.add(Calendar.DAY_OF_YEAR, daysToAdd)
                    targetCal.timeInMillis
                }
            }
        }
    }
}
