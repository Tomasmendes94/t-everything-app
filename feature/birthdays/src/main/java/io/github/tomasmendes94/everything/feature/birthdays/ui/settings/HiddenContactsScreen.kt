package io.github.tomasmendes94.everything.feature.birthdays.ui.settings

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar

@Composable
fun HiddenContactsScreen(repository: BirthdayRepository, onBack: () -> Unit) {
    val vm = viewModel { SettingsViewModel(repository) }
    val state by vm.state.collectAsStateWithLifecycle()

    TScreen("Hidden contacts", onBack = onBack) {
        BoxWithConstraints {
            val side = maxOf(GUTTER, (maxWidth - FORM_WIDTH) / 2)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = side, vertical = 8.dp)) {
                if (state.hidden.isEmpty()) item {
                    Text(
                        "No hidden contacts. Swipe a contact left in the list to hide it.",
                        Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(state.hidden, key = { _, contact -> contact.lookupKey }) { index, contact ->
                    TRow(line = index > 0) {
                        ContactAvatar(contact.photoUri, contact.name)
                        TwoLines(contact.name, contact.birthday?.let(Format::birthday) ?: "No birthday")
                        LinkButton("Restore", onClick = { vm.restore(contact) }, goes = false)
                    }
                }
            }
        }
    }
}
