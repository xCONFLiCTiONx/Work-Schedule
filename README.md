# Work Schedule

An Android app for keeping work shifts and alarms in one place. Work Schedule imports shifts from an iCalendar (ICS) feed, keeps the upcoming schedule on the device, and schedules reminders so you can prepare for work without checking your calendar manually.

## Features

### Work schedule
- Import shifts from an ICS calendar subscription URL.
- View upcoming shifts grouped by date, including each shift's start and end times.
- Manually refresh the calendar whenever you need an update.
- See the last successful sync time and any sync errors.
- Automatically remove past shifts and shifts that are no longer present in the calendar feed.

### Shift alarms
- Schedule an alarm ahead of each shift.
- Configure the default wake-up buffer (how long before a shift the alarm should ring).
- Optionally limit automatic alarms to shifts starting before a chosen time.
- Enable or disable an individual shift alarm.
- Adjust an individual shift's alarm time.
- Preserve manual alarm changes and dismissed alarms across calendar syncs unless the shift itself changes.

### Custom alarms
- Create, edit, enable, disable, and delete alarms independently of imported shifts.
- Set a one-time date or choose recurring days of the week.
- Configure whether an alarm can be snoozed.

### Alarm preferences
- Choose an alarm tone.
- Enable vibration.
- Set the default snooze duration.
- Optionally configure a daily muted window.
- Configure the time for the automatic daily calendar sync.

### Background operation
- Run calendar syncs automatically each day using Android WorkManager.
- Restore and reschedule alarms after device restarts, time changes, and app updates.
- Use Android alarm and notification features to deliver scheduled reminders.

## Calendar setup

1. Open **Work Schedule** and go to **Settings**.
2. Find **Calendar Sync**.
3. Paste your calendar's ICS subscription link into **Calendar ICS Link**.
   - Standard HTTPS links are supported.
   - webcal:// and webcals:// links are normalized to HTTPS.
4. Select **Save & Sync**.
5. Return to **Schedule** to view imported shifts.

The calendar provider must supply a valid iCalendar feed containing event start and end times. Keep the subscription URL private: anyone who obtains a private calendar URL may be able to access the calendar it represents.

## Android permissions

Reliable alarms depend on Android system settings and permissions. Depending on the Android version and device, the app may request or direct you to enable:

- **Notifications** — displays alarm notifications.
- **Alarms & reminders / Exact alarms** — allows alarms to fire at their scheduled times.
- **Display over other apps** — allows the alarm screen to appear over other apps.
- **Ignore battery optimizations** — helps prevent Android from delaying or stopping alarm-related background work.

Review the permission prompts in the app's **Settings** tab. Menu names can vary by Android version and manufacturer. If alarms are delayed or do not appear, check these permissions and the device manufacturer's background-app restrictions.

## Build

This is a native Android project built with Kotlin, Jetpack Compose, and Gradle.

### Requirements

- Android Studio or an Android development environment with the Android SDK installed.
- A compatible JDK for the Android Gradle Plugin used by the project.
- Android SDK platforms and build tools required by the project.

### Build an APK on Windows

From the repository root, run:

~~~powershell
.\.build.ps1 -BuildOnly
~~~

The script builds the Release variant without installing it. To build Debug instead:

~~~powershell
.\.build.ps1 -Configuration Debug -BuildOnly
~~~

You can also invoke Gradle directly:

~~~powershell
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
~~~

Generated APKs are placed under:

- Debug: app/build/outputs/apk/debug/app-debug.apk
- Release: app/build/outputs/apk/release/app-release.apk

### Build, install, and launch

The PowerShell build script defaults to building the Release variant, installing it on the single connected Android device, and launching the app:

~~~powershell
.\.build.ps1
~~~

Useful options:

| Option | Purpose |
| --- | --- |
| -BuildOnly | Build without installing or launching. |
| -Configuration Debug | Build the Debug variant. |
| -Install | Build and install without launching. |
| -NoLaunch | Build and install without launching. |
| -Clean | Run Gradle clean before building. |
| -Device <serial> | Select a specific connected ADB device. |

A connected device or running emulator and Android Platform-Tools (adb) are required for install/launch operations. Use -BuildOnly when no device is connected.

## Technology

- **Language:** Kotlin
- **UI:** Jetpack Compose and Material 3
- **Local database:** Room
- **Preferences:** AndroidX DataStore
- **Background synchronization:** WorkManager
- **Calendar networking:** OkHttp
- **Build system:** Gradle with Kotlin DSL

## Project structure

~~~text
app/
  src/main/
    java/com/xconflictionx/workschelule/
      MainActivity.kt
      MainViewModel.kt
      AlarmActivity.kt
      data/
        AppDatabase.kt
        HarriParser.kt
        PreferencesManager.kt
        SyncWorker.kt
        *Entity.kt
        *Dao.kt
      ui/
        MainScreen.kt
        theme/
      utils/
        AlarmReceiver.kt
        AlarmScheduler.kt
        BootReceiver.kt
        DailySyncScheduler.kt
        DismissedAlarmStore.kt
    res/
  build.gradle.kts
gradle/
  libs.versions.toml
.build.ps1
~~~

## Package

com.xconflictionx.workschelule

---

Work Schedule is part of the **xCONFLiCTiONx** project collection.
