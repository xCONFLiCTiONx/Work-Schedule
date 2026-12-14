package com.xconflictionx.workschelule.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class PreferencesManager(private val context: Context) {
    companion object {
        val ICS_LINK = stringPreferencesKey("ics_link")
        val ALARM_OFFSET_MINUTES = intPreferencesKey("alarm_offset_minutes")
        val MAX_START_TIME_HOUR = intPreferencesKey("max_start_time_hour")
        val MAX_START_TIME_MINUTE = intPreferencesKey("max_start_time_minute")
        val SYNC_TIME_HOUR = intPreferencesKey("sync_time_hour")
        val SYNC_TIME_MINUTE = intPreferencesKey("sync_time_minute")
        val LAST_SYNC_TIME_MILLIS = longPreferencesKey("last_sync_time_millis")
        val LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
        val ALARM_SOUND_URI = stringPreferencesKey("alarm_sound_uri")
        val ALARM_SOUND_NAME = stringPreferencesKey("alarm_sound_name")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val FILTER_SHIFTS_ENABLED = booleanPreferencesKey("filter_shifts_enabled")
        val SILENT_WINDOW_ENABLED = booleanPreferencesKey("silent_window_enabled")
        val SILENT_START_HOUR = intPreferencesKey("silent_start_hour")
        val SILENT_START_MINUTE = intPreferencesKey("silent_start_minute")
        val SILENT_END_HOUR = intPreferencesKey("silent_end_hour")
        val SILENT_END_MINUTE = intPreferencesKey("silent_end_minute")
        val SNOOZE_DURATION_MINUTES = intPreferencesKey("snooze_duration_minutes")
    }

    val icsLinkFlow: Flow<String?> = context.dataStore.data.map { it[ICS_LINK] }
    val alarmOffsetMinutesFlow: Flow<Int> = context.dataStore.data.map { it[ALARM_OFFSET_MINUTES] ?: 60 }
    val maxStartTimeHourFlow: Flow<Int> = context.dataStore.data.map { it[MAX_START_TIME_HOUR] ?: 8 }
    val maxStartTimeMinuteFlow: Flow<Int> = context.dataStore.data.map { it[MAX_START_TIME_MINUTE] ?: 0 }
    val syncTimeHourFlow: Flow<Int> = context.dataStore.data.map { it[SYNC_TIME_HOUR] ?: 8 }
    val syncTimeMinuteFlow: Flow<Int> = context.dataStore.data.map { it[SYNC_TIME_MINUTE] ?: 0 }
    val lastSyncTimeMillisFlow: Flow<Long> = context.dataStore.data.map { it[LAST_SYNC_TIME_MILLIS] ?: 0L }
    val lastSyncErrorFlow: Flow<String?> = context.dataStore.data.map { it[LAST_SYNC_ERROR] }
    val alarmSoundUriFlow: Flow<String?> = context.dataStore.data.map { it[ALARM_SOUND_URI] }
    val alarmSoundNameFlow: Flow<String> = context.dataStore.data.map { it[ALARM_SOUND_NAME] ?: "Default Tone" }
    val vibrationEnabledFlow: Flow<Boolean> = context.dataStore.data.map { it[VIBRATION_ENABLED] ?: false }
    val filterShiftsEnabledFlow: Flow<Boolean> = context.dataStore.data.map { it[FILTER_SHIFTS_ENABLED] ?: true }
    val silentWindowEnabledFlow: Flow<Boolean> = context.dataStore.data.map { it[SILENT_WINDOW_ENABLED] ?: false }
    val silentStartHourFlow: Flow<Int> = context.dataStore.data.map { it[SILENT_START_HOUR] ?: 22 }
    val silentStartMinuteFlow: Flow<Int> = context.dataStore.data.map { it[SILENT_START_MINUTE] ?: 0 }
    val silentEndHourFlow: Flow<Int> = context.dataStore.data.map { it[SILENT_END_HOUR] ?: 6 }
    val silentEndMinuteFlow: Flow<Int> = context.dataStore.data.map { it[SILENT_END_MINUTE] ?: 0 }
    val snoozeDurationMinutesFlow: Flow<Int> = context.dataStore.data.map { it[SNOOZE_DURATION_MINUTES] ?: 5 }

    suspend fun setIcsLink(link: String) {
        context.dataStore.edit { it[ICS_LINK] = link }
    }

    suspend fun setAlarmOffsetMinutes(minutes: Int) {
        context.dataStore.edit { it[ALARM_OFFSET_MINUTES] = minutes }
    }

    suspend fun setMaxStartTime(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[MAX_START_TIME_HOUR] = hour
            it[MAX_START_TIME_MINUTE] = minute
        }
    }

    suspend fun setSyncTime(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[SYNC_TIME_HOUR] = hour
            it[SYNC_TIME_MINUTE] = minute
        }
    }

    suspend fun recordSyncSuccess(timestampMillis: Long) {
        context.dataStore.edit {
            it[LAST_SYNC_TIME_MILLIS] = timestampMillis
            it.remove(LAST_SYNC_ERROR)
        }
    }

    suspend fun recordSyncFailure(error: String) {
        context.dataStore.edit {
            it[LAST_SYNC_ERROR] = error
        }
    }

    suspend fun setAlarmSound(uri: String?, name: String) {
        context.dataStore.edit {
            if (uri != null) it[ALARM_SOUND_URI] = uri else it.remove(ALARM_SOUND_URI)
            it[ALARM_SOUND_NAME] = name
        }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[VIBRATION_ENABLED] = enabled }
    }

    suspend fun setFilterShiftsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[FILTER_SHIFTS_ENABLED] = enabled }
    }

    suspend fun setSilentWindowEnabled(enabled: Boolean) {
        context.dataStore.edit { it[SILENT_WINDOW_ENABLED] = enabled }
    }

    suspend fun setSilentStart(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[SILENT_START_HOUR] = hour
            it[SILENT_START_MINUTE] = minute
        }
    }

    suspend fun setSilentEnd(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[SILENT_END_HOUR] = hour
            it[SILENT_END_MINUTE] = minute
        }
    }

    suspend fun setSnoozeDurationMinutes(minutes: Int) {
        context.dataStore.edit { it[SNOOZE_DURATION_MINUTES] = minutes }
    }
}
