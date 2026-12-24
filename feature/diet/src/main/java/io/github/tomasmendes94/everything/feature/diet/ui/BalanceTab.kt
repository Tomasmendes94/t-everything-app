package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.domain.CHECK_DAYS
import io.github.tomasmendes94.everything.feature.diet.domain.DayBalance
import io.github.tomasmendes94.everything.feature.diet.domain.average
import io.github.tomasmendes94.everything.feature.diet.domain.scaleCheck
import java.time.LocalDate
import java.util.Locale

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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item(key = "average") {
            SectionCard("Last 7 days, without today", Modifier.padding(bottom = 12.dp)) {
                if (average == null) {
                    Text("No day to count yet. A day counts when all its meals have calories and T knows what you burned.")
                } else {
                    Text("${signed(average.balance)} kcal a day", style = MaterialTheme.typography.headlineSmall)
                    Text("${number(average.eaten)} eaten, ${number(average.burned)} burned${if (average.estimated) " (estimate)" else ""}. ${average.daysCounted} of 7 days counted.")
                }
                check?.let {
                    Text(
                        "Last 3 weeks: the balance says ${signedKg(it.expectedKg)}, the scale says ${signedKg(it.actualKg)}. " +
                            if (it.agrees) "They agree." else "They disagree, so the calorie figures are off.",
                    )
                }
            }
        }
        if (days.none { it.burned != null }) item(key = "setup") {
            SectionCard("Calories you burn", Modifier.padding(bottom = 12.dp)) {
                Text("T needs Health Connect on your phone, or your height, birth year and weight, to work this out.")
                OutlinedButton(onClick = onOpenSettings) { Text("Set up") }
            }
        }
        val shown = days.takeLast(SHOWN_DAYS).asReversed()
        val signs = listOfNotNull(
            "~ T's own estimate, because no app measured it.".takeIf { shown.any { it.burned?.estimated == true } },
            "+ One or more meals have no calories yet, so the day does not count.".takeIf { shown.any { (it.eaten?.mealsWithoutKcal ?: 0) > 0 } },
        )
        if (signs.isNotEmpty()) item(key = "legend") {
            Text(signs.joinToString("\n"), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item(key = "header") {
            Column {
                DayRow("", "Steps", "Eaten", "Burned", "Balance", MaterialTheme.typography.labelMedium)
                HorizontalDivider()
            }
        }
        items(shown, key = { it.date.toString() }) { BalanceRow(it, today, onClick = { onOpenDay(it.date) }) }
    }
}

@Composable
private fun BalanceRow(day: DayBalance, today: LocalDate, onClick: () -> Unit) = DayRow(
    if (day.date == today) "Today so far" else day.date.short(),
    day.measured.steps?.let(::number) ?: "–",
    day.eaten?.let { number(it.kcal) + if (it.mealsWithoutKcal > 0) "+" else "" } ?: "–",
    day.burned?.let { (if (it.estimated) "~" else "") + number(it.kcal) } ?: "–",
    // Before the day is over, this would look like eating too much, or too little.
    day.balance?.takeIf { day.date != today }?.let(::signed) ?: "–",
    MaterialTheme.typography.bodyMedium.let { if (day.date == today) it.copy(color = MaterialTheme.colorScheme.onSurfaceVariant) else it },
    Modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
)

@Composable
private fun DayRow(date: String, steps: String, eaten: String, burned: String, balance: String, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(date, Modifier.weight(1.5f), style = style)
        listOf(steps, eaten, burned, balance).forEach { Text(it, Modifier.weight(1f), style = style, textAlign = TextAlign.End, maxLines = 1) }
    }
}

internal fun signed(kcal: Int): String = (if (kcal > 0) "+" else if (kcal < 0) "−" else "") + number(kotlin.math.abs(kcal))

private fun signedKg(kg: Double): String = String.format(Locale.getDefault(), "%+.1f kg", kg).replace('-', '−')
