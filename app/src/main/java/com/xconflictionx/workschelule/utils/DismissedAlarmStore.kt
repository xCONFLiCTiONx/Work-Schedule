package com.xconflictionx.workschelule.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists early alarm dismissals (e.g., from the 1-hour pre-alarm notification) synchronously
 * so that neither AlarmReceiver nor background reschedules (SyncWorker / BootReceiver) can
 * re-arm or ring an alarm occurrence that the user already dismissed.
 */
object DismissedAlarmStore {
    private const val PREFS_NAME = "dismissed_alarms_store"
    private const val RETENTION_GRACE_MS = 12L * 60L * 60L * 1000L // 12 hours past trigger

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun shiftKey(shiftId: String): String = "shift:$shiftId"

    fun customAlarmKey(alarmId: Int, triggerTimeMillis: Long): String {
        // Bucket by minute to avoid millisecond drift when comparing trigger times
        val triggerMinute = triggerTimeMillis / 60_000L
        return "custom:$alarmId:$triggerMinute"
    }

    fun customAlarmPrefix(alarmId: Int): String = "custom:$alarmId:"

    fun markShiftDismissed(context: Context, shiftId: String, alarmTimeMillis: Long) {
        val expiresAt = maxOf(alarmTimeMillis, System.currentTimeMillis()) + RETENTION_GRACE_MS
        prefs(context).edit().putLong(shiftKey(shiftId), expiresAt).commit()
        pruneExpired(context)
    }

    fun clearShiftDismissed(context: Context, shiftId: String) {
        prefs(context).edit().remove(shiftKey(shiftId)).commit()
    }

    fun isShiftDismissed(context: Context, shiftId: String): Boolean {
        val p = prefs(context)
        val expiresAt = p.getLong(shiftKey(shiftId), -1L)
        if (expiresAt <= 0L) return false
        if (System.currentTimeMillis() > expiresAt) {
            p.edit().remove(shiftKey(shiftId)).apply()
            return false
        }
        return true
    }

    fun markCustomAlarmDismissed(context: Context, alarmId: Int, alarmTimeMillis: Long) {
        val expiresAt = maxOf(alarmTimeMillis, System.currentTimeMillis()) + RETENTION_GRACE_MS
        val editor = prefs(context).edit()
        if (alarmTimeMillis > 0L) {
            editor.putLong(customAlarmKey(alarmId, alarmTimeMillis), expiresAt)
        }
        // Also record the latest dismissed trigger timestamp for this alarm ID
        editor.putLong("custom_last:$alarmId", alarmTimeMillis)
        editor.commit()
        pruneExpired(context)
    }

    fun clearCustomAlarmDismissed(context: Context, alarmId: Int) {
        val p = prefs(context)
        val editor = p.edit()
        val prefix = customAlarmPrefix(alarmId)
        for (key in p.all.keys) {
            if (key.startsWith(prefix) || key == "custom_last:$alarmId") {
                editor.remove(key)
            }
        }
        editor.commit()
    }

    fun isCustomAlarmOccurrenceDismissed(
        context: Context,
        alarmId: Int,
        alarmTimeMillis: Long
    ): Boolean {
        val p = prefs(context)
        if (alarmTimeMillis > 0L) {
            val exactKey = customAlarmKey(alarmId, alarmTimeMillis)
            val expiresAt = p.getLong(exactKey, -1L)
            if (expiresAt > System.currentTimeMillis()) {
                return true
            }
        }
        // Fallback: check if the last dismissed trigger time for this alarm matches within +/- 2 minutes
        val lastDismissedTrigger = p.getLong("custom_last:$alarmId", -1L)
        if (lastDismissedTrigger > 0L && alarmTimeMillis > 0L) {
            if (kotlin.math.abs(lastDismissedTrigger - alarmTimeMillis) <= 120_000L) {
                return true
            }
        }
        return false
    }

    fun getLastDismissedCustomAlarmTrigger(context: Context, alarmId: Int): Long {
        return prefs(context).getLong("custom_last:$alarmId", -1L)
    }

    private fun pruneExpired(context: Context) {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val editor = p.edit()
        var changed = false
        for ((key, value) in p.all) {
            if (!key.startsWith("custom_last:") && value is Long && value < now) {
                editor.remove(key)
                changed = true
            }
        }
        if (changed) editor.apply()
    }
}
