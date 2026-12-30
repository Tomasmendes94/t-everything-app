package io.github.tomasmendes94.everything.feature.birthdays.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.system.MessageLauncher
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusTag
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(repository: BirthdayRepository, lookupKey: String, occurrenceYear: Int, onBack: () -> Unit) {
    val vm = viewModel { ReviewViewModel(lookupKey, occurrenceYear, repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val contact = state.contact
    var text by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(contact != null) {
        if (text == null && contact != null) text = vm.initialMessage(contact)
    }

    TScreen(
        "Birthday message", onBack, snackbar = snackbar,
    ) {
        val message = text
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            contact == null -> Text("This contact is not in this device's contacts.", Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
            message == null -> Unit // text is filled in by the LaunchedEffect above on the next frame
            else -> SheetColumn(spacing = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ContactAvatar(contact.photoUri, contact.name, size = 56.dp)
                    Column {
                        Text(contact.name, style = MaterialTheme.typography.titleLarge)
                        state.occurrence?.let { occ ->
                            Text(
                                listOfNotNull(whenText(occ), contact.ageTurning(occ.year)?.let { "turns $it" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                state.status?.let { status ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        StatusTag(status)
                        LinkButton("Undo", onClick = vm::undo, goes = false)
                    }
                }

                val phones = state.phones.orEmpty()
                val usable = phones.filter { it.normalized != null }
                val number = state.selectedNumber
                if (usable.size > 1) {
                    DropdownSelector(
                        label = "To",
                        selected = usable.firstOrNull { it.normalized == number },
                        options = usable,
                        display = { "${PhoneNormalizer.display(it.normalized!!)} (${it.label})" },
                        onSelect = { vm.selectNumber(it.normalized!!) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (number != null) {
                    Text("To: ${PhoneNormalizer.display(number)}", style = MaterialTheme.typography.titleMedium)
                } else if (state.phones != null) {
                    Note(Tone.Warn, "WhatsApp will open its chat picker; SMS lets you choose the recipient.", title = "No usable phone number for this contact")
                }

                TTextField(
                    value = message,
                    onValueChange = { text = it },
                    label = { Text("Message") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                LinkButton("Reset to template", onClick = { text = vm.templateMessage(contact) }, goes = false)

                val hasWhatsApp = remember { MessageLauncher.whatsAppPackage(context) != null }
                if (hasWhatsApp) {
                    PrimaryButton(
                        onClick = {
                            if (MessageLauncher.openWhatsApp(context, number, message)) {
                                vm.markSent()
                            } else {
                                scope.launch { snackbar.showSnackbar("Couldn't open WhatsApp. Try SMS instead.") }
                            }
                        },
                        enabled = message.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ButtonIcon(TIcons.Send)
                        Text("Send via WhatsApp")
                    }
                } else {
                    Note(Tone.Warn, "You can send it as an SMS.", title = "WhatsApp isn't installed on this device")
                }
                SecondButton(
                    onClick = {
                        if (MessageLauncher.openSms(context, number, message)) {
                            vm.markSent()
                        } else {
                            scope.launch { snackbar.showSnackbar("No SMS app found.") }
                        }
                    },
                    enabled = message.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Send via SMS") }
                if (state.status == null) {
                    QuietButton("Skip this year", onClick = vm::skip, Modifier.fillMaxWidth())
                }
                Text(
                    "WhatsApp (or your SMS app) opens with the message ready: tap Send there. This birthday is then " +
                        "marked \"Message sent\"; tap Undo above if you didn't send it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun whenText(occurrence: LocalDate): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), occurrence).toInt()
    return when {
        days >= 0 -> Format.relativeDays(days)
        days == -1 -> "Yesterday"
        else -> "${-days} days ago"
    }
}
