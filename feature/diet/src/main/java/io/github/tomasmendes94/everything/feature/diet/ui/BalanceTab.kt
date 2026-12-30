package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.domain.Burned
import io.github.tomasmendes94.everything.feature.diet.domain.CHECK_DAYS
import io.github.tomasmendes94.everything.feature.diet.domain.DayBalance
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.average
import io.github.tomasmendes94.everything.feature.diet.domain.scaleCheck
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

private const val SHOWN_DAYS = 14

/** Calories eaten against calories burned. */
@Composable
internal fun BalanceTab(repository: DietRepository, today: LocalDate, onOpenSettings: () -> Unit, onOpenDay: (LocalDate) -> Unit) {
    val overview = collected(today) { repository.overview(today, CHECK_DAYS) }
    if (overview == null) {
        Text("Loading…", Modifier.padding(GUTTER))
        return
    }
    val days = overview.days // oldest first, today last
    val average = remember(days) { average(days.dropLast(1).takeLast(7)) }
    val check = remember(overview) { scaleCheck(days, overview.weights, today) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, top = 12.dp, bottom = 24.dp)) {
            item(key = "average") {
                Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Quiet("Last 7 days (${period(today.minusDays(7), today.minusDays(1))}, without today)")
                        average?.let { Tag("${it.daysCounted} of 7 days", Tone.Good) }
                    }
                    if (average == null) {
                        Text("No day to count yet. A day counts when all its meals have calories and T knows what you burned.")
                    } else {
                        Figure(signed(average.balance), "kcal a day", color = balanceColor(average.balance))
                        Rule()
                        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(16.dp)) {
                            Average("Eaten average", number(average.eaten), "kcal a day", Modifier.weight(1f))
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Average("Burned average", Burned(average.burned, average.estimated).text(), if (average.estimated) "kcal, estimate" else "kcal a day", Modifier.weight(1f))
                        }
                        Rule()
                    }
                    check?.let {
                        Note(
                            if (it.agrees) Tone.Good else Tone.Warn,
                            "The balance says ${signedKg(it.expectedKg)}, the scale says ${signedKg(it.actualKg)}." + if (it.agrees) "" else " So the calories are off.",
                            title = "${period(it.from, it.to)}: they ${if (it.agrees) "agree" else "disagree"}",
                        )
                    }
                    if (days.none { it.burned != null }) SectionCard("Calories you burn") {
                        Text("T needs Health Connect on your phone, or your height, birth year and weight, to work this out.")
                        PrimaryButton(onClick = onOpenSettings) { Text("Set up") }
                    }
                }
            }
            val shown = days.takeLast(SHOWN_DAYS).asReversed()
            // Before the day is over, its balance would look like eating too much, or too little.
            item(key = "today") { BalanceRow(shown.first(), today, onClick = { onOpenDay(today) }) }
            item(key = "header") {
                Rule()
                if (shown.any { it.burned?.estimated == true }) NotedHeader("Day by day", "~ T's own estimate") else SectionHeader("Day by day")
                if (shown.any { (it.eaten?.mealsWithoutKcal ?: 0) > 0 }) {
                    Quiet("+ One or more meals have no calories yet, so the day does not count.", Modifier.padding(bottom = 10.dp))
                }
            }
            items(shown.drop(1), key = { it.date.toString() }) { day -> BalanceRow(day, today, onClick = { onOpenDay(day.date) }) }
        }
    }
}

@Composable
private fun Average(label: String, value: String, unit: String, modifier: Modifier) = Column(modifier) {
    Quiet(label)
    Text(value, style = MaterialTheme.typography.headlineSmall)
    Quiet(unit)
}

@Composable
private fun BalanceRow(day: DayBalance, today: LocalDate, onClick: () -> Unit) = TRow(onClick) {
    val isToday = day.date == today
    Column(Modifier.width(72.dp)) {
        Text(if (isToday) "Today" else day.date.inList(today), style = MaterialTheme.typography.titleSmall)
        if (isToday) Quiet("So far")
    }
    Column(Modifier.weight(1f)) {
        val eaten = day.eaten?.let { number(it.kcal) + (if (it.mealsWithoutKcal > 0) "+" else "") + " eaten" }
        val burned = day.burned?.let { "${it.text()} burned" }
        val both = listOfNotNull(eaten, burned).joinToString(" · ")
        if (both.isNotEmpty()) Text(both, style = MaterialTheme.typography.bodyMedium)
        day.measured.steps?.let { Quiet("${number(it)} steps") }
        if (both.isEmpty() && day.measured.steps == null) Quiet("Nothing known")
    }
    val balance = day.balance?.takeIf { !isToday }
    Text(balance?.let(::signed) ?: "–", style = MaterialTheme.typography.titleSmall, color = balance?.let { balanceColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun balanceColor(kcal: Int) = if (kcal > 0) Tone.Warn.ink else Tone.Good.ink

internal fun signed(kcal: Int): String = (if (kcal > 0) "+" else if (kcal < 0) "−" else "") + number(abs(kcal))

internal fun signedKg(kg: Double): String = String.format(Locale.getDefault(), "%+.1f kg", kg).replace('-', '−')
