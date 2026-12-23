package io.github.tomasmendes94.everything.core.reminders

import android.Manifest
import android.os.Build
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
    val requestNotifications = rememberPermissionRequest(Manifest.permission.POST_NOTIFICATIONS) {
        access = SystemAccess.snapshot(context)
        reminders.requestSync()
    }

    SectionCard("Reminders") {
        LabeledRow("This device sends reminders", supporting = "Leave it on for one device only, or every reminder arrives twice.") {
            Switch(checked = enabled, onCheckedChange = reminders::setEnabled)
        }
        if (enabled) {
            StatusRow(
                ok = access.notifications,
                label = "Notifications",
                problem = "You won't get any reminders.",
                fix = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) requestNotifications()
                    else SystemAccess.open(context, SystemAccess.notificationSettings(context))
                },
            )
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
            TextButton(onClick = { SystemAccess.open(context, SystemAccess.notificationSettings(context)) }) {
                Text("Notification sounds & channels")
            }
        }
    }
}
