package com.xconflictionx.workschelule.utils

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.xconflictionx.workschelule.AlarmActivity
import com.xconflictionx.workschelule.MainActivity
import com.xconflictionx.workschelule.data.AppDatabase
import com.xconflictionx.workschelule.data.PreferencesManager
import com.xconflictionx.workschelule.data.ReminderType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        // 0. Handle exact daily calendar sync alarm
        if (action == ACTION_DAILY_SYNC) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefs = PreferencesManager(context)
                    val icsLink = prefs.icsLinkFlow.first()?.trim().orEmpty()
                    if (icsLink.isNotBlank()) {
                        val syncHour = prefs.syncTimeHourFlow.first()
                        val syncMinute = prefs.syncTimeMinuteFlow.first()
                        DailySyncScheduler.scheduleDailySync(
                            context = context,
                            syncHour = syncHour,
                            syncMinute = syncMinute,
                            minLeadSeconds = 120L
                        )
                        DailySyncScheduler.enqueueBackgroundSyncNow(context, replaceExisting = true)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling daily sync alarm", e)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val shiftId = intent.getStringExtra(AlarmScheduler.EXTRA_SHIFT_ID)
        val customAlarmId = intent.getIntExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, -1)
        val reminderId = intent.getIntExtra(AlarmScheduler.EXTRA_REMINDER_ID, -1)
        val isReminder = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_REMINDER, false)
        val alarmTime = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_TIME, 0L)

        // 1. Handle Dismiss action (from 1-hour pre-alarm notification, snooze notification, or reminder)
        if (action == ACTION_DISMISS_ALARM) {
            handleDismiss(context, shiftId, customAlarmId, reminderId, alarmTime)
            return
        }

        // 2. Handle Reminder trigger
        if (isReminder && reminderId != -1) {
            val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder"
            handleReminderTrigger(context, reminderId, title)
            return
        }

        // 3. Handle Snooze action
        if (action == ACTION_SNOOZE_ALARM) {
            val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Work"
            val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, -1).let {
                if (it > 0) it else runBlocking { PreferencesManager(context).snoozeDurationMinutesFlow.first() }
            }
            handleSnooze(context, title, shiftId, customAlarmId, snoozeMinutes)
            return
        }

        val isPreAlarm = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_PRE_ALARM, false)
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Work Alarm"
        val snoozeEnabled = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, false)

        // 4. Handle 1-hour Pre-Alarm silent notification
        if (isPreAlarm) {
            if (alarmTime > 0L && alarmTime <= System.currentTimeMillis()) {
                Log.i(TAG, "Skipping stale pre-alarm notification for past trigger: $alarmTime")
                return
            }
            // Do not show pre-alarm notification if this occurrence was already dismissed
            if (shiftId != null && DismissedAlarmStore.isShiftDismissed(context, shiftId)) {
                Log.i(TAG, "Skipping pre-alarm notification for already dismissed shift: $shiftId")
                return
            }
            if (customAlarmId != -1 && DismissedAlarmStore.isCustomAlarmOccurrenceDismissed(context, customAlarmId, alarmTime)) {
                Log.i(TAG, "Skipping pre-alarm notification for already dismissed custom alarm: $customAlarmId")
                return
            }
            showPreAlarmNotification(context, title, shiftId, customAlarmId, alarmTime)
            return
        }

        // 5. Final safety guard: never ring an alarm that was already dismissed early
        if (shiftId != null && DismissedAlarmStore.isShiftDismissed(context, shiftId)) {
            Log.i(TAG, "Suppressed ringing for shift already dismissed from pre-alarm notification: $shiftId")
            cancelAlarmNotifications(context, shiftId, customAlarmId, -1)
            return
        }
        if (customAlarmId != -1 && DismissedAlarmStore.isCustomAlarmOccurrenceDismissed(context, customAlarmId, alarmTime)) {
            Log.i(TAG, "Suppressed ringing for custom alarm already dismissed from pre-alarm notification: $customAlarmId")
            cancelAlarmNotifications(context, shiftId, customAlarmId, -1)
            return
        }

        // 6. Trigger full-screen AlarmActivity + high-priority notification
        triggerAlarm(context, title, shiftId, customAlarmId, snoozeEnabled)
    }

    private fun handleDismiss(
        context: Context,
        shiftId: String?,
        customAlarmId: Int,
        reminderId: Int,
        alarmTime: Long
    ) {
        val scheduler = AlarmScheduler(context)

        // Synchronously record dismissal BEFORE cancelling so no concurrent sync or trigger can fire it
        if (shiftId != null) {
            DismissedAlarmStore.markShiftDismissed(context, shiftId, alarmTime)
            scheduler.cancelShiftAlarm(shiftId)
        }
        if (customAlarmId != -1) {
            DismissedAlarmStore.markCustomAlarmDismissed(context, customAlarmId, alarmTime)
            scheduler.cancelCustomAlarm(customAlarmId)
        }
        if (reminderId != -1) {
            scheduler.cancelReminder(reminderId)
        }
        scheduler.cancelSnooze(shiftId, customAlarmId)

        cancelAlarmNotifications(context, shiftId, customAlarmId, reminderId)

        // Persist dismissal in Room DB so SyncWorker / BootReceiver / UI stay in sync
        if (shiftId != null || customAlarmId != -1) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(context)
                    if (shiftId != null) {
                        db.shiftDao().dismissShiftAlarm(shiftId)
                        Log.i(TAG, "Marked shift alarm dismissed in DB: $shiftId")
                    }
                    if (customAlarmId != -1) {
                        val alarm = db.customAlarmDao().getCustomAlarmById(customAlarmId)
                        if (alarm != null) {
                            if (alarm.daysOfWeek.isEmpty()) {
                                // One-time custom alarm: disable it
                                db.customAlarmDao().updateCustomAlarm(alarm.copy(isEnabled = false))
                                Log.i(TAG, "Disabled one-time custom alarm in DB: id=$customAlarmId")
                            } else {
                                // Repeating custom alarm: schedule strictly AFTER the dismissed occurrence
                                val reference = maxOf(alarmTime, System.currentTimeMillis()) + 60_000L
                                scheduler.scheduleCustomAlarm(alarm, afterMillis = reference)
                                Log.i(TAG, "Rescheduled repeating custom alarm for next occurrence: id=$customAlarmId")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error persisting alarm dismissal", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun handleReminderTrigger(context: Context, reminderId: Int, title: String) {
        val db = AppDatabase.getDatabase(context)
        val scheduler = AlarmScheduler(context)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminder = db.reminderDao().getReminderById(reminderId) ?: return@launch
                if (!reminder.isEnabled) return@launch

                var shouldNotify = true
                if (reminder.type == ReminderType.DAY_OFF) {
                    val startOfDay = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val endOfDay = LocalDateTime.now().withHour(23).withMinute(59).withSecond(59)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val shiftsToday = db.shiftDao().getAllShiftsOnce().filter {
                        it.startTimeMillis in startOfDay..endOfDay
                    }
                    if (shiftsToday.isNotEmpty()) {
                        Log.d(TAG, "Reminder skipped: Shift found today for Day Off reminder")
                        shouldNotify = false
                    }
                }

                if (shouldNotify) {
                    showReminderNotification(context, reminder.id, title)
                }

                if (reminder.type == ReminderType.ONE_TIME) {
                    db.reminderDao().updateReminder(reminder.copy(isEnabled = false))
                } else {
                    scheduler.scheduleReminder(reminder)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleSnooze(
        context: Context,
        title: String,
        shiftId: String?,
        customAlarmId: Int,
        snoozeMinutes: Int
    ) {
        // Clear any early-dismissal flag because user explicitly snoozed
        if (shiftId != null) {
            DismissedAlarmStore.clearShiftDismissed(context, shiftId)
        }
        if (customAlarmId != -1) {
            DismissedAlarmStore.clearCustomAlarmDismissed(context, customAlarmId)
        }

        val snoozeTimeMillis = System.currentTimeMillis() + snoozeMinutes * 60_000L
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
            putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_TIME, snoozeTimeMillis)
            putExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, true)
        }
        val reqCode = shiftId?.hashCode()?.plus(AlarmScheduler.SNOOZE_SHIFT_OFFSET)
            ?: (AlarmScheduler.SNOOZE_CUSTOM_OFFSET + customAlarmId)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reqCode,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showAppPi = PendingIntent.getActivity(
            context,
            AlarmScheduler.SHOW_APP_REQ_CODE,
            showAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmManager = context.getSystemService(AlarmManager::class.java)
        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(snoozeTimeMillis, showAppPi),
                pendingIntent
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to schedule snooze: exact alarm permission missing", e)
        }

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val baseId = shiftId?.hashCode() ?: if (customAlarmId != -1) customAlarmId + 1_000_000 else 0
        notificationManager.cancel(baseId)
        notificationManager.cancel(RINGING_NOTIFICATION_ID)

        val channel = NotificationChannel(
            "SNOOZE_NOTIFICATION_CHANNEL",
            "Snoozed Alarms",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)

        val keyBase = shiftId?.hashCode() ?: customAlarmId
        val dismissIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_DISMISS_ALARM
            putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
            if (customAlarmId != -1) putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_TIME, snoozeTimeMillis)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            keyBase + 8_000_000,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeAgainIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_SNOOZE_ALARM
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
            if (customAlarmId != -1) putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
        }
        val snoozeAgainPi = PendingIntent.getBroadcast(
            context,
            keyBase + 9_000_000,
            snoozeAgainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            keyBase + 9_500_000,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formattedTime = DateTimeFormatter.ofPattern("h:mm a").format(
            LocalDateTime.ofInstant(Instant.ofEpochMilli(snoozeTimeMillis), ZoneId.systemDefault())
        )

        val notification = NotificationCompat.Builder(context, "SNOOZE_NOTIFICATION_CHANNEL")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$title (Snoozed)")
            .setContentText("Snoozed for ${snoozeMinutes}m (until $formattedTime)")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openAppPi)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_lock_idle_alarm, "Snooze", snoozeAgainPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPi)
            .setAutoCancel(false)
            .build()

        notificationManager.notify(baseId + 8_000_000, notification)
    }

    private fun triggerAlarm(
        context: Context,
        title: String,
        shiftId: String?,
        customAlarmId: Int,
        snoozeEnabled: Boolean
    ) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            "ALARM_TRIGGER_CHANNEL",
            "Alarm Trigger",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)

        val baseId = shiftId?.hashCode() ?: if (customAlarmId != -1) customAlarmId + 1_000_000 else 0
        notificationManager.cancel(baseId)
        notificationManager.cancel(baseId + 8_000_000)

        val activityIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
            if (customAlarmId != -1) putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
            putExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, snoozeEnabled)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val reqCode = (shiftId?.hashCode() ?: customAlarmId) + 4_000_000
        val fullScreenPi = PendingIntent.getActivity(
            context,
            reqCode,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, "ALARM_TRIGGER_CHANNEL")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText("Alarm ringing")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(RINGING_NOTIFICATION_ID, notification)
        try {
            context.startActivity(activityIntent)
        } catch (_: Exception) {
        }
    }

    private fun cancelAlarmNotifications(
        context: Context,
        shiftId: String?,
        customAlarmId: Int,
        reminderId: Int
    ) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val notifId = when {
            shiftId != null -> shiftId.hashCode()
            customAlarmId != -1 -> customAlarmId + 1_000_000
            reminderId != -1 -> reminderId + 2_000_000
            else -> 0
        }
        if (notifId != 0) {
            notificationManager.cancel(notifId)
            notificationManager.cancel(notifId + 8_000_000)
        }
        notificationManager.cancel(RINGING_NOTIFICATION_ID)
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION_DISMISS_ALARM = "ACTION_DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "ACTION_SNOOZE_ALARM"
        const val ACTION_DAILY_SYNC = "ACTION_DAILY_SYNC"
        const val PRE_ALARM_CHANNEL_ID = "PRE_ALARM_UPCOMING_CHANNEL"
        const val LEGACY_PRE_ALARM_CHANNEL_ID = "PRE_ALARM_SILENT_CHANNEL"
        const val PRE_ALARM_DISMISS_REQ_OFFSET = 3_000_000
        const val RINGING_NOTIFICATION_ID = 1001

        fun showPreAlarmNotification(
            context: Context,
            title: String,
            shiftId: String?,
            customAlarmId: Int,
            alarmTimeMillis: Long
        ) {
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            if (!notificationManager.areNotificationsEnabled()) {
                Log.w(TAG, "Cannot display 1-hour pre-alarm notification: notifications disabled by user")
            }

            runCatching { notificationManager.deleteNotificationChannel(LEGACY_PRE_ALARM_CHANNEL_ID) }

            val channel = NotificationChannel(
                PRE_ALARM_CHANNEL_ID,
                "Upcoming Alarms",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Silent notification shown 1 hour before an alarm so you can dismiss it early"
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)

            val keyBase = shiftId?.hashCode() ?: customAlarmId
            val dismissIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_DISMISS_ALARM
                putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
                if (customAlarmId != -1) putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_TIME, alarmTimeMillis)
            }
            val dismissPi = PendingIntent.getBroadcast(
                context,
                keyBase + PRE_ALARM_DISMISS_REQ_OFFSET,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPi = PendingIntent.getActivity(
                context,
                keyBase + 7_000_000,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val formattedTime = DateTimeFormatter.ofPattern("h:mm a").format(
                LocalDateTime.ofInstant(Instant.ofEpochMilli(alarmTimeMillis), ZoneId.systemDefault())
            )

            val notification = NotificationCompat.Builder(context, PRE_ALARM_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Upcoming Alarm: $title")
                .setContentText("Alarm set for $formattedTime")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSound(null)
                .setVibrate(null)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(openAppPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPi)
                .build()

            val notifId = if (shiftId != null) {
                AlarmScheduler.shiftNotificationId(shiftId)
            } else {
                AlarmScheduler.customAlarmNotificationId(customAlarmId)
            }
            notificationManager.notify(notifId, notification)
        }

        fun showReminderNotification(context: Context, reminderId: Int, title: String) {
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val channel = NotificationChannel(
                "REMINDERS_FINAL_CHANNEL",
                "Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                setShowBadge(true)
                setBypassDnd(true)
                setSound(
                    soundUri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
            notificationManager.createNotificationChannel(channel)

            val dismissIntent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_DISMISS_ALARM
                putExtra(AlarmScheduler.EXTRA_REMINDER_ID, reminderId)
            }
            val dismissPi = PendingIntent.getBroadcast(
                context,
                5_000_000 + reminderId,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val editIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("EXTRA_NAVIGATE_REMINDERS", true)
                putExtra("EXTRA_EDIT_REMINDER_ID", reminderId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val editPi = PendingIntent.getActivity(
                context,
                6_000_000 + reminderId,
                editIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, "REMINDERS_FINAL_CHANNEL")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText("Reminder alert")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setSound(soundUri)
                .setDefaults(NotificationCompat.DEFAULT_VIBRATE)
                .setContentIntent(editPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPi)
                .addAction(android.R.drawable.ic_menu_edit, "Reschedule", editPi)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(reminderId + 2_000_000, notification)
        }
    }
}
