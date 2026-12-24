package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.FigureTile
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.domain.CHECK_DAYS
import io.github.tomasmendes94.everything.feature.diet.domain.DayBalance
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
        Text("Loading…", Modifier.padding(16.dp))
        return
    }
    val days = overview.days // oldest first, today last
    val average = remember(days) { average(days.dropLast(1).takeLast(7)) }
    val check = remember(overview) { scaleCheck(days, overview.weights, today) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(key = "average") {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Last 7 days, without today")
                    if (average == null) {
                        Tile(Modifier.fillMaxWidth()) { Text("No day to count yet. A day counts when all its meals have calories and T knows what you burned.") }
                    } else {
                        Tile(Modifier.fillMaxWidth()) {
                            Text("Balance", style = MaterialTheme.typography.labelLarge)
                            Text("${signed(average.balance)} kcal a day", style = MaterialTheme.typography.headlineLarge)
                            Tag("${average.daysCounted} of 7 days counted", Tone.Indigo)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FigureTile("Eaten", number(average.eaten), Modifier.weight(1f), "kcal a day", Tone.Orange)
                            FigureTile("Burned", number(average.burned), Modifier.weight(1f), if (average.estimated) "kcal, estimate" else "kcal a day", Tone.Amber)
                        }
                    }
                    check?.let {
                        Tile(Modifier.fillMaxWidth()) {
                            Text("Last 3 weeks", style = MaterialTheme.typography.labelLarge)
                            Text("The balance says ${signedKg(it.expectedKg)}, the scale says ${signedKg(it.actualKg)}.")
                            if (it.agrees) Tag("They agree", Tone.Teal) else Tag("They disagree, so the calories are off", Tone.Amber)
                        }
                    }
                    if (days.none { it.burned != null }) SectionCard("Calories you burn") {
                        Text("T needs Health Connect on your phone, or your height, birth year and weight, to work this out.")
                        Button(onClick = onOpenSettings) { Text("Set up") }
                    }
                }
            }
            val shown = days.takeLast(SHOWN_DAYS).asReversed()
            val signs = listOfNotNull(
                "~ T's own estimate, because no app measured it.".takeIf { shown.any { it.burned?.estimated == true } },
                "+ One or more meals have no calories yet, so the day does not count.".takeIf { shown.any { (it.eaten?.mealsWithoutKcal ?: 0) > 0 } },
            )
            item(key = "header") {
                SectionHeader("Day by day")
                if (signs.isNotEmpty()) {
                    Text(signs.joinToString("\n"), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(shown, key = { _, day -> day.date.toString() }) { index, day -> BalanceRow(day, today, groupShape(index, shown.size), onClick = { onOpenDay(day.date) }) }
        }
    }
}

@Composable
private fun BalanceRow(day: DayBalance, today: LocalDate, shape: Shape, onClick: () -> Unit) = GroupRow(shape, onClick) {
    Column(Modifier.weight(1f)) {
        Text(if (day.date == today) "Today so far" else day.date.short(), style = MaterialTheme.typography.bodyLarge)
        val eaten = day.eaten?.let { number(it.kcal) + (if (it.mealsWithoutKcal > 0) "+" else "") + " eaten" }
        val burned = day.burned?.let { (if (it.estimated) "~" else "") + number(it.kcal) + " burned" }
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        listOfNotNull(day.measured.steps?.let { "${number(it)} steps" }, listOfNotNull(eaten, burned).joinToString(" · ").ifEmpty { null })
            .ifEmpty { listOf("Nothing known") }.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = quiet) }
    }
    // Before the day is over, this would look like eating too much, or too little.
    day.balance?.takeIf { day.date != today }?.let { Text(signed(it), style = MaterialTheme.typography.titleLarge) }
}

internal fun signed(kcal: Int): String = (if (kcal > 0) "+" else if (kcal < 0) "−" else "") + number(kotlin.math.abs(kcal))

private fun signedKg(kg: Double): String = String.format(Locale.getDefault(), "%+.1f kg", kg).replace('-', '−')
