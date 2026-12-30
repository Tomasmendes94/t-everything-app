package io.github.tomasmendes94.everything.feature.birthdays.ui.settings

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.TimeDialog
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsAllowed
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format

private val ADVANCE_OPTIONS = listOf(0, 1, 3, 7)

private fun advanceLabel(days: Int) = when (days) {
    0 -> "Off"
    1 -> "1 day before"
    7 -> "1 week before"
    else -> "$days days before"
}

private const val SAMPLE_NAME = "Ana Silva"
private const val SAMPLE_FIRST_NAME = "Ana"
private const val SAMPLE_AGE = 30

@Composable
fun SettingsScreen(repository: BirthdayRepository, onBack: () -> Unit, onOpenHidden: () -> Unit) {
    val vm = viewModel { SettingsViewModel(repository) }
    val state by vm.state.collectAsStateWithLifecycle()

    TScreen("Birthday settings", onBack = onBack) {
        SheetColumn(spacing = 24.dp) {
            RemindersSection(state, vm)
            TemplateSection(state.settings.defaultTemplate, vm)
            CountryCodeSection(state.settings.countryCode, vm)
            ContactsSection(state, onOpenHidden)
        }
    }
}

@Composable
private fun RemindersSection(state: SettingsUiState, vm: SettingsViewModel) {
    val context = LocalContext.current
    var pickingTime by remember { mutableStateOf(false) }
    SectionCard("Reminders") {
        LabeledRow("Notification time", supporting = "On the birthday (and for advance reminders)") {
            SecondButton(onClick = { pickingTime = true }) { Text(Format.time(context, state.settings.notifyMinuteOfDay)) }
        }
        DropdownSelector(
            label = "Advance reminder",
            selected = state.settings.advanceDays,
            options = ADVANCE_OPTIONS,
            display = ::advanceLabel,
            onSelect = vm::setAdvanceDays,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (pickingTime) {
        TimeDialog(state.settings.notifyMinuteOfDay, onDismiss = { pickingTime = false }) {
            vm.setNotifyMinute(it)
            pickingTime = false
        }
    }
}

@Composable
private fun TemplateSection(saved: String, vm: SettingsViewModel) {
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    SectionCard("Default message template") {
        TTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Message") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Available fields: {firstName}, {name}, {age}") },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondButton(onClick = { vm.setDefaultTemplate(text.trim()) }, enabled = text.isNotBlank() && text != saved) { Text("Save") }
            if (text != TemplateEngine.DEFAULT_TEMPLATE) {
                QuietButton("Restore default", onClick = { text = TemplateEngine.DEFAULT_TEMPLATE })
            }
        }
        Text("Preview: $SAMPLE_NAME, turning $SAMPLE_AGE", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
        Text(TemplateEngine.render(text, SAMPLE_NAME, SAMPLE_FIRST_NAME, SAMPLE_AGE))
        Text("Preview: birth year unknown", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
        Text(TemplateEngine.render(text, SAMPLE_NAME, SAMPLE_FIRST_NAME, null))
        Text(
            TemplateEngine.AGE_RULE_EXPLANATION,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CountryCodeSection(saved: String, vm: SettingsViewModel) {
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    val digits = PhoneNormalizer.countryDigits(text)
    val valid = digits.length in 1..3
    SectionCard("Default country code") {
        Text(
            "Added to numbers saved without one, so WhatsApp can find them.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TTextField(
            value = text,
            onValueChange = { v -> text = "+" + v.filter(Char::isDigit).take(3) },
            label = { Text("Country code") },
            singleLine = true,
            isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            supportingText = {
                val example = PhoneNormalizer.normalize("912 345 678", text)
                Text(if (valid && example != null) "e.g. 912 345 678 → ${PhoneNormalizer.display(example)}" else "1–3 digits, e.g. +351")
            },
            modifier = Modifier.fillMaxWidth(),
        )
        SecondButton(onClick = { vm.setCountryCode("+$digits") }, enabled = valid && "+$digits" != saved) { Text("Save") }
    }
}

@Composable
private fun ContactsSection(state: SettingsUiState, onOpenHidden: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(contactsAllowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = contactsAllowed(context) }
    val requestContacts = rememberPermissionRequest(Manifest.permission.READ_CONTACTS) { allowed = it }

    SectionCard("Contacts") {
        StatusRow(
            ok = allowed,
            label = "Contacts access",
            problem = "Contacts and their birthdays can't be loaded.",
            fix = requestContacts,
        )
        TRow(onClick = onOpenHidden) {
            TwoLines("Hidden contacts", "${state.hidden.size} hidden")
            Go()
        }
    }
}
