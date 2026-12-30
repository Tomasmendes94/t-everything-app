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
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.birthdays.Routes
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusChip
import java.time.LocalDate

/** The card on the Today screen: everyone whose birthday is today, and the next ones up to [people], at most [days] ahead. */
@Composable
fun TodayBirthdays(
    repository: BirthdayRepository,
    people: Int,
    days: Int,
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
    val next = upcoming.filter { it.daysUntil(today)!! <= days }.take(maxOf(people, upcoming.count { it.daysUntil(today) == 0 }))

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionHeader("Birthdays", "All birthdays", onOpenAll)
        when {
            snapshot == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            next.isEmpty() -> Text(if (upcoming.isEmpty()) "No birthdays yet." else "None in the next $days days.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
internal fun birthdaysLine(repository: BirthdayRepository, isSetUp: Boolean): Line? {
    if (!isSetUp) return Line("Set up")
    val snapshot = repository.snapshot.collectAsStateWithLifecycle().value ?: return null
    val today = LocalDate.now()
    val upcoming = snapshot.contacts.filter { !it.hidden && it.birthday != null }.sortedWith(compareBy({ it.daysUntil(today) }, { it.name.lowercase() }))
    val now = upcoming.filter { it.daysUntil(today) == 0 }
    return when {
        now.size == 1 -> Line("${now[0].name}'s birthday is today", isNeeded = true, Routes.contact(now[0].lookupKey))
        now.isNotEmpty() -> Line("Birthdays today: ${now.joinToString { it.name }}", isNeeded = true)
        else -> Line(upcoming.firstOrNull()?.let { "Next: ${it.name} · ${Format.relativeDays(it.daysUntil(today)!!)}" } ?: "No birthdays yet")
    }
}
