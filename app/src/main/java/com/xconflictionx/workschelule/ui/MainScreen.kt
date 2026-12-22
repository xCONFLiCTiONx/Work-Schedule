package com.xconflictionx.workschelule.ui

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import com.xconflictionx.workschelule.utils.DailySyncScheduler
import com.xconflictionx.workschelule.utils.SpotifyPlaybackManager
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
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Schedule") },
                    label = { Text("Schedule") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(
                    onClick = {
                        editingAlarm = null
                        showAlarmDialog = true
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Alarm")
                }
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
                    }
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
    onEditAlarm: (CustomAlarmEntity) -> Unit
) {
    val context = LocalContext.current
    val shifts by viewModel.shifts.collectAsState(initial = emptyList())
    val customAlarms by viewModel.customAlarms.collectAsState(initial = emptyList())
    val isSyncing by viewModel.isSyncing.collectAsState()
    val lastSyncTimeMillis by viewModel.lastSyncTimeMillis.collectAsState()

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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Schedule", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    if (lastSyncTimeMillis > 0L) {
                        Text(
                            text = "Last synced: ${formatSyncTimestamp(lastSyncTimeMillis, timeFormatter, dateFormatter)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = { viewModel.triggerManualSync() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Sync")
                    }
                }
            }
        }

        if (groupedShifts.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text(
                        text = "No shifts found.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            groupedShifts.forEach { (date, dayShifts) ->
                item(key = "date_$date") {
                    Text(
                        text = dateFormatter.format(date),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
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

        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Custom Alarms", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }

        if (customAlarms.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text(
                        text = "No custom alarms.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

        item { Spacer(modifier = Modifier.height(72.dp)) }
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
    val alarmText = remember(shift.alarmScheduledTimeMillis) {
        shift.alarmScheduledTimeMillis?.let {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).toLocalTime()
            "Alarm: ${timeFormatter.format(t)}"
        } ?: "Alarm: None"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onEditAlarmTime() }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shift.summary.ifBlank { "Work Shift" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${timeFormatter.format(startTime)} - ${timeFormatter.format(endTime)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (shift.alarmScheduledTimeMillis != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = alarmText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (shift.alarmScheduledTimeMillis != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            Switch(
                checked = shift.alarmScheduledTimeMillis != null,
                onCheckedChange = onToggleAlarm
            )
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
                .joinToString(", ") { dayNames[it - 1] }
        } else if (alarm.dateMillis != null) {
            val d = LocalDateTime.ofInstant(Instant.ofEpochMilli(alarm.dateMillis), ZoneId.systemDefault()).toLocalDate()
            dateFormatter.format(d)
        } else {
            "One-time"
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = timeFormatter.format(LocalTime.of(alarm.hour, alarm.minute)),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = alarm.label,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = scheduleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = onToggle
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Alarm")
                }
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
        title = { Text(if (existing == null) "Add Alarm" else "Edit Alarm") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Time:", modifier = Modifier.weight(1f))
                    TextButton(onClick = {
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
                    }) {
                        Text(timeFormatter.format(LocalTime.of(hour, minute)))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Repeat weekly", modifier = Modifier.weight(1f))
                    Switch(
                        checked = repeatWeekly,
                        onCheckedChange = { repeatWeekly = it },
                        modifier = Modifier.scale(0.8f)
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
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        0.5.dp,
                                        MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                                    .clickable {
                                        if (isSelected) selectedDays.remove(day) else selectedDays.add(day)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayLabels[day - 1],
                                    fontSize = 11.sp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Date:", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d -> selectedDate = LocalDate.of(y, m + 1, d) },
                                selectedDate.year,
                                selectedDate.monthValue - 1,
                                selectedDate.dayOfMonth
                            ).show()
                        }) {
                            Text(dateFormatter.format(selectedDate))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Snooze", modifier = Modifier.weight(1f))
                    Switch(
                        checked = snoozeEnabled,
                        onCheckedChange = { snoozeEnabled = it },
                        modifier = Modifier.scale(0.8f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val daysStr = if (repeatWeekly) selectedDays.sorted().joinToString(",") else ""
                val dateMillis = if (!repeatWeekly) {
                    selectedDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                } else null
                onSave(label.ifBlank { "Alarm" }, hour, minute, daysStr, dateMillis, snoozeEnabled)
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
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
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        // Permissions warnings
        if (!hasExactAlarm || !hasNotificationPermission || !hasOverlayPermission || !isIgnoringBattery) {
            Text("Permissions", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

            if (!hasExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionCard(
                    title = "Action Required",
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
                    title = "Action Required",
                    description = "Allow 'Display over other apps' so the alarm screen shows instantly.",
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

        // Calendar Sync
        SettingsSectionCard(title = "Calendar Sync") {
            if (savedIcsLink.isNotBlank()) {
                Text(
                    text = "Calendar Connected",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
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
                Text(
                    text = "$lastSyncedText\nNext auto-sync: $nextDayLabel at ${timeFormatter.format(nextSyncLocal.toLocalTime())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = icsInput,
                onValueChange = { icsInput = it },
                label = { Text("Calendar ICS Link") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { viewModel.saveIcsLinkAndSync(icsInput) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Sync")
            }
            val displayedError = syncError ?: lastSyncError
            if (!displayedError.isNullOrBlank()) {
                Text(
                    text = displayedError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Sync Time", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Automatically pull schedule every day at:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, m -> viewModel.updateSyncTime(h, m) },
                        syncHour,
                        syncMinute,
                        false
                    ).show()
                }) {
                    Text(timeFormatter.format(LocalTime.of(syncHour, syncMinute)))
                }
            }
        }

        // Shift Filtering
        SettingsSectionCard(title = "Shift Filtering") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (filterShiftsEnabled) {
                        "Create alarms for times before:"
                    } else {
                        "Alarms will be created for ALL shifts in your calendar."
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = filterShiftsEnabled,
                    onCheckedChange = viewModel::updateFilterShiftsEnabled
                )
            }
            if (filterShiftsEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m -> viewModel.updateMaxStartTime(h, m) },
                            maxStartHour,
                            maxStartMinute,
                            false
                        ).show()
                    }) {
                        Text(timeFormatter.format(LocalTime.of(maxStartHour, maxStartMinute)))
                    }
                }
            }
        }

        // Alarm Defaults
        SettingsSectionCard(title = "Alarm Defaults") {
            var offsetText by remember(alarmOffsetMinutes) { mutableStateOf(alarmOffsetMinutes.toString()) }
            var snoozeText by remember(snoozeDuration) { mutableStateOf(snoozeDuration.toString()) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Default Wake-up Buffer", modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { value ->
                        offsetText = value.filter { it.isDigit() }
                        offsetText.toIntOrNull()?.let { viewModel.updateAlarmOffsetMinutes(it) }
                    },
                    suffix = { Text("min") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(110.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Default Snooze Duration", modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = snoozeText,
                    onValueChange = { value ->
                        snoozeText = value.filter { it.isDigit() }
                        snoozeText.toIntOrNull()?.let { viewModel.updateSnoozeDurationMinutes(it) }
                    },
                    suffix = { Text("min") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(110.dp)
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Disable Snooze Globally", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Turns off snooze for shift alarms and new alarms. Individual alarms with Snooze enabled will still work.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = !globalSnoozeEnabled,
                    onCheckedChange = { disabled -> viewModel.updateGlobalSnoozeEnabled(!disabled) }
                )
            }
        }

        // Alarm Sound
        SettingsSectionCard(title = "Alarm Sound") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickAlarmSound() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Fallback Alarm Tone", style = MaterialTheme.typography.titleSmall)
                    Text(
                        alarmSoundName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onPickAlarmSound) {
                    Text("Change")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Vibrate on Alarm", modifier = Modifier.weight(1f))
                Switch(
                    checked = vibrationEnabled,
                    onCheckedChange = viewModel::updateVibrationEnabled
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Use Spotify as Alarm Sound", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (isSpotifyInstalled) {
                            "Resumes your last Spotify track in the background (local-first, supports downloaded songs). Falls back to alarm tone if unavailable."
                        } else {
                            "Spotify app not detected. Install Spotify or connect the Web API below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = spotifyAlarmEnabled,
                    onCheckedChange = viewModel::updateSpotifyAlarmEnabled
                )
            }

            if (spotifyAlarmEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep Playing After Dismiss", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Keep Spotify playing when you dismiss an alarm (still pauses on Snooze).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = spotifyKeepPlaying,
                        onCheckedChange = viewModel::updateSpotifyKeepPlayingOnDismiss
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.testSpotifyAlarm() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Spotify Resume")
                }

                HorizontalDivider()

                Text(
                    text = if (spotifyConnected) {
                        "Spotify Web API: Connected${spotifyUserName?.let { " as $it" } ?: ""}"
                    } else {
                        "Spotify Web API Login (Optional Fallback)"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (spotifyConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Local-first playback works without login. For cloud API fallback, create a free app on Spotify Developer Dashboard using Redirect URI: ${SpotifyPlaybackManager.REDIRECT_URI}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            when {
                                !hasClientId -> "Get Spotify Client ID"
                                spotifyConnected -> "Reconnect Spotify"
                                else -> "Login with Spotify"
                            }
                        )
                    }
                    if (!hasClientId) {
                        OutlinedButton(onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("Spotify Redirect URI", SpotifyPlaybackManager.REDIRECT_URI)
                            )
                            Toast.makeText(context, "Redirect URI copied", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("Copy URI")
                        }
                    } else if (spotifyConnected) {
                        OutlinedButton(onClick = { viewModel.disconnectSpotify() }) {
                            Text("Disconnect")
                        }
                    }
                }

                if (!spotifyStatusMessage.isNullOrBlank()) {
                    Text(
                        text = spotifyStatusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Silence Settings
        SettingsSectionCard(title = "Silence Settings") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Muted Window", modifier = Modifier.weight(1f))
                Switch(
                    checked = silentWindowEnabled,
                    onCheckedChange = viewModel::updateSilentWindowEnabled
                )
            }
            if (silentWindowEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Silence starts at:")
                    TextButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m -> viewModel.updateSilentStart(h, m) },
                            silentStartHour,
                            silentStartMinute,
                            false
                        ).show()
                    }) {
                        Text(timeFormatter.format(LocalTime.of(silentStartHour, silentStartMinute)))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Silence ends at:")
                    TextButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m -> viewModel.updateSilentEnd(h, m) },
                            silentEndHour,
                            silentEndMinute,
                            false
                        ).show()
                    }) {
                        Text(timeFormatter.format(LocalTime.of(silentEndHour, silentEndMinute)))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Button(onClick = onClick) {
                Text(buttonLabel)
            }
        }
    }
}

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
