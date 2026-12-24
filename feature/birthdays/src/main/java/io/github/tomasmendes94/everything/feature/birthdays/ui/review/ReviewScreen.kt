package io.github.tomasmendes94.everything.feature.birthdays.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.system.MessageLauncher
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusChip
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
        "Birthday message", Tint.Birthdays, onBack, snackbar = snackbar,
    ) {
        val message = text
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            contact == null -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("This contact is not in this device's contacts.")
            }
            message == null -> Unit // text is filled in by the LaunchedEffect above on the next frame
            else -> SheetColumn {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ContactAvatar(contact.photoUri, contact.name, size = 56.dp)
                    Column {
                        Text(contact.name, style = MaterialTheme.typography.titleLarge)
                        state.occurrence?.let { occ ->
                            Text(
                                listOfNotNull(whenText(occ), contact.ageTurning(occ.year)?.let { "turns $it" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                state.status?.let { status ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(status)
                        TextButton(onClick = vm::undo) { Text("Undo") }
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
                    Text("To: ${PhoneNormalizer.display(number)}", style = MaterialTheme.typography.bodyLarge)
                } else if (state.phones != null) {
                    Text(
                        "No usable phone number for this contact. WhatsApp will open its chat picker; SMS lets you choose the recipient.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                TTextField(
                    value = message,
                    onValueChange = { text = it },
                    label = { Text("Message") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { text = vm.templateMessage(contact) }) { Text("Reset to template") }

                val hasWhatsApp = remember { MessageLauncher.whatsAppPackage(context) != null }
                if (hasWhatsApp) {
                    Button(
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
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        Text("Send via WhatsApp", Modifier.padding(start = 8.dp))
                    }
                } else {
                    Text("WhatsApp isn't installed on this device.", color = MaterialTheme.colorScheme.error)
                }
                FilledTonalButton(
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
                    TextButton(onClick = vm::skip, modifier = Modifier.fillMaxWidth()) { Text("Skip this year") }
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
