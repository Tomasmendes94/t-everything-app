package io.github.tomasmendes94.everything.core.reminders

import android.Manifest
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest

/** Why this device will not show a reminder you set, with a way to fix it. Nothing when it will. */
@Composable
fun ReminderProblem() {
    val context = LocalContext.current
    val enabled by context.reminders.enabled.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(SystemAccess.notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = SystemAccess.notificationsAllowed(context)
        onPauseOrDispose {}
    }
    if (!enabled) {
        Text(
            "This device does not send reminders. You can change that in T's own settings.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (!allowed) {
        NotificationsRow(allowed = false) { allowed = SystemAccess.notificationsAllowed(context) }
    }
}

@Composable
private fun NotificationsRow(allowed: Boolean, onAnswered: () -> Unit) {
    val context = LocalContext.current
    val request = rememberPermissionRequest(Manifest.permission.POST_NOTIFICATIONS) {
        onAnswered()
        context.reminders.requestSync()
    }
    StatusRow(
        ok = allowed,
        label = "Notifications",
        problem = "You won't get any reminders.",
        fix = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) request()
            else SystemAccess.open(context, SystemAccess.notificationSettings(context))
        },
    )
}

/** The switch for this device, and what Android has to allow for reminders to arrive on time. */
@Composable
fun RemindersSection(reminders: Reminders) {
    val context = LocalContext.current
    val enabled by reminders.enabled.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(SystemAccess.snapshot(context)) }
    LifecycleResumeEffect(Unit) {
        access = SystemAccess.snapshot(context)
        onPauseOrDispose {}
    }

    SectionCard("Reminders") {
        LabeledRow("This device sends reminders", supporting = "Alerts too. Leave it on for one device only, or everything arrives twice.") {
            Switch(checked = enabled, onCheckedChange = reminders::setEnabled)
        }
        if (enabled) {
            NotificationsRow(access.notifications) { access = SystemAccess.snapshot(context) }
            StatusRow(
                ok = access.exactAlarms,
                label = "Exact alarms",
                problem = "Reminders may arrive several minutes late.",
                fix = { SystemAccess.open(context, SystemAccess.exactAlarmSettings(context)) },
            )
            StatusRow(
                ok = access.batteryUnrestricted,
                label = "Battery optimization",
                okText = "Excluded: reminders stay reliable",
                problem = "Android may stop T in the background and cancel its reminders.",
                fix = { SystemAccess.open(context, SystemAccess.batteryOptimizationRequest(context)) },
            )
            StatusRow(
                ok = access.alarmVolume,
                label = "Alarm volume",
                okText = "On",
                problem = "It is at zero, so an alarm makes no sound.",
                fix = { SystemAccess.open(context, SystemAccess.soundSettings()) },
            )
            // There is no such setting before Android 14, and then it is always allowed.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) StatusRow(
                ok = access.alarmScreen,
                label = "Alarms on the locked screen",
                problem = "An alarm rings, but the screen stays off.",
                fix = { SystemAccess.open(context, SystemAccess.alarmScreenSettings(context)) },
            )
            TextButton(onClick = { SystemAccess.open(context, SystemAccess.notificationSettings(context)) }) {
                Text("Notification sounds & channels")
            }
        }
    }
}
