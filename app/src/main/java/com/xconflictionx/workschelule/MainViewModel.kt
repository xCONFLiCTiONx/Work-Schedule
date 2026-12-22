package com.xconflictionx.workschelule

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.xconflictionx.workschelule.data.AppDatabase
import com.xconflictionx.workschelule.data.CustomAlarmEntity
import com.xconflictionx.workschelule.data.PreferencesManager
import com.xconflictionx.workschelule.data.ShiftEntity
import com.xconflictionx.workschelule.data.SyncWorker
import com.xconflictionx.workschelule.utils.AlarmReceiver
import com.xconflictionx.workschelule.utils.AlarmScheduler
import com.xconflictionx.workschelule.utils.DailySyncScheduler
import com.xconflictionx.workschelule.utils.DismissedAlarmStore
import com.xconflictionx.workschelule.utils.SpotifyPlaybackManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getDatabase(application)
    private val shiftDao = db.shiftDao()
    private val customAlarmDao = db.customAlarmDao()
    private val prefs = PreferencesManager(application)
    private val alarmScheduler = AlarmScheduler(application)
    private val workManager = WorkManager.getInstance(application)

    val shifts: Flow<List<ShiftEntity>> = shiftDao.getAllShifts().map { list ->
        val now = System.currentTimeMillis()
        list.filter { it.endTimeMillis >= now }
    }

    val customAlarms: Flow<List<CustomAlarmEntity>> = customAlarmDao.getAllCustomAlarms()

    private val _icsLink = MutableStateFlow("")
    val icsLink: StateFlow<String> = _icsLink.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private val _alarmOffsetMinutes = MutableStateFlow(60)
    val alarmOffsetMinutes: StateFlow<Int> = _alarmOffsetMinutes.asStateFlow()

    private val _maxStartTimeHour = MutableStateFlow(8)
    val maxStartTimeHour: StateFlow<Int> = _maxStartTimeHour.asStateFlow()

    private val _maxStartTimeMinute = MutableStateFlow(0)
    val maxStartTimeMinute: StateFlow<Int> = _maxStartTimeMinute.asStateFlow()

    private val _syncTimeHour = MutableStateFlow(8)
    val syncTimeHour: StateFlow<Int> = _syncTimeHour.asStateFlow()

    private val _syncTimeMinute = MutableStateFlow(0)
    val syncTimeMinute: StateFlow<Int> = _syncTimeMinute.asStateFlow()

    private val _alarmSoundUri = MutableStateFlow<String?>(null)
    val alarmSoundUri: StateFlow<String?> = _alarmSoundUri.asStateFlow()

    private val _alarmSoundName = MutableStateFlow("Default Tone")
    val alarmSoundName: StateFlow<String> = _alarmSoundName.asStateFlow()

    private val _vibrationEnabled = MutableStateFlow(false)
    val vibrationEnabled: StateFlow<Boolean> = _vibrationEnabled.asStateFlow()

    private val _filterShiftsEnabled = MutableStateFlow(true)
    val filterShiftsEnabled: StateFlow<Boolean> = _filterShiftsEnabled.asStateFlow()

    private val _silentWindowEnabled = MutableStateFlow(false)
    val silentWindowEnabled: StateFlow<Boolean> = _silentWindowEnabled.asStateFlow()

    private val _silentStartHour = MutableStateFlow(22)
    val silentStartHour: StateFlow<Int> = _silentStartHour.asStateFlow()

    private val _silentStartMinute = MutableStateFlow(0)
    val silentStartMinute: StateFlow<Int> = _silentStartMinute.asStateFlow()

    private val _silentEndHour = MutableStateFlow(6)
    val silentEndHour: StateFlow<Int> = _silentEndHour.asStateFlow()

    private val _silentEndMinute = MutableStateFlow(0)
    val silentEndMinute: StateFlow<Int> = _silentEndMinute.asStateFlow()

    private val _snoozeDurationMinutes = MutableStateFlow(5)
    val snoozeDurationMinutes: StateFlow<Int> = _snoozeDurationMinutes.asStateFlow()

    private val _globalSnoozeEnabled = MutableStateFlow(true)
    val globalSnoozeEnabled: StateFlow<Boolean> = _globalSnoozeEnabled.asStateFlow()

    private val _spotifyAlarmEnabled = MutableStateFlow(false)
    val spotifyAlarmEnabled: StateFlow<Boolean> = _spotifyAlarmEnabled.asStateFlow()

    private val _spotifyKeepPlayingOnDismiss = MutableStateFlow(true)
    val spotifyKeepPlayingOnDismiss: StateFlow<Boolean> = _spotifyKeepPlayingOnDismiss.asStateFlow()

    private val _spotifyClientId = MutableStateFlow("")
    val spotifyClientId: StateFlow<String> = _spotifyClientId.asStateFlow()

    private val _spotifyConnected = MutableStateFlow(false)
    val spotifyConnected: StateFlow<Boolean> = _spotifyConnected.asStateFlow()

    private val _spotifyUserName = MutableStateFlow<String?>(null)
    val spotifyUserName: StateFlow<String?> = _spotifyUserName.asStateFlow()

    private val _spotifyStatusMessage = MutableStateFlow<String?>(null)
    val spotifyStatusMessage: StateFlow<String?> = _spotifyStatusMessage.asStateFlow()

    private val _lastSyncTimeMillis = MutableStateFlow(0L)
    val lastSyncTimeMillis: StateFlow<Long> = _lastSyncTimeMillis.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    init {
        viewModelScope.launch { prefs.icsLinkFlow.collect { _icsLink.value = it.orEmpty() } }
        viewModelScope.launch { prefs.alarmOffsetMinutesFlow.collect { _alarmOffsetMinutes.value = it } }
        viewModelScope.launch { prefs.maxStartTimeHourFlow.collect { _maxStartTimeHour.value = it } }
        viewModelScope.launch { prefs.maxStartTimeMinuteFlow.collect { _maxStartTimeMinute.value = it } }
        viewModelScope.launch { prefs.syncTimeHourFlow.collect { _syncTimeHour.value = it } }
        viewModelScope.launch { prefs.syncTimeMinuteFlow.collect { _syncTimeMinute.value = it } }
        viewModelScope.launch { prefs.alarmSoundUriFlow.collect { _alarmSoundUri.value = it } }
        viewModelScope.launch { prefs.alarmSoundNameFlow.collect { _alarmSoundName.value = it } }
        viewModelScope.launch { prefs.vibrationEnabledFlow.collect { _vibrationEnabled.value = it } }
        viewModelScope.launch { prefs.filterShiftsEnabledFlow.collect { _filterShiftsEnabled.value = it } }
        viewModelScope.launch { prefs.silentWindowEnabledFlow.collect { _silentWindowEnabled.value = it } }
        viewModelScope.launch { prefs.silentStartHourFlow.collect { _silentStartHour.value = it } }
        viewModelScope.launch { prefs.silentStartMinuteFlow.collect { _silentStartMinute.value = it } }
        viewModelScope.launch { prefs.silentEndHourFlow.collect { _silentEndHour.value = it } }
        viewModelScope.launch { prefs.silentEndMinuteFlow.collect { _silentEndMinute.value = it } }
        viewModelScope.launch { prefs.snoozeDurationMinutesFlow.collect { _snoozeDurationMinutes.value = it } }
        viewModelScope.launch { prefs.globalSnoozeEnabledFlow.collect { _globalSnoozeEnabled.value = it } }
        viewModelScope.launch { prefs.spotifyAlarmEnabledFlow.collect { _spotifyAlarmEnabled.value = it } }
        viewModelScope.launch { prefs.spotifyKeepPlayingOnDismissFlow.collect { _spotifyKeepPlayingOnDismiss.value = it } }
        viewModelScope.launch { prefs.spotifyClientIdFlow.collect { _spotifyClientId.value = it } }
        viewModelScope.launch { prefs.spotifyAccessTokenFlow.collect { _spotifyConnected.value = !it.isNullOrBlank() } }
        viewModelScope.launch { prefs.spotifyUserNameFlow.collect { _spotifyUserName.value = it } }
        viewModelScope.launch { prefs.lastSyncTimeMillisFlow.collect { _lastSyncTimeMillis.value = it } }
        viewModelScope.launch { prefs.lastSyncErrorFlow.collect { _lastSyncError.value = it } }
        viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow("manual_sync").collect { infos ->
                _isSyncing.value = infos.any {
                    it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
                }
                val latest = infos.firstOrNull()
                _syncError.value = when (latest?.state) {
                    WorkInfo.State.FAILED -> latest.outputData.getString("error") ?: "Calendar sync failed"
                    WorkInfo.State.SUCCEEDED, WorkInfo.State.RUNNING -> null
                    else -> _syncError.value
                }
            }
        }
        viewModelScope.launch {
            val savedLink = prefs.icsLinkFlow.first()?.trim().orEmpty()
            val syncHour = prefs.syncTimeHourFlow.first()
            val syncMinute = prefs.syncTimeMinuteFlow.first()
            val lastSync = prefs.lastSyncTimeMillisFlow.first()
            if (savedLink.isNotBlank()) {
                DailySyncScheduler.scheduleDailySync(getApplication(), syncHour, syncMinute)
                if (DailySyncScheduler.isDailySyncOverdue(syncHour, syncMinute, lastSync)) {
                    DailySyncScheduler.enqueueBackgroundSyncNow(getApplication())
                }
            }

            val now = System.currentTimeMillis()
            shiftDao.getAllShiftsOnce().forEach { shift ->
                val alarmTime = shift.alarmScheduledTimeMillis
                if (alarmTime != null && alarmTime > now && !DismissedAlarmStore.isShiftDismissed(getApplication(), shift.uid)) {
                    alarmScheduler.scheduleShiftAlarmById(shift.uid, alarmTime)
                }
            }
        }
    }

    fun saveIcsLinkAndSync(link: String) {
        viewModelScope.launch {
            val trimmed = link.trim()
            val normalized = when {
                trimmed.startsWith("webcals://", ignoreCase = true) ->
                    "https://" + trimmed.substring("webcals://".length)
                trimmed.startsWith("webcal://", ignoreCase = true) ->
                    "https://" + trimmed.substring("webcal://".length)
                else -> trimmed
            }
            _syncError.value = null
            prefs.setIcsLink(normalized)
            if (normalized.isBlank()) {
                DailySyncScheduler.cancelDailySync(getApplication())
            } else {
                DailySyncScheduler.scheduleDailySync(
                    getApplication(),
                    _syncTimeHour.value,
                    _syncTimeMinute.value
                )
                triggerManualSync()
            }
        }
    }

    fun triggerManualSync() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork("manual_sync", ExistingWorkPolicy.REPLACE, request)
    }

    fun updateAlarmOffsetMinutes(minutes: Int) {
        viewModelScope.launch {
            prefs.setAlarmOffsetMinutes(minutes.coerceIn(5, 360))
            recalculateAutoShiftAlarms()
        }
    }

    fun updateMaxStartTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            prefs.setMaxStartTime(hour, minute)
            recalculateAutoShiftAlarms()
        }
    }

    fun updateSyncTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            prefs.setSyncTime(hour, minute)
            if (_icsLink.value.isNotBlank()) {
                DailySyncScheduler.scheduleDailySync(getApplication(), hour, minute)
            }
        }
    }

    fun updateAlarmSound(uri: String?, name: String) {
        viewModelScope.launch {
            prefs.setAlarmSound(uri, name)
        }
    }

    fun updateVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setVibrationEnabled(enabled) }
    }

    fun updateFilterShiftsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setFilterShiftsEnabled(enabled)
            recalculateAutoShiftAlarms()
        }
    }

    fun updateSilentWindowEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setSilentWindowEnabled(enabled) }
    }

    fun updateSilentStart(hour: Int, minute: Int) {
        viewModelScope.launch { prefs.setSilentStart(hour, minute) }
    }

    fun updateSilentEnd(hour: Int, minute: Int) {
        viewModelScope.launch { prefs.setSilentEnd(hour, minute) }
    }

    fun updateSnoozeDurationMinutes(minutes: Int) {
        viewModelScope.launch { prefs.setSnoozeDurationMinutes(minutes.coerceIn(1, 60)) }
    }

    fun updateGlobalSnoozeEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setGlobalSnoozeEnabled(enabled) }
    }

    fun updateSpotifyAlarmEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setSpotifyAlarmEnabled(enabled) }
    }

    fun updateSpotifyKeepPlayingOnDismiss(keepPlaying: Boolean) {
        viewModelScope.launch { prefs.setSpotifyKeepPlayingOnDismiss(keepPlaying) }
    }

    fun updateSpotifyClientId(clientId: String) {
        viewModelScope.launch { prefs.setSpotifyClientId(clientId) }
    }

    fun startSpotifyLogin(context: Context, clientId: String) {
        val trimmed = clientId.trim()
        if (trimmed.isBlank()) {
            _spotifyStatusMessage.value = "Enter your Spotify Client ID first."
            return
        }
        viewModelScope.launch {
            _spotifyStatusMessage.value = null
            val intent = SpotifyPlaybackManager.createAuthIntent(prefs, trimmed)
            runCatching { context.startActivity(intent) }
                .onFailure { e -> _spotifyStatusMessage.value = "Could not open browser: ${e.message}" }
        }
    }

    fun handleSpotifyAuthCallback(uri: Uri) {
        viewModelScope.launch {
            _spotifyStatusMessage.value = "Completing Spotify login..."
            val result = SpotifyPlaybackManager.handleAuthCallback(uri, prefs)
            _spotifyStatusMessage.value = result.fold(
                onSuccess = { name -> "Connected to Spotify as $name" },
                onFailure = { e -> e.message ?: "Spotify login failed" }
            )
        }
    }

    fun disconnectSpotify() {
        viewModelScope.launch {
            prefs.clearSpotifyAuth()
            _spotifyStatusMessage.value = "Disconnected Spotify Web API."
        }
    }

    fun testSpotifyAlarm() {
        viewModelScope.launch {
            _spotifyStatusMessage.value = "Testing Spotify resume (local-first)..."
            val started = SpotifyPlaybackManager.resumePlaybackLocalFirst(getApplication(), prefs)
            _spotifyStatusMessage.value = if (started) {
                "Spotify resumed successfully in the background!"
            } else {
                "Spotify did not start. Alarms will automatically fall back to your alarm tone."
            }
        }
    }

    fun toggleShiftAlarm(shift: ShiftEntity, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                DismissedAlarmStore.clearShiftDismissed(getApplication(), shift.uid)
                val offsetMs = _alarmOffsetMinutes.value * 60_000L
                val alarmTime = shift.startTimeMillis - offsetMs
                if (alarmTime > System.currentTimeMillis()) {
                    shiftDao.updateShift(shift.copy(alarmScheduledTimeMillis = alarmTime, isManualOverride = true))
                    alarmScheduler.scheduleShiftAlarmById(shift.uid, alarmTime)
                }
            } else {
                val existingAlarm = shift.alarmScheduledTimeMillis ?: 0L
                DismissedAlarmStore.markShiftDismissed(getApplication(), shift.uid, existingAlarm)
                shiftDao.dismissShiftAlarm(shift.uid)
                alarmScheduler.cancelShiftAlarm(shift.uid)
                alarmScheduler.cancelSnooze(shift.uid, -1)
            }
        }
    }

    fun updateShiftAlarmTime(shift: ShiftEntity, hour: Int, minute: Int) {
        viewModelScope.launch {
            val shiftDate = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(shift.startTimeMillis),
                ZoneId.systemDefault()
            ).toLocalDate()
            val newAlarmTime = LocalDateTime.of(shiftDate, LocalTime.of(hour, minute))
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            DismissedAlarmStore.clearShiftDismissed(getApplication(), shift.uid)
            shiftDao.updateShift(shift.copy(alarmScheduledTimeMillis = newAlarmTime, isManualOverride = true))
            if (newAlarmTime > System.currentTimeMillis()) {
                alarmScheduler.scheduleShiftAlarmById(shift.uid, newAlarmTime)
            }
        }
    }

    fun saveCustomAlarm(
        existingId: Int?,
        label: String,
        hour: Int,
        minute: Int,
        daysOfWeek: String,
        dateMillis: Long?,
        isSnoozeEnabled: Boolean
    ) {
        viewModelScope.launch {
            val entity = CustomAlarmEntity(
                id = existingId ?: 0,
                label = label.ifBlank { "Alarm" },
                hour = hour,
                minute = minute,
                daysOfWeek = daysOfWeek,
                dateMillis = dateMillis,
                isEnabled = true,
                isSnoozeEnabled = isSnoozeEnabled
            )
            val id = if (existingId == null || existingId == 0) {
                customAlarmDao.insertCustomAlarm(entity).toInt()
            } else {
                customAlarmDao.updateCustomAlarm(entity)
                existingId
            }
            DismissedAlarmStore.clearCustomAlarmDismissed(getApplication(), id)
            alarmScheduler.cancelCustomAlarm(id)
            alarmScheduler.scheduleCustomAlarm(entity.copy(id = id))
        }
    }

    fun toggleCustomAlarm(alarm: CustomAlarmEntity, enabled: Boolean) {
        viewModelScope.launch {
            val updated = alarm.copy(isEnabled = enabled)
            customAlarmDao.updateCustomAlarm(updated)
            if (enabled) {
                DismissedAlarmStore.clearCustomAlarmDismissed(getApplication(), alarm.id)
                alarmScheduler.scheduleCustomAlarm(updated)
            } else {
                alarmScheduler.cancelCustomAlarm(alarm.id)
                alarmScheduler.cancelSnooze(null, alarm.id)
            }
        }
    }

    fun deleteCustomAlarm(alarm: CustomAlarmEntity) {
        viewModelScope.launch {
            alarmScheduler.cancelCustomAlarm(alarm.id)
            alarmScheduler.cancelSnooze(null, alarm.id)
            DismissedAlarmStore.clearCustomAlarmDismissed(getApplication(), alarm.id)
            customAlarmDao.deleteCustomAlarm(alarm)
        }
    }

    fun dismissAlarm(shiftId: String?, customAlarmId: Int?) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (shiftId != null) {
                DismissedAlarmStore.markShiftDismissed(app, shiftId, System.currentTimeMillis())
                shiftDao.dismissShiftAlarm(shiftId)
                alarmScheduler.cancelShiftAlarm(shiftId)
                alarmScheduler.cancelSnooze(shiftId, -1)
            } else if (customAlarmId != null) {
                alarmScheduler.cancelSnooze(null, customAlarmId)
                val alarm = customAlarmDao.getCustomAlarmById(customAlarmId)
                if (alarm != null) {
                    if (alarm.daysOfWeek.isEmpty()) {
                        customAlarmDao.updateCustomAlarm(alarm.copy(isEnabled = false))
                        alarmScheduler.cancelCustomAlarm(customAlarmId)
                    } else {
                        alarmScheduler.scheduleCustomAlarm(
                            alarm,
                            afterMillis = System.currentTimeMillis() + 60_000L
                        )
                    }
                }
            }

            val notificationManager = app.getSystemService(NotificationManager::class.java)
            notificationManager.cancel(AlarmReceiver.RINGING_NOTIFICATION_ID)
            val baseId = shiftId?.hashCode() ?: customAlarmId?.takeIf { it != -1 }?.plus(1_000_000)
            if (baseId != null) {
                notificationManager.cancel(baseId)
                notificationManager.cancel(baseId + 8_000_000)
            }
        }
    }

    private suspend fun recalculateAutoShiftAlarms() {
        val now = System.currentTimeMillis()
        val offsetMs = _alarmOffsetMinutes.value * 60_000L
        val filterEnabled = _filterShiftsEnabled.value
        val maxStartTime = LocalTime.of(_maxStartTimeHour.value, _maxStartTimeMinute.value)

        shiftDao.getAllShiftsOnce().forEach { shift ->
            if (shift.isManualOverride) return@forEach
            if (DismissedAlarmStore.isShiftDismissed(getApplication(), shift.uid)) return@forEach

            val startLocal = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(shift.startTimeMillis),
                ZoneId.systemDefault()
            )
            val matchesFilter = !filterEnabled || !startLocal.toLocalTime().isAfter(maxStartTime)
            val newAlarmTime = if (matchesFilter) (shift.startTimeMillis - offsetMs).takeIf { it > now } else null

            shiftDao.updateShift(shift.copy(alarmScheduledTimeMillis = newAlarmTime))
            if (newAlarmTime != null) {
                alarmScheduler.scheduleShiftAlarmById(shift.uid, newAlarmTime)
            } else {
                alarmScheduler.cancelShiftAlarm(shift.uid)
            }
        }
    }
}
