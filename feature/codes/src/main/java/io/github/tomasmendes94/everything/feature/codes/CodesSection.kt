package io.github.tomasmendes94.everything.feature.codes

import android.Manifest
import android.content.ActivityNotFoundException
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.reminders.reminders
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest

/** The switch for this device, and what Android has to allow. */
@Composable
fun CodesSection(codes: CodesModule) {
    val context = LocalContext.current
    val enabled by codes.enabled.collectAsStateWithLifecycle()
    val reminders by context.reminders.enabled.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(CodeAccess.of(context)) }
    LifecycleResumeEffect(Unit) {
        access = CodeAccess.of(context)
        onPauseOrDispose {}
    }
    val askSms = rememberPermissionRequest(Manifest.permission.RECEIVE_SMS) { access = CodeAccess.of(context) }

    SectionCard(codes.title) {
        Rule()
        LabeledRow(
            "Agents can ask for codes",
            supporting = "Login codes that arrive on this device. You get an alert each time. When the message is about money, T asks you first.",
        ) {
            Switch(checked = enabled, onCheckedChange = codes::setEnabled, modifier = Modifier.semantics { contentDescription = "Agents can ask for codes" })
        }
        if (!enabled) return@SectionCard
        if (!reminders) Small("T cannot ask you about codes for payments: “This device sends reminders” is off.")
        Rule()
        StatusRow(ok = access.sms, label = "SMS", problem = "T cannot read codes that come by SMS.", fix = askSms)
        Rule()
        StatusRow(
            ok = access.notifications,
            label = "Notifications",
            problem = "T cannot read codes from other apps, such as WhatsApp or email.",
            fix = {
                try {
                    context.startActivity(CodeAccess.notificationSettings(context))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(CodeAccess.appSettings(context))
                }
            },
        )
        if (!access.sms || !access.notifications) {
            Small("Does Android refuse it? In App info, open the menu at the top right and choose \"Allow restricted settings\". Then try again.")
            LinkButton("App info", { context.startActivity(CodeAccess.appSettings(context)) }, goes = false)
        }
        if (access.notifications && !access.hiddenCodes) {
            Small("Android still hides codes in notifications from T. To change that, run this once on a PC with this device connected:")
            SelectionContainer { Text(CodeAccess.command(context), style = MonoText) }
        }
    }
}

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
