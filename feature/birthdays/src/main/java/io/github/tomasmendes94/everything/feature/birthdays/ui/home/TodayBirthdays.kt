package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusChip
import java.time.LocalDate

private const val SHOWN = 3

/** The card on the Today screen: everyone whose birthday is today, and the next ones up to [SHOWN]. */
@Composable
fun TodayBirthdays(
    repository: BirthdayRepository,
    isSetUp: Boolean,
    onSetUp: () -> Unit,
    onOpenContact: (String) -> Unit,
    onOpenReview: (lookupKey: String, year: Int) -> Unit,
    onOpenAll: () -> Unit,
) {
    if (!isSetUp) {
        Text("See whose birthday is next and get a reminder on the day.")
        Button(onClick = onSetUp) { Text("Set up") }
        return
    }
    val snapshot by repository.snapshot.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val upcoming = snapshot?.contacts.orEmpty()
        .filter { !it.hidden && it.birthday != null }
        .sortedWith(compareBy({ it.daysUntil(today) }, { it.name.lowercase() }))
    val next = upcoming.take(maxOf(SHOWN, upcoming.count { it.daysUntil(today) == 0 }))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            snapshot == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            next.isEmpty() -> Text("No birthdays yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        next.forEach { contact ->
            val occurrence = contact.nextOccurrence(today)!!
            Row(
                Modifier.fillMaxWidth().clickable { onOpenContact(contact.lookupKey) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ContactAvatar(contact.photoUri, contact.name)
                Column(Modifier.weight(1f)) {
                    Text(contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            Format.relativeDays(contact.daysUntil(today)!!),
                            contact.ageTurning(occurrence.year)?.let { "turns $it" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val status = contact.statuses[occurrence.year]
                if (status != null) {
                    StatusChip(status)
                } else if (occurrence == today) {
                    FilledTonalButton(onClick = { onOpenReview(contact.lookupKey, occurrence.year) }) { Text("Message") }
                }
            }
        }
        TextButton(onClick = onOpenAll) { Text("All birthdays") }
    }
}
