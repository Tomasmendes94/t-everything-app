package io.github.tomasmendes94.everything.feature.birthdays.ui.contact

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.TimeDialog
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdaySource
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import io.github.tomasmendes94.everything.feature.birthdays.system.ContactEditor
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusTag
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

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

    TScreen(
        contact?.name.orEmpty(), onBack, snackbar = snackbar,
        actions = {
            if (contact != null) Box {
                IconAction(TIcons.More, "More", onClick = { menuOpen = true })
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
    ) {
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            contact == null -> Text("This contact is not in this device's contacts.", Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
            else -> SheetColumn(spacing = 16.dp) {
                var editingBirthday by remember { mutableStateOf(false) }
                if (contact.hidden) Note(Tone.Warn, "It isn't listed and you get no reminders for it.", title = "This contact is hidden")
                if (contact.birthday != null) {
                    MessageSection(contact, state, vm, onOpenReview)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("No birthday saved for this contact.", Modifier.weight(1f))
                        if (contact.photoUri != null) ContactAvatar(contact.photoUri, contact.name, size = 64.dp)
                    }
                    PrimaryButton(onClick = { editingBirthday = true }, Modifier.fillMaxWidth()) { Text("Add birthday") }
                }
                ContactSection(contact, state, vm, onEditInContacts = editInContacts, onEditBirthday = { editingBirthday = true })
                TemplateSection(contact, state, vm)

                if (editingBirthday) BirthdayDialog(
                    initial = contact.birthday,
                    onDismiss = { editingBirthday = false },
                    onSave = {
                        vm.saveBirthday(it)
                        editingBirthday = false
                    },
                )
            }
        }
    }
}

/** The birthday being acted on, and everything you can do about it: write, schedule, and say that it is done. */
@Composable
private fun MessageSection(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel, onOpenReview: (Int) -> Unit) {
    val context = LocalContext.current
    val today = state.today
    val focus = contact.focusOccurrence(today) ?: return
    val next = contact.nextOccurrence(today) ?: return
    val status = contact.statuses[focus.year]
    val scheduled = contact.scheduledMessage?.takeIf { it.occurrenceYear == next.year }
    var scheduling by rememberSaveable { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (focus == today) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TIcon(TIcons.Cake, null, Modifier.size(20.dp), tint = Tone.Warn.ink)
                    Tag("Birthday today", Tone.Warn)
                }
            } else {
                Text(
                    if (focus.isBefore(today)) "Birthday was ${ChronoUnit.DAYS.between(focus, today).let { if (it == 1L) "yesterday" else "$it days ago" }}"
                    else "Next birthday · ${Format.relativeDays(contact.daysUntil(today)!!)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(Format.longDate(focus), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            contact.ageTurning(focus.year)?.let {
                Text("${contact.firstName ?: contact.name} ${if (focus.isBefore(today)) "turned" else "turns"} $it", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (contact.photoUri != null) ContactAvatar(contact.photoUri, contact.name, size = 64.dp)
    }

    // While you schedule one, its Save is the button of this screen.
    if (!scheduling && (status == null || scheduled == null)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
        ) {
            if (status == null) PrimaryButton(onClick = { onOpenReview(focus.year) }, Modifier.weight(1f)) {
                ButtonIcon(TIcons.Edit)
                Text("Write message")
            }
            if (scheduled == null) SecondButton(onClick = { scheduling = true }, Modifier.weight(1f)) {
                ButtonIcon(TIcons.Clock)
                Text("Schedule")
            }
        }
    }
    if (status != null) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            StatusTag(status)
            QuietButton("Clear", onClick = { vm.setStatus(focus.year, null) })
        }
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            LinkButton("Mark as sent", onClick = { vm.setStatus(focus.year, WishStatus.SENT) }, goes = false, icon = TIcons.Check)
            QuietButton("Skip", onClick = { vm.setStatus(focus.year, WishStatus.SKIPPED) })
        }
    }

    when {
        scheduling -> ScheduleForm(contact, state, vm, next, onDone = { scheduling = false })
        scheduled != null -> Note(Tone.Good) {
            Text("WhatsApp message on ${Format.shortDate(next)} at ${Format.time(context, scheduled.minuteOfDay)}", style = MaterialTheme.typography.titleSmall)
            Text(scheduled.text, style = MaterialTheme.typography.bodyMedium, maxLines = 5)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LinkButton("Edit", onClick = { scheduling = true }, goes = false)
                QuietButton("Cancel schedule", onClick = vm::cancelSchedule)
            }
        }
        else -> Note(Tone.Good, "Schedule a reminder for ${Format.shortDate(next)} with your message ready. You press Send in WhatsApp yourself.")
    }

    val previous = contact.previousOccurrence(today)
    val previousStatus = previous?.let { contact.statuses[it.year] }
    if (previous != null && previous != focus && previousStatus != null) {
        Text(
            "Last birthday (${Format.shortDate(previous)}): ${if (previousStatus == WishStatus.SENT) "message sent" else "skipped"}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScheduleForm(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel, next: LocalDate, onDone: () -> Unit) {
    val context = LocalContext.current
    val scheduled = contact.scheduledMessage?.takeIf { it.occurrenceYear == next.year }
    var minute by rememberSaveable { mutableIntStateOf(scheduled?.minuteOfDay ?: state.settings.notifyMinuteOfDay) }
    var text by rememberSaveable { mutableStateOf(scheduled?.text ?: vm.composeMessage(contact, next.year)) }
    var pickingTime by remember { mutableStateOf(false) }

    Rule()
    Text("Scheduled WhatsApp message", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    Text("T reminds you on ${Format.shortDate(next)} with the message ready. You press Send in WhatsApp yourself.", style = MaterialTheme.typography.bodyMedium)
    SecondButton(onClick = { pickingTime = true }) {
        ButtonIcon(TIcons.Clock)
        Text("Time: ${Format.time(context, minute)}")
    }
    if (next == state.today && LocalTime.now().let { it.hour * 60 + it.minute } >= minute) {
        Note(Tone.Warn, "You'll be notified right after saving.", title = "That time has already passed today")
    }
    TTextField(value = text, onValueChange = { text = it }, label = { Text("Message") }, minLines = 3, modifier = Modifier.fillMaxWidth())
    LinkButton("Reset to template", onClick = { text = vm.composeMessage(contact, next.year) }, goes = false)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        PrimaryButton(
            onClick = {
                vm.schedule(next.year, minute, text.trim())
                onDone()
            },
            Modifier.weight(1f), enabled = text.isNotBlank(),
        ) { Text("Save") }
        QuietButton("Cancel", onDone)
    }
    if (pickingTime) {
        TimeDialog(minute, onDismiss = { pickingTime = false }) {
            minute = it
            pickingTime = false
        }
    }
}

@Composable
private fun ContactSection(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel, onEditInContacts: () -> Unit, onEditBirthday: () -> Unit) = Column {
    Rule()
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.SpaceBetween, Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Contact", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        TextButton(onEditInContacts, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text("Edit in Contacts")
            TIcon(TIcons.OpenOut, null, Modifier.padding(start = 6.dp).size(20.dp))
        }
    }
    contact.birthday?.let { birthday ->
        TRow {
            TIcon(TIcons.Cake, null)
            TwoLines(Format.birthday(birthday), if (contact.source == BirthdaySource.PHONE) "Birthday from your contacts" else "Birthday saved only in T, not in Google contacts")
            LinkButton("Edit", onEditBirthday, goes = false)
        }
        if (contact.source == BirthdaySource.APP) {
            val phoneBirthday = contact.phoneBirthday
            if (phoneBirthday != null) {
                LinkButton("Use contacts' date (${Format.birthday(phoneBirthday)})", onClick = { vm.dropOwnBirthday() }, Modifier.padding(start = 34.dp, bottom = 8.dp), goes = false)
            } else {
                DangerButton(onClick = { vm.dropOwnBirthday() }, Modifier.padding(start = 38.dp, bottom = 12.dp)) { Text("Remove birthday") }
            }
        }
    }
    Numbers(state, vm)
}

