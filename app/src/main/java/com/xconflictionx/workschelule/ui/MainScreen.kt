package com.xconflictionx.workschelule.ui

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xconflictionx.workschelule.MainViewModel
import com.xconflictionx.workschelule.data.CustomAlarmEntity
import com.xconflictionx.workschelule.data.ShiftEntity
import com.xconflictionx.workschelule.ui.theme.AppColors
import com.xconflictionx.workschelule.utils.DailySyncScheduler
import com.xconflictionx.workschelule.utils.SpotifyPlaybackManager
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var showAlarmDialog by remember { mutableStateOf(false) }
    var editingAlarm by remember { mutableStateOf<CustomAlarmEntity?>(null) }

    var hasExactAlarm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
            } else true
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        )
    }
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isIgnoringBattery by remember {
        mutableStateOf(
            context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val title = if (uri != null) {
                RingtoneManager.getRingtone(context, uri)?.getTitle(context) ?: "Custom Tone"
            } else {
                "Default Tone"
            }
            viewModel.updateAlarmSound(uri?.toString(), title)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasExactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
                } else true
                hasNotificationPermission = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                hasOverlayPermission = Settings.canDrawOverlays(context)
                isIgnoringBattery = context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName)
                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppColors.Background,
        bottomBar = {
            Column {
                HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                NavigationBar(
                    containerColor = AppColors.NavBar,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Schedule") },
                        label = { Text("Schedule", fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AppColors.Accent,
                            selectedTextColor = AppColors.Accent,
                            indicatorColor = AppColors.AccentTint,
                            unselectedIconColor = AppColors.TextMuted,
                            unselectedTextColor = AppColors.TextMuted
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings", fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AppColors.Accent,
                            selectedTextColor = AppColors.Accent,
                            indicatorColor = AppColors.AccentTint,
                            unselectedIconColor = AppColors.TextMuted,
                            unselectedTextColor = AppColors.TextMuted
                        )
                    )
                }
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingAlarm = null
                        showAlarmDialog = true
                    },
                    containerColor = AppColors.Accent,
                    contentColor = Color(0xFF121214),
                    shape = RoundedCornerShape(16.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New Alarm", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = selectedTab,
            label = "TabTransition"
        ) { tab ->
            if (tab == 0) {
                ScheduleTab(
                    viewModel = viewModel,
                    modifier = Modifier.padding(innerPadding),
                    onEditAlarm = { alarm ->
                        editingAlarm = alarm
                        showAlarmDialog = true
                    },
                    onOpenSettings = { selectedTab = 1 }
                )
            } else {
                SettingsTab(
                    viewModel = viewModel,
                    hasExactAlarm = hasExactAlarm,
                    hasNotificationPermission = hasNotificationPermission,
                    hasOverlayPermission = hasOverlayPermission,
                    isIgnoringBattery = isIgnoringBattery,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onPickAlarmSound = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            viewModel.alarmSoundUri.value?.let {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
                            }
                        }
                        ringtonePickerLauncher.launch(intent)
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }

    if (showAlarmDialog) {
        val globalSnoozeEnabled by viewModel.globalSnoozeEnabled.collectAsState()
        AddEditAlarmDialog(
            existing = editingAlarm,
            defaultSnoozeEnabled = globalSnoozeEnabled,
            onDismiss = { showAlarmDialog = false },
            onSave = { label, hour, minute, days, dateMillis, snooze ->
                viewModel.saveCustomAlarm(
                    existingId = editingAlarm?.id,
                    label = label,
                    hour = hour,
                    minute = minute,
                    daysOfWeek = days,
                    dateMillis = dateMillis,
                    isSnoozeEnabled = snooze
                )
                showAlarmDialog = false
            }
        )
    }
}

@Composable
private fun ScheduleTab(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    onEditAlarm: (CustomAlarmEntity) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val shifts by viewModel.shifts.collectAsState(initial = emptyList())
    val customAlarms by viewModel.customAlarms.collectAsState(initial = emptyList())
    val isSyncing by viewModel.isSyncing.collectAsState()
    val lastSyncTimeMillis by viewModel.lastSyncTimeMillis.collectAsState()
    val savedIcsLink by viewModel.icsLink.collectAsState()

    val timeFormatter = remember { DateTimeFormatter.ofPattern("h:mm a") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM dd") }

    val groupedShifts = remember(shifts) {
        shifts.groupBy { shift ->
            LocalDateTime.ofInstant(
                Instant.ofEpochMilli(shift.startTimeMillis),
                ZoneId.systemDefault()
            ).toLocalDate()
        }
    }

    val nextShift = remember(shifts) {
        val now = System.currentTimeMillis()
        shifts.firstOrNull { it.endTimeMillis > now }
    }

    val activeAlarmCount = remember(shifts, customAlarms) {
        shifts.count { it.alarmScheduledTimeMillis != null } + customAlarms.count { it.isEnabled }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Work Schedule",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (lastSyncTimeMillis > 0L) AppColors.Success else AppColors.TextSubtle
                                )
                        )
                        Text(
                            text = if (lastSyncTimeMillis > 0L) {
                                "Synced ${formatSyncTimestamp(lastSyncTimeMillis, timeFormatter, dateFormatter)}"
                            } else {
                                "Not synced yet"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextMuted
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.Card,
                    border = BorderStroke(1.dp, AppColors.Border)
                ) {
                    if (isSyncing) {
                        Box(
                            modifier = Modifier.size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.Accent
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { viewModel.triggerManualSync() },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Sync Schedule",
                                tint = AppColors.Accent
                            )
                        }
                    }
                }
            }
        }

        // Next Shift Hero Banner
        if (nextShift != null) {
            item {
                NextShiftHeroCard(
                    shift = nextShift,
                    activeAlarmCount = activeAlarmCount,
                    timeFormatter = timeFormatter,
                    dateFormatter = dateFormatter
                )
            }
        }

        // Upcoming Shifts Section Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Upcoming Shifts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )
                if (shifts.isNotEmpty()) {
                    StatusPill(
                        text = "${shifts.size} shift${if (shifts.size == 1) "" else "s"}",
                        containerColor = AppColors.Raised,
                        contentColor = AppColors.TextMuted
                    )
                }
            }
        }

        if (groupedShifts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.CalendarMonth,
                    title = "No upcoming shifts",
                    subtitle = if (savedIcsLink.isBlank()) {
                        "Connect your iCalendar (ICS) link in Settings to automatically import shifts and schedule alarms."
                    } else {
                        "Your calendar is connected, but no upcoming shifts were found."
                    },
                    actionLabel = if (savedIcsLink.isBlank()) "Open Settings" else "Sync Now",
                    onAction = if (savedIcsLink.isBlank()) onOpenSettings else ({ viewModel.triggerManualSync() })
                )
            }
        } else {
            groupedShifts.forEach { (date, dayShifts) ->
                item(key = "date_$date") {
                    DateSectionHeader(date = date, dateFormatter = dateFormatter)
                }
                items(dayShifts, key = { it.uid }) { shift ->
                    ShiftCard(
                        shift = shift,
                        timeFormatter = timeFormatter,
                        onToggleAlarm = { enabled -> viewModel.toggleShiftAlarm(shift, enabled) },
                        onEditAlarmTime = {
                            val currentAlarm = shift.alarmScheduledTimeMillis?.let {
                                LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).toLocalTime()
                            } ?: LocalDateTime.ofInstant(
                                Instant.ofEpochMilli(shift.startTimeMillis),
                                ZoneId.systemDefault()
                            ).toLocalTime().minusMinutes(viewModel.alarmOffsetMinutes.value.toLong())

                            TimePickerDialog(
                                context,
                                { _, h, m -> viewModel.updateShiftAlarmTime(shift, h, m) },
                                currentAlarm.hour,
                                currentAlarm.minute,
                                false
                            ).show()
                        }
                    )
                }
            }
        }

        // Custom Alarms Header
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Custom Alarms",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary
                )
                if (customAlarms.isNotEmpty()) {
                    StatusPill(
                        text = "${customAlarms.count { it.isEnabled }} active",
                        containerColor = AppColors.AccentTint,
                        contentColor = AppColors.AccentHover
                    )
                }
            }
        }

        if (customAlarms.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = AppColors.Card,
                    border = BorderStroke(1.dp, AppColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppColors.Raised),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Alarm,
                                contentDescription = null,
                                tint = AppColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "No custom alarms",
                                style = MaterialTheme.typography.titleSmall,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Tap \"New Alarm\" below to add a one-time or repeating alarm.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextMuted
                            )
                        }
                    }
                }
            }
        } else {
            items(customAlarms, key = { "alarm_${it.id}" }) { alarm ->
                CustomAlarmCard(
                    alarm = alarm,
                    timeFormatter = timeFormatter,
                    dateFormatter = dateFormatter,
                    onClick = { onEditAlarm(alarm) },
                    onToggle = { enabled -> viewModel.toggleCustomAlarm(alarm, enabled) },
                    onDelete = { viewModel.deleteCustomAlarm(alarm) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(84.dp)) }
    }
}

