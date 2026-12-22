package com.xconflictionx.workschelule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import com.xconflictionx.workschelule.data.PreferencesManager
import com.xconflictionx.workschelule.ui.theme.WorkScheluleTheme
import com.xconflictionx.workschelule.utils.AlarmReceiver
import com.xconflictionx.workschelule.utils.AlarmScheduler
import com.xconflictionx.workschelule.utils.SpotifyPlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalTime

class AlarmActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var playingViaSpotify: Boolean = false
    private var keepSpotifyOnDestroy: Boolean = false
    private var resolvedSnoozeEnabled: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Work"
        val shiftId = intent.getStringExtra(AlarmScheduler.EXTRA_SHIFT_ID)
        val customAlarmId = intent.getIntExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, -1)
            .takeIf { intent.hasExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID) && it != -1 }
        val intentSnoozeEnabled = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE_ENABLED, false)
        resolvedSnoozeEnabled = if (customAlarmId != null) {
            intentSnoozeEnabled
        } else {
            viewModel.globalSnoozeEnabled.value
        }

        cancelNotifications(shiftId, customAlarmId)

        // Start sound & vibration respecting silent window
        lifecycleScope.launch {
            val prefs = PreferencesManager(applicationContext)
            if (customAlarmId == null) {
                resolvedSnoozeEnabled = prefs.globalSnoozeEnabledFlow.first()
            }
            val soundUri = prefs.alarmSoundUriFlow.first()
            val vibrate = prefs.vibrationEnabledFlow.first()
            val spotifyEnabled = prefs.spotifyAlarmEnabledFlow.first()
            val silentEnabled = prefs.silentWindowEnabledFlow.first()
            var isMuted = false
            if (silentEnabled) {
                val now = LocalTime.now()
                val start = LocalTime.of(prefs.silentStartHourFlow.first(), prefs.silentStartMinuteFlow.first())
                val end = LocalTime.of(prefs.silentEndHourFlow.first(), prefs.silentEndMinuteFlow.first())
                isMuted = if (start.isBefore(end)) {
                    now.isAfter(start) && now.isBefore(end)
                } else {
                    now.isAfter(start) || now.isBefore(end)
                }
            }
            if (!isMuted) {
                if (vibrate) {
                    val vib = getSystemService(Vibrator::class.java)
                    vibrator = vib
                    vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 500), 0))
                }
                if (spotifyEnabled) {
                    val spotifyStarted = SpotifyPlaybackManager.resumePlaybackLocalFirst(applicationContext, prefs)
                    if (spotifyStarted) {
                        playingViaSpotify = true
                    } else {
                        Log.w(TAG, "Spotify unavailable or failed to start; falling back to alarm tone")
                        playAlarmSound(soundUri)
                    }
                } else {
                    playAlarmSound(soundUri)
                }
            }
        }

        // Auto-silence after 10 minutes to prevent battery drain
        lifecycleScope.launch {
            delay(600_000L)
            if (isFinishing || isDestroyed) return@launch
            Log.i(TAG, "Alarm auto-silenced after 10m to prevent battery drain")
            postMissedAlarmNotification(title)
            cancelNotifications(shiftId, customAlarmId)
            keepSpotifyOnDestroy = false
            stopAlarmPlayback(pauseSpotify = true)
            viewModel.dismissAlarm(shiftId, customAlarmId)
            finish()
        }

        setContent {
            WorkScheluleTheme {
                val snoozeMinutes by viewModel.snoozeDurationMinutes.collectAsState()
                val globalSnoozeEnabled by viewModel.globalSnoozeEnabled.collectAsState()
                val effectiveSnoozeEnabled = if (customAlarmId != null) {
                    intentSnoozeEnabled
                } else {
                    globalSnoozeEnabled
                }
                resolvedSnoozeEnabled = effectiveSnoozeEnabled

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AlarmScreen(
                        title = title,
                        snoozeEnabled = effectiveSnoozeEnabled,
                        snoozeMinutes = snoozeMinutes,
                        onDismiss = {
                            cancelNotifications(shiftId, customAlarmId)
                            val keepPlaying = playingViaSpotify && viewModel.spotifyKeepPlayingOnDismiss.value
                            keepSpotifyOnDestroy = keepPlaying
                            stopAlarmPlayback(pauseSpotify = !keepPlaying)
                            viewModel.dismissAlarm(shiftId, customAlarmId)
                            finish()
                        },
                        onSnooze = {
                            cancelNotifications(shiftId, customAlarmId)
                            keepSpotifyOnDestroy = false
                            stopAlarmPlayback(pauseSpotify = true)
                            sendSnoozeBroadcast(title, shiftId, customAlarmId, snoozeMinutes)
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        stopAlarmPlayback(pauseSpotify = !keepSpotifyOnDestroy)
        val shiftId = intent.getStringExtra(AlarmScheduler.EXTRA_SHIFT_ID)
        val customAlarmId = intent.getIntExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, -1)
            .takeIf { intent.hasExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID) && it != -1 }
        cancelNotifications(shiftId, customAlarmId)
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.onKeyDown(keyCode, event)
        }
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Work"
        val shiftId = intent.getStringExtra(AlarmScheduler.EXTRA_SHIFT_ID)
        val customAlarmId = intent.getIntExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, -1)
            .takeIf { intent.hasExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID) && it != -1 }
        val snoozeEnabled = resolvedSnoozeEnabled

        cancelNotifications(shiftId, customAlarmId)
        if (snoozeEnabled) {
            keepSpotifyOnDestroy = false
            stopAlarmPlayback(pauseSpotify = true)
            sendSnoozeBroadcast(title, shiftId, customAlarmId, viewModel.snoozeDurationMinutes.value)
        } else {
            val keepPlaying = playingViaSpotify && viewModel.spotifyKeepPlayingOnDismiss.value
            keepSpotifyOnDestroy = keepPlaying
            stopAlarmPlayback(pauseSpotify = !keepPlaying)
            viewModel.dismissAlarm(shiftId, customAlarmId)
        }
        finish()
        return true
    }

    private fun sendSnoozeBroadcast(title: String, shiftId: String?, customAlarmId: Int?, snoozeMinutes: Int) {
        val snoozeIntent = Intent(applicationContext, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_SNOOZE_ALARM
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_SHIFT_ID, shiftId)
            if (customAlarmId != null) putExtra(AlarmScheduler.EXTRA_CUSTOM_ALARM_ID, customAlarmId)
            putExtra(AlarmScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        }
        sendBroadcast(snoozeIntent)
    }

    private fun playAlarmSound(uriString: String?) {
        if (mediaPlayer != null) return
        val uri = if (uriString.isNullOrEmpty()) {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        } else {
            Uri.parse(uriString)
        }
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(applicationContext, uri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error playing alarm sound", e)
            if (!uriString.isNullOrEmpty()) {
                playAlarmSound(null)
            }
        }
    }

    private fun stopAlarmPlayback(pauseSpotify: Boolean = true) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
        if (playingViaSpotify && pauseSpotify) {
            playingViaSpotify = false
            val appCtx = applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                SpotifyPlaybackManager.pausePlayback(appCtx, PreferencesManager(appCtx))
            }
        }
    }

    private fun cancelNotifications(shiftId: String?, customAlarmId: Int?) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.cancel(AlarmReceiver.RINGING_NOTIFICATION_ID)
        val baseId = shiftId?.hashCode() ?: customAlarmId?.takeIf { it != -1 }?.plus(1_000_000)
        if (baseId != null) {
            notificationManager.cancel(baseId)
            notificationManager.cancel(baseId + 8_000_000)
        }
    }

    private fun postMissedAlarmNotification(title: String) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            "MISSED_ALARM_CHANNEL",
            "Missed Alarms",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, "MISSED_ALARM_CHANNEL")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Missed Alarm: $title")
            .setContentText("Alarm silenced automatically after 10 minutes")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(title.hashCode() + 3_000_000, notification)
    }

    companion object {
        private const val TAG = "AlarmActivity"
    }
}

@Composable
fun AlarmScreen(
    title: String,
    snoozeEnabled: Boolean,
    snoozeMinutes: Int,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displayLarge
        )
        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(80.dp)
        ) {
            Text(
                text = "DISMISS",
                style = MaterialTheme.typography.headlineMedium
            )
        }
        if (snoozeEnabled) {
            OutlinedButton(
                onClick = onSnooze,
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .height(60.dp)
            ) {
                Text(
                    text = "SNOOZE (${snoozeMinutes}m)",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    }
}
