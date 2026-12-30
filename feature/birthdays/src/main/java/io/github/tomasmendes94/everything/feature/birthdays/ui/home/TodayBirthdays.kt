package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.birthdays.Routes
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusTag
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
        Text("See whose birthday is next and get a reminder on the day.", Modifier.padding(bottom = 12.dp))
        SecondButton(onClick = onSetUp) { Text("Set up") }
        return
    }
    val snapshot by repository.snapshot.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val upcoming = snapshot?.contacts.orEmpty()
        .filter { !it.hidden && it.birthday != null }
        .sortedWith(compareBy({ it.daysUntil(today) }, { it.name.lowercase() }))
    val next = upcoming.filter { it.daysUntil(today)!! <= days }.take(maxOf(people, upcoming.count { it.daysUntil(today) == 0 }))

    SectionHeader("Birthdays", "All birthdays", onAction = onOpenAll)
    when {
        snapshot == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        next.isEmpty() -> Text(if (upcoming.isEmpty()) "No birthdays yet." else "None in the next $days days.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    next.forEachIndexed { index, contact ->
        val occurrence = contact.nextOccurrence(today)!!
        val ahead = contact.daysUntil(today)!!
        TRow(onClick = { onOpenContact(contact.lookupKey) }, line = index > 0) {
            TIcon(TIcons.Cake, null, tint = if (ahead == 0) Tone.Warn.ink else LocalContentColor.current)
            TwoLines(
                contact.name,
                listOfNotNull(if (ahead <= 1) Format.relativeDays(ahead) else Format.dayMonth(occurrence), contact.ageTurning(occurrence.year)?.let { "turns $it" }).joinToString(" · "),
            )
            val status = contact.statuses[occurrence.year]
            when {
                status != null -> StatusTag(status)
                ahead == 0 -> LinkButton("Message", onClick = { onOpenReview(contact.lookupKey, occurrence.year) }, goes = false)
                else -> Go()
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
