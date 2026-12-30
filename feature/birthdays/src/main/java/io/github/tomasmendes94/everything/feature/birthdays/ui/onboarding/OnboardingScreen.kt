package io.github.tomasmendes94.everything.feature.birthdays.ui.onboarding

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.reminders.SystemAccess
import io.github.tomasmendes94.everything.core.reminders.reminders
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Scale
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsAllowed
import kotlinx.coroutines.launch

private enum class Step(val label: String) {
    WELCOME("Getting started"), CONTACTS("Contacts"), NOTIFICATIONS("Reminders"), EXACT_ALARMS("Reminders on time"), BATTERY("Battery")
}

/** First-run walkthrough: one screen per permission, each explaining why it's needed. */
@Composable
fun OnboardingScreen(repository: BirthdayRepository, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stepsSaver = listSaver<List<Step>, String>(save = { s -> s.map { it.name } }, restore = { s -> s.map(Step::valueOf) })
    val steps = rememberSaveable(saver = stepsSaver) {
        val access = SystemAccess.snapshot(context)
        buildList {
            add(Step.WELCOME)
            if (!contactsAllowed(context)) add(Step.CONTACTS)
            if (context.reminders.enabled.value) {
                if (!access.notifications) add(Step.NOTIFICATIONS)
                if (!access.exactAlarms) add(Step.EXACT_ALARMS)
                if (!access.batteryUnrestricted) add(Step.BATTERY)
            }
        }
    }
    var index by rememberSaveable { mutableIntStateOf(0) }

    fun next() {
        if (index < steps.lastIndex) {
            index++
        } else {
            onDone()
        }
    }

    val requestContacts = rememberPermissionRequest(Manifest.permission.READ_CONTACTS) { granted ->
        scope.launch {
            if (granted) repository.readContacts()
            next()
        }
    }
    val requestNotifications = rememberPermissionRequest(Manifest.permission.POST_NOTIFICATIONS) { next() }

    val back: () -> Unit = { if (index > 0) index-- else onBack() }
    BackHandler(enabled = index > 0, onBack = back)

    TScreen("Set up birthdays", back) {
        // A new scroll position for each step.
        key(index) {
            SheetColumn(spacing = 16.dp) {
                Column {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Text(steps[index].label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("Step ${index + 1} of ${steps.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Scale((index + 1f) / steps.size, Tone.Good, marks = List(steps.size - 1) { (it + 1f) / steps.size })
                }
                when (steps[index]) {
                    Step.WELCOME -> StepPage(
                        title = "Never miss a birthday",
                        body = "Birthdays lists your contacts' birthdays, reminds you on the day and helps you send a WhatsApp message.",
                        primary = "Get started",
                        onPrimary = ::next,
                        onSkip = null,
                    ) {
                        Column {
                            Purpose(TIcons.Person, "Contacts", "See upcoming birthdays and add dates you know.")
                            Purpose(TIcons.Bell, "Reminders", "Choose when to hear from T on this device.")
                            Purpose(TIcons.Send, "Messages", "Prepare a WhatsApp message and send it yourself.")
                        }
                        Note(
                            Tone.Good,
                            "What you set here is saved in your own Google Cloud and shows up on your other device. The next screens ask for the " +
                                "access it needs; you can change any of it later in the system settings.",
                        )
                    }
                    Step.CONTACTS -> StepPage(
                        title = "Access to contacts",
                        body = "Used to list your contacts and import the birthdays already saved in them.\n\n" +
                            "A birthday you set in T is saved in your Google contacts; nothing else in them is changed. The list never leaves this device: only what you set for someone in T is synced.",
                        primary = "Allow access",
                        onPrimary = requestContacts,
                        onSkip = ::next,
                    )
                    Step.NOTIFICATIONS -> StepPage(
                        title = "Notifications",
                        body = "Needed to remind you on the birthday (and before it, if you choose) and to tell you " +
                            "when it's time to send a scheduled message.",
                        primary = "Allow notifications",
                        onPrimary = requestNotifications,
                        onSkip = ::next,
                    )
                    Step.EXACT_ALARMS -> StepPage(
                        title = "Alarms & reminders",
                        body = "Lets reminders fire at the exact minute you choose, instead of whenever Android " +
                            "finds it convenient.\n\nOn the next screen, turn on \"Allow setting alarms and reminders\", " +
                            "then come back.",
                        primary = "Open settings",
                        onPrimary = {
                            SystemAccess.open(context, SystemAccess.exactAlarmSettings(context))
                            next()
                        },
                        onSkip = ::next,
                    )
                    Step.BATTERY -> StepPage(
                        title = "Keep reminders reliable",
                        body = "Android can stop apps running in the background to save battery. When that " +
                            "happens to T, its alarms are cancelled and reminders arrive late or not at all.\n\n" +
                            "Excluding it from battery optimization prevents this. It costs practically no battery: " +
                            "the app only wakes up for a moment when a reminder is due.",
                        primary = "Exclude from optimization",
                        onPrimary = {
                            SystemAccess.open(context, SystemAccess.batteryOptimizationRequest(context))
                            next()
                        },
                        onSkip = ::next,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepPage(title: String, body: String, primary: String, onPrimary: () -> Unit, onSkip: (() -> Unit)?, more: @Composable () -> Unit = {}) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
    Text(body, style = MaterialTheme.typography.bodyLarge)
    more()
    PrimaryButton(onPrimary, Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(primary, Modifier.weight(1f, fill = false))
        TIcon(TIcons.Arrow, null, Modifier.padding(start = 10.dp).size(22.dp))
    }
    if (onSkip != null) QuietButton("Not now", onSkip, Modifier.fillMaxWidth())
}

@Composable
private fun Purpose(@DrawableRes icon: Int, title: String, text: String) = TRow {
    TIcon(icon, null)
    Column(Modifier.weight(1f).padding(vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
