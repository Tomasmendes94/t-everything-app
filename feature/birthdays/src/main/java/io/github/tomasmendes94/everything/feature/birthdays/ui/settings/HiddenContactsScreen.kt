package io.github.tomasmendes94.everything.feature.birthdays.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar

@Composable
fun HiddenContactsScreen(repository: BirthdayRepository, onBack: () -> Unit) {
    val vm = viewModel { SettingsViewModel(repository) }
    val state by vm.state.collectAsStateWithLifecycle()

    TScreen("Hidden contacts", Tint.Birthdays, onBack = onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (state.hidden.isEmpty()) {
                item {
                    Text(
                        "No hidden contacts. Swipe a contact left in the list to hide it.",
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(state.hidden, key = { _, contact -> contact.lookupKey }) { index, contact ->
                GroupRow(groupShape(index, state.hidden.size), onClick = null) {
                    ContactAvatar(contact.photoUri, contact.name)
                    TwoLines(contact.name, contact.birthday?.let(Format::birthday) ?: "No birthday")
                    TextButton(onClick = { vm.restore(contact) }) { Text("Restore") }
                }
            }
        }
    }
}