/** The numbers of the contact. You choose which one WhatsApp and SMS get. */
@Composable
private fun Numbers(state: ContactDetailUiState, vm: ContactDetailViewModel) {
    val phones = state.phones
    when {
        phones == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        phones.isEmpty() -> TRow {
            TIcon(TIcons.Phone, null)
            Text(
                state.contact?.phoneNumber?.let { "Using ${PhoneNormalizer.display(it)} (saved earlier)." }
                    ?: "This contact has no phone numbers (or contacts access is off).",
                Modifier.weight(1f),
            )
        }
        else -> {
            phones.forEach { option ->
                val number = option.normalized
                val chosen = number != null && number == state.selectedNumber
                TRow(
                    modifier = Modifier.selectable(chosen, enabled = number != null, role = Role.RadioButton, onClick = { number?.let(vm::selectNumber) }),
                ) {
                    TIcon(TIcons.Phone, null)
                    TwoLines(
                        number?.let(PhoneNormalizer::display) ?: option.raw,
                        "${option.label} · ${if (number == null) "not a valid number" else if (chosen) "WhatsApp and SMS" else "tap to use this one"}",
                    )
                    if (chosen) TIcon(TIcons.Check, null, tint = Tone.Good.ink)
                }
            }
            Rule()
            Text(
                "Numbers without a country code get ${state.settings.countryCode} (change it in Settings).",
                Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TemplateSection(contact: Contact, state: ContactDetailUiState, vm: ContactDetailViewModel) {
    val default = state.settings.defaultTemplate
    val saved = contact.customTemplate ?: default
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    val year = contact.nextOccurrence(state.today)?.year ?: state.today.year

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Rule()
        SectionHeader("Message template")
        TTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("For ${contact.firstName ?: contact.name}") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
            supportingText = { Text("Available fields: {firstName}, {name}, {age}") },
        )
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            LinkButton("Save template", onClick = { vm.saveTemplate(text) }, goes = false, enabled = text.isNotBlank() && text != saved)
            if (contact.customTemplate != null) QuietButton("Use the default", onClick = { vm.saveTemplate(null) })
        }
        Text(
            if (contact.customTemplate != null) "Only for this contact, instead of the default template from Settings." else "This is the default template from Settings. A change here is only for this contact.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Preview", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
        Text(vm.preview(text, contact, year), style = MaterialTheme.typography.bodyMedium)
        if (contact.ageTurning(year) == null && text.contains("{age}", ignoreCase = true)) {
            Text(TemplateEngine.AGE_RULE_EXPLANATION, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
