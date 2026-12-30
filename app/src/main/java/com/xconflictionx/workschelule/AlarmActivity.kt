package com.xconflictionx.workschelule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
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
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class AlarmActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var playingViaSpotify: Boolean = false
    private var keepSpotifyOnDestroy: Boolean = false
    private var resolvedSnoozeEnabled: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = 56
            }
        }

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
                    if (isFinishing || isDestroyed) return@launch
                    if (spotifyStarted) {
                        playingViaSpotify = true
                    } else {
                        Log.w(TAG, "Spotify unavailable or slow to start; falling back to alarm tone")
                        playAlarmSound(soundUri)
                        watchForLateSpotifyPlayback()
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

    private fun watchForLateSpotifyPlayback() {
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        lifecycleScope.launch {
            while (!isFinishing && !isDestroyed && mediaPlayer != null && !playingViaSpotify) {
                delay(300L)
                if (audioManager.isMusicActive) {
                    Log.i(TAG, "Spotify started playing after fallback; stopping backup alarm tone")
                    runCatching { mediaPlayer?.stop() }
                    runCatching { mediaPlayer?.release() }
                    mediaPlayer = null
                    playingViaSpotify = true
                    break
                }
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
    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("h:mm") }
    val amPmFormatter = remember { DateTimeFormatter.ofPattern("a") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEEE, MMM d") }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = LocalTime.now()
            delay(1000L)
        }
    }

    // Dimmed translucent scrim over the blurred wallpaper
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.42f),
                        Color.Black.copy(alpha = 0.56f),
                        Color.Black.copy(alpha = 0.72f)
                    )
                )
            )
            .systemBarsPadding()
            .padding(horizontal = 28.dp, vertical = 40.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top: Date + Live Clock + Alarm Title
            Column(
                modifier = Modifier.padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dateFormatter.format(LocalDate.now()).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    letterSpacing = 2.sp,
                    color = Color.White.copy(alpha = 0.75f)
                )

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = timeFormatter.format(currentTime),
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-2).sp,
                        color = Color.White
                    )
                    Text(
                        text = amPmFormatter.format(currentTime),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Frosted pill for alarm label
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(50)
                        )
                        .padding(horizontal = 22.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Bottom: Frosted Glass Dismiss + Optional Glass Snooze
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Main Frosted Glass Dismiss Button
                val dismissShape = RoundedCornerShape(32.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(dismissShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.28f),
                                    Color.White.copy(alpha = 0.12f)
                                )
                            )
                        )
                        .border(
                            width = 1.5.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.65f),
                                    Color.White.copy(alpha = 0.18f)
                                )
                            ),
                            shape = dismissShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = Color.White),
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AlarmOff,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "DISMISS",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.sp,
                            color = Color.White
                        )
                    }
                }

                if (snoozeEnabled) {
                    val snoozeShape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(58.dp)
                            .clip(snoozeShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.28f),
                                shape = snoozeShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = Color.White),
                                onClick = onSnooze
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Snooze,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "SNOOZE (${snoozeMinutes}m)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.sp,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }
            }
        }
    }
}
