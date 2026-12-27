package io.github.tomasmendes94.everything.feature.codes

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri

/** What Android has to allow before T can read codes. */
data class CodeAccess(
    val sms: Boolean,
    val notifications: Boolean,
    /** From Android 15 on, a notification with a code says "Sensitive notification content hidden" to T without this. */
    val hiddenCodes: Boolean,
) {
    companion object {
        val CAN_BE_HIDDEN = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

        /** Android's name for the right to see them. It has no constant for it. */
        const val HIDDEN_CODES = "android:receive_sensitive_notifications"

        fun of(context: Context) = CodeAccess(
            sms = context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED,
            notifications = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
            hiddenCodes = !CAN_BE_HIDDEN || seesHiddenCodes(context),
        )

        private fun seesHiddenCodes(context: Context): Boolean = runCatching {
            context.getSystemService(AppOpsManager::class.java)
                .unsafeCheckOpNoThrow(HIDDEN_CODES, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)

        /** There is no screen for it in Android's settings. */
        fun command(context: Context) = "adb shell appops set ${context.packageName} RECEIVE_SENSITIVE_NOTIFICATIONS allow"

        fun notificationSettings(context: Context) = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, NotificationReader::class.java).flattenToString())

        fun appSettings(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    }
}
