package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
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
        SectionHeader("Birthdays")
        Tile(Modifier.fillMaxWidth()) {
            Text("See whose birthday is next and get a reminder on the day.")
            Button(onClick = onSetUp) { Text("Set up") }
        }
        return
    }
    val snapshot by repository.snapshot.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val upcoming = snapshot?.contacts.orEmpty()
        .filter { !it.hidden && it.birthday != null }
        .sortedWith(compareBy({ it.daysUntil(today) }, { it.name.lowercase() }))
    val next = upcoming.take(maxOf(SHOWN, upcoming.count { it.daysUntil(today) == 0 }))

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionHeader("Birthdays", "All birthdays", onOpenAll)
        when {
            snapshot == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            next.isEmpty() -> Text("No birthdays yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        next.forEachIndexed { index, contact ->
            val occurrence = contact.nextOccurrence(today)!!
            GroupRow(
                groupShape(index, next.size), onClick = { onOpenContact(contact.lookupKey) },
                color = if (occurrence == today) Tone.Pink.soft else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                ContactAvatar(contact.photoUri, contact.name)
                TwoLines(
                    contact.name,
                    listOfNotNull(Format.relativeDays(contact.daysUntil(today)!!), contact.ageTurning(occurrence.year)?.let { "turns $it" }).joinToString(" · "),
                )
                val status = contact.statuses[occurrence.year]
                if (status != null) {
                    StatusChip(status)
                } else if (occurrence == today) {
                    Button(onClick = { onOpenReview(contact.lookupKey, occurrence.year) }) { Text("Message") }
                }
            }
        }
    }
}
