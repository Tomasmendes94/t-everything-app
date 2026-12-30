package io.github.tomasmendes94.everything.core.reminders

import android.Manifest
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SectionHeader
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
        StatusRow(ok = false, "Notifications", "You won't get any reminders.", fix = notificationsFix { allowed = SystemAccess.notificationsAllowed(context) })
    }
}

/** What to do to get notifications. */
@Composable
private fun notificationsFix(onAnswered: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val request = rememberPermissionRequest(Manifest.permission.POST_NOTIFICATIONS) {
        onAnswered()
        context.reminders.requestSync()
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) request()
        else SystemAccess.open(context, SystemAccess.notificationSettings(context))
    }
}

/** Something that Android has to allow. */
private class Need(val ok: Boolean, val label: String, val problem: String, val okText: String = "Allowed", val fix: () -> Unit)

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
    val allowNotifications = notificationsFix { access = SystemAccess.snapshot(context) }

    Column {
        SectionHeader("Reminders")
        Rule()
        LabeledRow("This device sends reminders", supporting = "Alerts too. Leave it on for one device only, or everything arrives twice.") {
            Switch(checked = enabled, onCheckedChange = reminders::setEnabled)
        }
        if (enabled) {
            val needs = listOfNotNull(
                Need(access.notifications, "Notifications", "You won't get any reminders.", fix = allowNotifications),
                Need(access.exactAlarms, "Exact alarms", "Reminders may arrive several minutes late.") {
                    SystemAccess.open(context, SystemAccess.exactAlarmSettings(context))
                },
                Need(
                    access.batteryUnrestricted, "Battery optimization", "Android may stop T in the background and cancel its reminders.",
                    okText = "Excluded: reminders stay reliable",
                ) { SystemAccess.open(context, SystemAccess.batteryOptimizationRequest(context)) },
                Need(access.alarmVolume, "Alarm volume", "It is at zero, so an alarm makes no sound.", okText = "On") {
                    SystemAccess.open(context, SystemAccess.soundSettings())
                },
                // There is no such setting before Android 14, and then it is always allowed.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) null
                else Need(access.alarmScreen, "Alarms on the locked screen", "An alarm rings, but the screen stays off.") {
                    SystemAccess.open(context, SystemAccess.alarmScreenSettings(context))
                },
            )
            // What needs you comes first.
            needs.sortedBy { it.ok }.forEach {
                if (it.ok) Rule()
                Box(if (it.ok) Modifier else Modifier.padding(vertical = 6.dp)) { StatusRow(it.ok, it.label, it.problem, it.fix, it.okText) }
            }
            Rule()
            LinkButton("Notification sounds & channels", onClick = { SystemAccess.open(context, SystemAccess.notificationSettings(context)) })
        }
    }
}
