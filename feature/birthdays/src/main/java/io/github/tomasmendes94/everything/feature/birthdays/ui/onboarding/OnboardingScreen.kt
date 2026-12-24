package io.github.tomasmendes94.everything.feature.birthdays.ui.onboarding

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.reminders.SystemAccess
import io.github.tomasmendes94.everything.core.reminders.reminders
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TintedPage
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.birthdays.R
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsAllowed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Step { WELCOME, CONTACTS, NOTIFICATIONS, EXACT_ALARMS, BATTERY }

/** First-run walkthrough: one screen per permission, each explaining why it's needed. */
@Composable
fun OnboardingScreen(repository: BirthdayRepository, onDone: () -> Unit) {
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

    TintedPage(Tint.Birthdays) {
        Column(Modifier.systemBarsPadding().fillMaxSize()) {
            LinearProgressIndicator(
                progress = { (index + 1f) / steps.size },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            when (steps[index]) {
                Step.WELCOME -> StepPage(
                    icon = ImageVector.vectorResource(R.drawable.ic_cake),
                    title = "Never miss a birthday",
                    body = "Birthdays lists your contacts' birthdays, reminds you on the day and helps you send " +
                        "a WhatsApp message.\n\nWhat you set here is saved in your own Google Cloud and shows up on your other device. The next screens ask for the " +
                        "access it needs; you can change any of it later in the system settings.",
                    primary = "Get started",
                    onPrimary = ::next,
                    onSkip = null,
                )
                Step.CONTACTS -> StepPage(
                    icon = Icons.Default.Person,
                    title = "Access to contacts",
                    body = "Used to list your contacts and import the birthdays already saved in them.\n\n" +
                        "A birthday you set in T is saved in your Google contacts; nothing else in them is changed. The list never leaves this device: only what you set for someone in T is synced.",
                    primary = "Allow access",
                    onPrimary = requestContacts,
                    onSkip = ::next,
                )
                Step.NOTIFICATIONS -> StepPage(
                    icon = Icons.Default.Notifications,
                    title = "Notifications",
                    body = "Needed to remind you on the birthday (and before it, if you choose) and to tell you " +
                        "when it's time to send a scheduled message.",
                    primary = "Allow notifications",
                    onPrimary = requestNotifications,
                    onSkip = ::next,
                )
                Step.EXACT_ALARMS -> StepPage(
                    icon = Icons.Default.DateRange,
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
                    icon = Icons.Default.Info,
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

@Composable
private fun StepPage(
    icon: ImageVector,
    title: String,
    body: String,
    primary: String,
    onPrimary: () -> Unit,
    onSkip: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(112.dp).background(Tone.Pink.soft, CircleShape), Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = Tone.Pink.ink)
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(body, Modifier.widthIn(max = 480.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        Button(onClick = onPrimary, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(54.dp)) { Text(primary) }
        if (onSkip != null) {
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        }
    }
}
