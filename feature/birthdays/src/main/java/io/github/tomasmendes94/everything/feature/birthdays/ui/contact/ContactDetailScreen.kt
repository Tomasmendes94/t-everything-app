package io.github.tomasmendes94.everything.feature.birthdays.ui.contact

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdaySource
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import io.github.tomasmendes94.everything.feature.birthdays.system.ContactEditor
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusChip
import io.github.tomasmendes94.everything.core.ui.TimeDialog
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailScreen(
    repository: BirthdayRepository,
    lookupKey: String,
    onBack: () -> Unit,
    onOpenReview: (occurrenceYear: Int) -> Unit,
) {
    val vm = viewModel { ContactDetailViewModel(lookupKey, repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val contact = state.contact
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Set while the Contacts app is open, so coming back triggers a refresh.
    var editingInContacts by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (editingInContacts) {
            editingInContacts = false
            vm.refreshAfterEdit()
        }
    }
    val editInContacts: () -> Unit = {
        val c = state.contact
        if (c != null) {
            if (ContactEditor.open(context, c.contactId, c.lookupKey)) {
                editingInContacts = true
            } else {
                scope.launch { snackbar.showSnackbar("No Contacts app found to edit this contact.") }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(contact?.name.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (contact != null) {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (contact.hidden) "Restore contact" else "Hide contact") },
                                onClick = {
                                    menuOpen = false
                                    vm.setHidden(!contact.hidden)
                                    if (!contact.hidden) onBack()
                                },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            contact == null -> Box(Modifier.padding(padding).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("This contact is not in this device's contacts.")
            }
            else -> Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Header(contact, state.today, onEditInContacts = editInContacts)
                if (contact.hidden) {
                    Text(
                        "This contact is hidden: it isn't listed and you get no reminders for it.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                BirthdaySection(contact, vm)
                if (contact.birthday != null) {
                    WishesSection(contact, state.today, vm, onOpenReview)
                    ScheduleSection(contact, state, vm)
                }
                NumberSection(state, vm)
                TemplateSection(contact, state, vm)
            }
        }
    }
}

@Composable
private fun Header(contact: Contact, today: LocalDate, onEditInContacts: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ContactAvatar(contact.photoUri, contact.name, size = 72.dp)
        Column {
            Text(contact.name, style = MaterialTheme.typography.headlineSmall)
            val next = contact.nextOccurrence(today)
            if (next != null) {
                val parts = buildList {
                    add(Format.relativeDays(contact.daysUntil(today)!!))
                    contact.ageTurning(next.year)?.let { add("turns $it") }
                }
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
            }
            TextButton(onClick = onEditInContacts, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Edit in Contacts", Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}

@Composable
private fun BirthdaySection(contact: Contact, vm: ContactDetailViewModel) {
    var editing by remember { mutableStateOf(false) }
    SectionCard("Birthday") {
        val birthday = contact.birthday
        if (birthday == null) {
            Text("No birthday saved for this contact.")
            Button(onClick = { editing = true }) { Text("Add birthday") }
        } else {
            Text(Format.birthday(birthday), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (contact.source == BirthdaySource.PHONE) "From your contacts" else "Set in T (your contacts are not changed)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = true }) { Text("Edit") }
                if (contact.source == BirthdaySource.APP) {
                    val phoneBirthday = contact.phoneBirthday
                    TextButton(onClick = { vm.saveBirthday(null) }) {
                        Text(if (phoneBirthday != null) "Use contacts' date (${Format.birthday(phoneBirthday)})" else "Remove")
                    }
                }
            }
        }
    }
    if (editing) {
        BirthdayDialog(
            initial = contact.birthday,
            onDismiss = { editing = false },
            onSave = {
                vm.saveBirthday(it)
                editing = false
            },
        )
    }
}

/** Sent / skipped state for the celebration being acted on, plus "write it now". */
@Composable
private fun WishesSection(contact: Contact, today: LocalDate, vm: ContactDetailViewModel, onOpenReview: (Int) -> Unit) {
    val focus = contact.focusOccurrence(today) ?: return
    val title = when {
        focus == today -> "Birthday today 🎉"
        focus.isBefore(today) -> "Birthday was ${ChronoUnit.DAYS.between(focus, today).let { if (it == 1L) "yesterday" else "$it days ago" }}"
        else -> "Next birthday"
    }
    SectionCard(title) {
        Text(Format.shortDate(focus) + (contact.ageTurning(focus.year)?.let { " · turns $it" } ?: ""))
        val status = contact.statuses[focus.year]
        if (status != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(status)
                TextButton(onClick = { vm.setStatus(focus.year, null) }) { Text("Clear") }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpenReview(focus.year) }) { Text("Write message") }
                OutlinedButton(onClick = { vm.setStatus(focus.year, WishStatus.SENT) }) { Text("Mark as sent") }
                TextButton(onClick = { vm.setStatus(focus.year, WishStatus.SKIPPED) }) { Text("Skip") }
            }
        }
        val previous = contact.previousOccurrence(today)
        val previousStatus = previous?.let { contact.statuses[it.year] }
        if (previous != null && previous != focus && previousStatus != null) {
            Text(
                "Last birthday (${Format.shortDate(previous)}): ${if (previousStatus == WishStatus.SENT) "message sent" else "skipped"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScheduleSection(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel) {
    val context = LocalContext.current
    val next = contact.nextOccurrence(state.today) ?: return
    val scheduled = contact.scheduledMessage?.takeIf { it.occurrenceYear == next.year }
    var editing by rememberSaveable { mutableStateOf(false) }

    SectionCard("Scheduled WhatsApp message") {
        if (!editing) {
            if (scheduled != null) {
                Text("${Format.shortDate(next)} at ${Format.time(context, scheduled.minuteOfDay)}", style = MaterialTheme.typography.bodyLarge)
                Text(scheduled.text, maxLines = 5, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { editing = true }) { Text("Edit") }
                    TextButton(onClick = vm::cancelSchedule) { Text("Cancel schedule") }
                }
            } else {
                Text(
                    "At the time you pick on ${Format.shortDate(next)} you'll get a notification. Tap it to review the " +
                        "message and open WhatsApp with it filled in, then press Send yourself. (WhatsApp doesn't " +
                        "allow other apps to send automatically.)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { editing = true }) { Text("Schedule message") }
            }
        } else {
            var minute by rememberSaveable { mutableIntStateOf(scheduled?.minuteOfDay ?: state.settings.notifyMinuteOfDay) }
            var text by rememberSaveable { mutableStateOf(scheduled?.text ?: vm.composeMessage(contact, next.year)) }
            var pickingTime by remember { mutableStateOf(false) }

            OutlinedButton(onClick = { pickingTime = true }) { Text("Time: ${Format.time(context, minute)}") }
            if (next == state.today && LocalTime.now().let { it.hour * 60 + it.minute } >= minute) {
                Text(
                    "That time has already passed today, so you'll be notified right after saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Message") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { text = vm.composeMessage(contact, next.year) }) { Text("Reset to template") }
                TextButton(onClick = { editing = false }) { Text("Cancel") }
                Button(
                    onClick = {
                        vm.schedule(next.year, minute, text.trim())
                        editing = false
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Save") }
            }
            if (pickingTime) {
                TimeDialog(minute, onDismiss = { pickingTime = false }) {
                    minute = it
                    pickingTime = false
                }
            }
        }
    }
}

@Composable
private fun NumberSection(state: ContactDetailUiState, vm: ContactDetailViewModel) {
    SectionCard("Number for WhatsApp / SMS") {
        val phones = state.phones
        when {
            phones == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            phones.isEmpty() -> Text(
                state.contact?.phoneNumber?.let { "Using ${PhoneNormalizer.display(it)} (saved earlier)." }
                    ?: "This contact has no phone numbers (or contacts access is off).",
            )
            else -> {
                val selected = state.selectedNumber
                phones.forEach { option ->
                    val usable = option.normalized != null
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = usable && option.normalized == selected,
                            enabled = usable,
                            role = Role.RadioButton,
                            onClick = { option.normalized?.let(vm::selectNumber) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = usable && option.normalized == selected, onClick = null, enabled = usable)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(option.normalized?.let(PhoneNormalizer::display) ?: option.raw)
                            Text(
                                if (usable) option.label else "${option.label} · not a valid number",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    "Numbers without a country code get ${state.settings.countryCode} (change it in Settings).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TemplateSection(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel) {
    val default = state.settings.defaultTemplate
    var useCustom by rememberSaveable(contact.customTemplate) { mutableStateOf(contact.customTemplate != null) }
    var text by rememberSaveable(contact.customTemplate) { mutableStateOf(contact.customTemplate ?: default) }
    val year = contact.nextOccurrence(state.today)?.year ?: state.today.year
    val template = if (useCustom) text else default

    SectionCard("Message template") {
        LabeledRow("Custom template for this contact", supporting = "Overrides the default template from Settings") {
            Switch(checked = useCustom, onCheckedChange = {
                useCustom = it
                if (!it) vm.saveTemplate(null)
            })
        }
        if (useCustom) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Placeholders: {firstName}, {name}, {age}") },
            )
            Button(onClick = { vm.saveTemplate(text) }, enabled = text.isNotBlank() && text != contact.customTemplate) {
                Text("Save template")
            }
        }
        Text("Preview", style = MaterialTheme.typography.labelLarge)
        Text(vm.preview(template, contact, year), style = MaterialTheme.typography.bodyMedium)
        if (contact.ageTurning(year) == null && template.contains("{age}", ignoreCase = true)) {
            Text(
                TemplateEngine.AGE_RULE_EXPLANATION,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