@Composable
private fun NextShiftHeroCard(
    shift: ShiftEntity,
    activeAlarmCount: Int,
    timeFormatter: DateTimeFormatter,
    dateFormatter: DateTimeFormatter
) {
    val startDateTime = remember(shift.startTimeMillis) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(shift.startTimeMillis), ZoneId.systemDefault())
    }
    val endTime = remember(shift.endTimeMillis) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(shift.endTimeMillis), ZoneId.systemDefault()).toLocalTime()
    }
    val today = LocalDate.now()
    val dayLabel = when (startDateTime.toLocalDate()) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> dateFormatter.format(startDateTime.toLocalDate())
    }
    val alarmTimeText = remember(shift.alarmScheduledTimeMillis) {
        shift.alarmScheduledTimeMillis?.let {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).toLocalTime()
            timeFormatter.format(t)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF241A12),
                        AppColors.Card
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        AppColors.Accent.copy(alpha = 0.65f),
                        AppColors.Border
                    )
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "NEXT SHIFT · $dayLabel",
                    containerColor = AppColors.AccentTint,
                    contentColor = AppColors.AccentHover
                )
                StatusPill(
                    text = "$activeAlarmCount alarm${if (activeAlarmCount == 1) "" else "s"} armed",
                    containerColor = AppColors.Raised,
                    contentColor = AppColors.TextMuted
                )
            }

            Text(
                text = shift.summary.ifBlank { "Work Shift" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${timeFormatter.format(startDateTime.toLocalTime())} – ${timeFormatter.format(endTime)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (alarmTimeText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppColors.Accent.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Alarm,
                            contentDescription = null,
                            tint = AppColors.Accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = alarmTimeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.AccentHover,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateSectionHeader(
    date: LocalDate,
    dateFormatter: DateTimeFormatter
) {
    val today = LocalDate.now()
    val relative = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> null
    }
    Row(
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (relative != null) {
            StatusPill(
                text = relative,
                containerColor = AppColors.AccentTint,
                contentColor = AppColors.Accent
            )
        }
        Text(
            text = dateFormatter.format(date),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (relative != null) AppColors.TextPrimary else AppColors.TextMuted
        )
    }
}

@Composable
private fun ShiftCard(
    shift: ShiftEntity,
    timeFormatter: DateTimeFormatter,
    onToggleAlarm: (Boolean) -> Unit,
    onEditAlarmTime: () -> Unit
) {
    val startTime = remember(shift.startTimeMillis) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(shift.startTimeMillis), ZoneId.systemDefault()).toLocalTime()
    }
    val endTime = remember(shift.endTimeMillis) {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(shift.endTimeMillis), ZoneId.systemDefault()).toLocalTime()
    }
    val durationLabel = remember(shift.startTimeMillis, shift.endTimeMillis) {
        val mins = Duration.ofMillis((shift.endTimeMillis - shift.startTimeMillis).coerceAtLeast(0L)).toMinutes()
        val hours = mins / 60
        val remMins = mins % 60
        when {
            hours > 0 && remMins > 0 -> "${hours}h ${remMins}m"
            hours > 0 -> "${hours}h"
            else -> "${remMins}m"
        }
    }
    val isAlarmEnabled = shift.alarmScheduledTimeMillis != null
    val alarmText = remember(shift.alarmScheduledTimeMillis) {
        shift.alarmScheduledTimeMillis?.let {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).toLocalTime()
            "Alarm ${timeFormatter.format(t)}"
        } ?: "No alarm"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Card,
        border = BorderStroke(
            width = 1.dp,
            color = if (isAlarmEnabled) AppColors.Accent.copy(alpha = 0.35f) else AppColors.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clickable { onEditAlarmTime() }
        ) {
            // Left accent indicator bar
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(if (isAlarmEnabled) AppColors.Accent else AppColors.Border)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = shift.summary.ifBlank { "Work Shift" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            text = durationLabel,
                            containerColor = AppColors.Raised,
                            contentColor = AppColors.TextMuted
                        )
                    }

                    Text(
                        text = "${timeFormatter.format(startTime)} – ${timeFormatter.format(endTime)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.TextMuted
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isAlarmEnabled) AppColors.AccentTint else AppColors.Raised)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (isAlarmEnabled) Icons.Default.Alarm else Icons.Default.AlarmOff,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (isAlarmEnabled) AppColors.Accent else AppColors.TextSubtle
                        )
                        Text(
                            text = alarmText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isAlarmEnabled) AppColors.AccentHover else AppColors.TextSubtle,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = isAlarmEnabled,
                    onCheckedChange = onToggleAlarm,
                    colors = appSwitchColors()
                )
            }
        }
    }
}

