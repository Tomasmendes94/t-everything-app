package io.github.tomasmendes94.everything.core.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat

/** Checks for system settings reminders depend on, and intents to fix them. */
object SystemAccess {

    data class Snapshot(
        val notifications: Boolean,
        val exactAlarms: Boolean,
        val batteryUnrestricted: Boolean,
        val alarmScreen: Boolean,
        val alarmVolume: Boolean,
    )

    fun snapshot(context: Context) = Snapshot(
        notifications = notificationsAllowed(context),
        exactAlarms = canScheduleExactAlarms(context),
        batteryUnrestricted = isIgnoringBatteryOptimizations(context),
        alarmScreen = canShowAlarmScreen(context),
        alarmVolume = canHearAlarms(context),
    )

    /** Covers both the Android 13+ runtime permission and the user switching notifications off. */
    fun notificationsAllowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun canScheduleExactAlarms(context: Context): Boolean =
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Whether an alarm may turn on the screen of a locked phone. Before Android 14 it always may. */
    fun canShowAlarmScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || NotificationManagerCompat.from(context).canUseFullScreenIntent()

    /** Alarms have a volume of their own, and some phones let it go down to nothing. */
    fun canHearAlarms(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) > 0

    fun soundSettings() = Intent(Settings.ACTION_SOUND_SETTINGS)

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun alarmScreenSettings(context: Context) =
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))

    fun appSettings(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    fun notificationSettings(context: Context) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun exactAlarmSettings(context: Context) =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))

    /** Shows the system "Let app always run in background?" dialog. */
    @SuppressLint("BatteryLife") // Play policy restricts this intent; irrelevant for a sideloaded app.
    fun batteryOptimizationRequest(context: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))

    /** Starts [intent], falling back to the app's settings page if this phone has no screen for it. */
    fun open(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(appSettings(context))
        }
    }
}