@Composable
private fun CustomAlarmCard(
    alarm: CustomAlarmEntity,
    timeFormatter: DateTimeFormatter,
    dateFormatter: DateTimeFormatter,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val scheduleText = remember(alarm.daysOfWeek, alarm.dateMillis) {
        if (alarm.daysOfWeek.isNotEmpty()) {
            alarm.daysOfWeek.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..7 }
                .joinToString(" · ") { dayNames[it - 1] }
        } else if (alarm.dateMillis != null) {
            val d = LocalDateTime.ofInstant(Instant.ofEpochMilli(alarm.dateMillis), ZoneId.systemDefault()).toLocalDate()
            dateFormatter.format(d)
        } else {
            "One-time"
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Card,
        border = BorderStroke(
            width = 1.dp,
            color = if (alarm.isEnabled) AppColors.Accent.copy(alpha = 0.35f) else AppColors.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = timeFormatter.format(LocalTime.of(alarm.hour, alarm.minute)),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (alarm.isEnabled) AppColors.TextPrimary else AppColors.TextSubtle
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = alarm.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (alarm.isEnabled) AppColors.TextPrimary else AppColors.TextMuted,
                        fontWeight = FontWeight.Medium
                    )
                    if (alarm.isSnoozeEnabled) {
                        Icon(
                            imageVector = Icons.Default.Snooze,
                            contentDescription = "Snooze enabled",
                            tint = AppColors.TextSubtle,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = scheduleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (alarm.isEnabled) AppColors.AccentHover else AppColors.TextSubtle
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = onToggle,
                    colors = appSwitchColors()
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Alarm",
                        tint = AppColors.TextSubtle
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Card,
        border = BorderStroke(1.dp, AppColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.AccentTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AppColors.Accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted
            )
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Accent,
                    contentColor = Color(0xFF121214)
                )
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AddEditAlarmDialog(
    existing: CustomAlarmEntity?,
    defaultSnoozeEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (label: String, hour: Int, minute: Int, daysOfWeek: String, dateMillis: Long?, snooze: Boolean) -> Unit
) {
    val context = LocalContext.current
    val timeFormatter = remember { DateTimeFormatter.ofPattern("h:mm a") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM dd") }

    var label by remember { mutableStateOf(existing?.label ?: "") }
    var hour by remember { mutableIntStateOf(existing?.hour ?: 7) }
    var minute by remember { mutableIntStateOf(existing?.minute ?: 0) }
    var repeatWeekly by remember { mutableStateOf(existing?.daysOfWeek?.isNotEmpty() == true) }
    var snoozeEnabled by remember { mutableStateOf(existing?.isSnoozeEnabled ?: defaultSnoozeEnabled) }
    var selectedDate by remember {
        mutableStateOf(
            existing?.dateMillis?.let {
                LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).toLocalDate()
            } ?: LocalDate.now()
        )
    }
    val selectedDays = remember {
        mutableStateListOf<Int>().apply {
            existing?.daysOfWeek
                ?.split(",")
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.let { addAll(it) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Card,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextPrimary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (existing == null) "New Alarm" else "Edit Alarm",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Large tappable time display
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    hour = h
                                    minute = m
                                },
                                hour,
                                minute,
                                false
                            ).show()
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Raised,
                    border = BorderStroke(1.dp, AppColors.Border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "ALARM TIME",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = timeFormatter.format(LocalTime.of(hour, minute)),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = AppColors.Accent
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = "Pick time",
                            tint = AppColors.Accent
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    placeholder = { Text("e.g. Morning Shift") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = appTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Repeat weekly", modifier = Modifier.weight(1f), color = AppColors.TextPrimary)
                    Switch(
                        checked = repeatWeekly,
                        onCheckedChange = { repeatWeekly = it },
                        colors = appSwitchColors()
                    )
                }

                if (repeatWeekly) {
                    val dayLabels = listOf("S", "M", "T", "W", "T", "F", "S")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        for (day in 1..7) {
                            val isSelected = selectedDays.contains(day)
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) AppColors.Accent else AppColors.Raised)
                                    .border(
                                        1.dp,
                                        if (isSelected) AppColors.Accent else AppColors.Border,
                                        CircleShape
                                    )
                                    .clickable {
                                        if (isSelected) selectedDays.remove(day) else selectedDays.add(day)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayLabels[day - 1],
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) Color(0xFF121214) else AppColors.TextMuted
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Date", color = AppColors.TextPrimary)
                        TimeChip(
                            text = dateFormatter.format(selectedDate),
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d -> selectedDate = LocalDate.of(y, m + 1, d) },
                                    selectedDate.year,
                                    selectedDate.monthValue - 1,
                                    selectedDate.dayOfMonth
                                ).show()
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Snooze", modifier = Modifier.weight(1f), color = AppColors.TextPrimary)
                    Switch(
                        checked = snoozeEnabled,
                        onCheckedChange = { snoozeEnabled = it },
                        colors = appSwitchColors()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val daysStr = if (repeatWeekly) selectedDays.sorted().joinToString(",") else ""
                    val dateMillis = if (!repeatWeekly) {
                        selectedDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    } else null
                    onSave(label.ifBlank { "Alarm" }, hour, minute, daysStr, dateMillis, snoozeEnabled)
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Accent,
                    contentColor = Color(0xFF121214)
                )
            ) {
                Text("Save", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AppColors.TextMuted)
            }
        }
    )
}

@Composable
private fun SettingsTab(
    viewModel: MainViewModel,
    hasExactAlarm: Boolean,
    hasNotificationPermission: Boolean,
    hasOverlayPermission: Boolean,
    isIgnoringBattery: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onPickAlarmSound: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeFormatter = remember { DateTimeFormatter.ofPattern("h:mm a") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM dd") }

    val savedIcsLink by viewModel.icsLink.collectAsState()
    var icsInput by remember(savedIcsLink) { mutableStateOf(savedIcsLink) }
    val syncError by viewModel.syncError.collectAsState()
    val lastSyncTimeMillis by viewModel.lastSyncTimeMillis.collectAsState()
    val lastSyncError by viewModel.lastSyncError.collectAsState()
    val alarmOffsetMinutes by viewModel.alarmOffsetMinutes.collectAsState()
    val maxStartHour by viewModel.maxStartTimeHour.collectAsState()
    val maxStartMinute by viewModel.maxStartTimeMinute.collectAsState()
    val syncHour by viewModel.syncTimeHour.collectAsState()
    val syncMinute by viewModel.syncTimeMinute.collectAsState()
    val alarmSoundName by viewModel.alarmSoundName.collectAsState()
    val vibrationEnabled by viewModel.vibrationEnabled.collectAsState()
    val filterShiftsEnabled by viewModel.filterShiftsEnabled.collectAsState()
    val silentWindowEnabled by viewModel.silentWindowEnabled.collectAsState()
    val silentStartHour by viewModel.silentStartHour.collectAsState()
    val silentStartMinute by viewModel.silentStartMinute.collectAsState()
    val silentEndHour by viewModel.silentEndHour.collectAsState()
    val silentEndMinute by viewModel.silentEndMinute.collectAsState()
    val snoozeDuration by viewModel.snoozeDurationMinutes.collectAsState()
    val globalSnoozeEnabled by viewModel.globalSnoozeEnabled.collectAsState()
    val spotifyAlarmEnabled by viewModel.spotifyAlarmEnabled.collectAsState()
    val spotifyKeepPlaying by viewModel.spotifyKeepPlayingOnDismiss.collectAsState()
    val savedSpotifyClientId by viewModel.spotifyClientId.collectAsState()
    var spotifyClientIdInput by remember(savedSpotifyClientId) { mutableStateOf(savedSpotifyClientId) }
    val spotifyConnected by viewModel.spotifyConnected.collectAsState()
    val spotifyUserName by viewModel.spotifyUserName.collectAsState()
    val spotifyStatusMessage by viewModel.spotifyStatusMessage.collectAsState()
    val isSpotifyInstalled = remember { SpotifyPlaybackManager.isSpotifyInstalled(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary
        )

        // Permissions warnings
        if (!hasExactAlarm || !hasNotificationPermission || !hasOverlayPermission || !isIgnoringBattery) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Action Required",
                    style = MaterialTheme.typography.titleSmall,
                    color = AppColors.Error,
                    fontWeight = FontWeight.SemiBold
                )

                if (!hasExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PermissionCard(
                        title = "Exact Alarms",
                        description = "Enable 'Exact Alarms' for reliable wake-up calls.",
                        buttonLabel = "Enable Exact Alarms",
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    )
                }
                if (!hasNotificationPermission) {
                    PermissionCard(
                        title = "Notifications Disabled",
                        description = "Allow notifications for the silent 'Alarm Soon' alert.",
                        buttonLabel = "Enable Notifications",
                        onClick = onRequestNotificationPermission
                    )
                }
                if (!hasOverlayPermission) {
                    PermissionCard(
                        title = "Display Over Other Apps",
                        description = "Allow overlay permission so the alarm screen shows instantly.",
                        buttonLabel = "Enable Popup Permission",
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    )
                }
                if (!isIgnoringBattery) {
                    PermissionCard(
                        title = "Battery Reliability",
                        description = "Android may kill the app to save battery, which can break alarms.",
                        buttonLabel = "Disable Battery Optimization",
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    )
                }
            }
        }

        // Calendar Sync
        SettingsSectionCard(
            title = "Calendar Sync",
            icon = Icons.Default.Sync,
            badge = if (savedIcsLink.isNotBlank()) "Connected" else null,
            badgeColor = AppColors.Success,
            badgeBg = AppColors.SuccessTint
        ) {
            if (savedIcsLink.isNotBlank()) {
                val lastSyncedText = if (lastSyncTimeMillis > 0L) {
                    "Last synced: ${formatSyncTimestamp(lastSyncTimeMillis, timeFormatter, dateFormatter)}"
                } else {
                    "Last synced: Not synced yet"
                }
                val nextSyncMillis = DailySyncScheduler.calculateNextSyncTimeMillis(syncHour, syncMinute)
                val nextSyncLocal = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(nextSyncMillis),
                    ZoneId.systemDefault()
                )
                val nextDayLabel = if (nextSyncLocal.toLocalDate() == LocalDate.now()) "Today" else "Tomorrow"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AppColors.Raised,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$lastSyncedText\nNext auto-sync: $nextDayLabel at ${timeFormatter.format(nextSyncLocal.toLocalTime())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            OutlinedTextField(
                value = icsInput,
                onValueChange = { icsInput = it },
                label = { Text("Calendar ICS Link") },
                placeholder = { Text("https://.../*.ics") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = appTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { viewModel.saveIcsLinkAndSync(icsInput) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Accent,
                    contentColor = Color(0xFF121214)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Sync", fontWeight = FontWeight.SemiBold)
            }
            val displayedError = syncError ?: lastSyncError
            if (!displayedError.isNullOrBlank()) {
                Text(
                    text = displayedError,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.Error
                )
            }
            HorizontalDivider(color = AppColors.Border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Sync Time", style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary)
                    Text(
                        "Automatically pull schedule every day at:",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                TimeChip(
                    text = timeFormatter.format(LocalTime.of(syncHour, syncMinute)),
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m -> viewModel.updateSyncTime(h, m) },
                            syncHour,
                            syncMinute,
                            false
                        ).show()
                    }
                )
            }
        }

        // Shift Filtering
        SettingsSectionCard(
            title = "Shift Filtering",
            icon = Icons.Default.FilterAlt
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (filterShiftsEnabled) {
                        "Create alarms only for shifts starting before:"
                    } else {
                        "Alarms will be created for ALL shifts in your calendar."
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.TextPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = filterShiftsEnabled,
                    onCheckedChange = viewModel::updateFilterShiftsEnabled,
                    colors = appSwitchColors()
                )
            }
            if (filterShiftsEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Latest shift start time", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                    TimeChip(
                        text = timeFormatter.format(LocalTime.of(maxStartHour, maxStartMinute)),
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m -> viewModel.updateMaxStartTime(h, m) },
                                maxStartHour,
                                maxStartMinute,
                                false
                            ).show()
                        }
                    )
                }
            }
        }

        // Alarm Defaults
        SettingsSectionCard(
            title = "Alarm Defaults",
            icon = Icons.Default.Tune
        ) {
            var offsetText by remember(alarmOffsetMinutes) { mutableStateOf(alarmOffsetMinutes.toString()) }
            var snoozeText by remember(snoozeDuration) { mutableStateOf(snoozeDuration.toString()) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Wake-up Buffer", modifier = Modifier.weight(1f), color = AppColors.TextPrimary)
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { value ->
                        offsetText = value.filter { it.isDigit() }
                        offsetText.toIntOrNull()?.let { viewModel.updateAlarmOffsetMinutes(it) }
                    },
                    suffix = { Text("min", color = AppColors.TextMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = appTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(115.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Snooze Duration", modifier = Modifier.weight(1f), color = AppColors.TextPrimary)
                OutlinedTextField(
                    value = snoozeText,
                    onValueChange = { value ->
                        snoozeText = value.filter { it.isDigit() }
                        snoozeText.toIntOrNull()?.let { viewModel.updateSnoozeDurationMinutes(it) }
                    },
                    suffix = { Text("min", color = AppColors.TextMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = appTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(115.dp)
                )
            }

            HorizontalDivider(color = AppColors.Border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Disable Snooze Globally", style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary)
                    Text(
                        "Turns off snooze for shift alarms and new alarms. Individual alarms with Snooze enabled will still work.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = !globalSnoozeEnabled,
                    onCheckedChange = { disabled -> viewModel.updateGlobalSnoozeEnabled(!disabled) },
                    colors = appSwitchColors()
                )
            }
        }

        // Alarm Sound
        SettingsSectionCard(
            title = "Alarm Sound & Spotify",
            icon = Icons.Default.MusicNote,
            badge = if (spotifyAlarmEnabled && spotifyConnected) "Spotify Connected" else null,
            badgeColor = AppColors.Success,
            badgeBg = AppColors.SuccessTint
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickAlarmSound() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Fallback Alarm Tone", style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary)
                    Text(
                        alarmSoundName,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                }
                OutlinedButton(
                    onClick = onPickAlarmSound,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AppColors.Border)
                ) {
                    Text("Change", color = AppColors.TextPrimary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Vibrate on Alarm", modifier = Modifier.weight(1f), color = AppColors.TextPrimary)
                Switch(
                    checked = vibrationEnabled,
                    onCheckedChange = viewModel::updateVibrationEnabled,
                    colors = appSwitchColors()
                )
            }

            HorizontalDivider(color = AppColors.Border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Use Spotify as Alarm Sound", style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary)
                    Text(
                        if (isSpotifyInstalled) {
                            "Resumes your last Spotify track in the background (local-first, supports downloaded songs). Falls back to alarm tone if unavailable."
                        } else {
                            "Spotify app not detected. Install Spotify or connect the Web API below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = spotifyAlarmEnabled,
                    onCheckedChange = viewModel::updateSpotifyAlarmEnabled,
                    colors = appSwitchColors()
                )
            }

            if (spotifyAlarmEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep Playing After Dismiss", style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary)
                        Text(
                            "Keep Spotify playing when you dismiss an alarm (still pauses on Snooze).",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = spotifyKeepPlaying,
                        onCheckedChange = viewModel::updateSpotifyKeepPlayingOnDismiss,
                        colors = appSwitchColors()
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.testSpotifyAlarm() },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Spotify Resume", color = AppColors.TextPrimary)
                }

                HorizontalDivider(color = AppColors.Border)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (spotifyConnected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = AppColors.Success,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = if (spotifyConnected) {
                            "Spotify Web API: Connected${spotifyUserName?.let { " as $it" } ?: ""}"
                        } else {
                            "Spotify Web API Login (Optional Fallback)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (spotifyConnected) AppColors.Success else AppColors.TextPrimary
                    )
                }
                Text(
                    text = "Local-first playback works without login. For cloud API fallback, create a free app on Spotify Developer Dashboard using Redirect URI: ${SpotifyPlaybackManager.REDIRECT_URI}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextMuted
                )

                OutlinedTextField(
                    value = spotifyClientIdInput,
                    onValueChange = {
                        spotifyClientIdInput = it
                        viewModel.updateSpotifyClientId(it)
                    },
                    label = { Text("Spotify Client ID") },
                    placeholder = { Text("Paste Client ID here") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = appTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                val hasClientId = spotifyClientIdInput.isNotBlank()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!hasClientId) {
                                val dashboardIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://developer.spotify.com/dashboard")
                                ).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(dashboardIntent) }
                            } else {
                                viewModel.startSpotifyLogin(context, spotifyClientIdInput)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppColors.Accent,
                            contentColor = Color(0xFF121214)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = when {
                                !hasClientId -> "Get Spotify Client ID"
                                spotifyConnected -> "Reconnect Spotify"
                                else -> "Login with Spotify"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (!hasClientId) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard.setPrimaryClip(
                                    ClipData.newPlainText("Spotify Redirect URI", SpotifyPlaybackManager.REDIRECT_URI)
                                )
                                Toast.makeText(context, "Redirect URI copied", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AppColors.Border)
                        ) {
                            Text("Copy URI", color = AppColors.TextPrimary)
                        }
                    } else if (spotifyConnected) {
                        OutlinedButton(
                            onClick = { viewModel.disconnectSpotify() },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AppColors.Border)
                        ) {
                            Text("Disconnect", color = AppColors.TextPrimary)
                        }
                    }
                }

                if (!spotifyStatusMessage.isNullOrBlank()) {
                    Text(
                        text = spotifyStatusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.AccentHover
                    )
                }
            }
        }

        // Silence Settings
        SettingsSectionCard(
            title = "Silence Settings",
            icon = Icons.Default.DoNotDisturbOn
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Muted Window", color = AppColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Suppress alarm sound & vibration during quiet hours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = silentWindowEnabled,
                    onCheckedChange = viewModel::updateSilentWindowEnabled,
                    colors = appSwitchColors()
                )
            }
            if (silentWindowEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Silence starts at", color = AppColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                    TimeChip(
                        text = timeFormatter.format(LocalTime.of(silentStartHour, silentStartMinute)),
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m -> viewModel.updateSilentStart(h, m) },
                                silentStartHour,
                                silentStartMinute,
                                false
                            ).show()
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Silence ends at", color = AppColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                    TimeChip(
                        text = timeFormatter.format(LocalTime.of(silentEndHour, silentEndMinute)),
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m -> viewModel.updateSilentEnd(h, m) },
                                silentEndHour,
                                silentEndMinute,
                                false
                            ).show()
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    badge: String? = null,
    badgeColor: Color = AppColors.AccentHover,
    badgeBg: Color = AppColors.AccentTint,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Card,
        border = BorderStroke(1.dp, AppColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(AppColors.AccentTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = AppColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (badge != null) {
                    StatusPill(text = badge, containerColor = badgeBg, contentColor = badgeColor)
                }
            }
            content()
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = AppColors.ErrorTint,
        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = AppColors.Error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFFCA5A5),
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFECACA)
            )
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Error,
                    contentColor = Color.White
                )
            ) {
                Text(buttonLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

@Composable
private fun TimeChip(
    text: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = AppColors.Raised,
        border = BorderStroke(1.dp, AppColors.Border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.Accent,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun appSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color(0xFF121214),
    checkedTrackColor = AppColors.Accent,
    uncheckedThumbColor = AppColors.TextMuted,
    uncheckedTrackColor = AppColors.Raised,
    uncheckedBorderColor = AppColors.Border
)

@Composable
private fun appTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.Accent,
    unfocusedBorderColor = AppColors.Border,
    focusedContainerColor = AppColors.Background,
    unfocusedContainerColor = AppColors.Background,
    focusedTextColor = AppColors.TextPrimary,
    unfocusedTextColor = AppColors.TextPrimary,
    focusedLabelColor = AppColors.Accent,
    unfocusedLabelColor = AppColors.TextMuted,
    cursorColor = AppColors.Accent
)

private fun formatSyncTimestamp(
    timestampMillis: Long,
    timeFormatter: DateTimeFormatter,
    dateFormatter: DateTimeFormatter
): String {
    val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestampMillis), ZoneId.systemDefault())
    val today = LocalDate.now()
    val dateLabel = when (ldt.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> dateFormatter.format(ldt.toLocalDate())
    }
    return "$dateLabel, ${timeFormatter.format(ldt.toLocalTime())}"
}
