package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import java.time.LocalDate

/** Everything you ate on one day, and what you planned for it and did not log yet. */
@Composable
internal fun DayTab(
    repository: DietRepository,
    date: LocalDate,
    today: LocalDate,
    onStep: (Long) -> Unit,
    onToday: () -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onLogPlanned: (Meal) -> Unit,
) {
    val eaten = collected(date) { repository.eaten(Days(date, date)) }?.filter { it.date == date }
    val activity = collected(date) { repository.activity(Days(date, date)) }?.get(date)
    var planningActivity by remember { mutableStateOf(false) }
    val planned = collected(date) { repository.planned(Days(date, date)) }?.filter { it.date == date }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 12.dp,
    ) {
        item(key = "day", span = StaggeredGridItemSpan.FullLine) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Stepper(date.relative(today), previous = "Day before", next = "Day after", onStep = onStep, back = "Back to today", onReset = onToday.takeIf { date != today })
                val total = eaten?.let(Eaten::of)
                Text(total?.let { kcalText(it.kcal) } ?: "…", style = MaterialTheme.typography.headlineMedium)
                total?.range?.let { Text(rangeText(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                total?.missing()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        items(Slot.entries, key = { it.name }) { slot ->
            val meals = eaten.orEmpty().filter { it.slot == slot }
            val open = planned.orEmpty().filter { plan -> plan.slot == slot && eaten.orEmpty().none { it.id == plan.id } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(slot.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onOpenMeal(MealRef(planned = date > today, date, slot)) }) {
                            Icon(Icons.Default.Add, contentDescription = "Add to ${slot.title}")
                        }
                    }
                    meals.forEach { MealRow(it, eaten = true, onClick = { onOpenMeal(MealRef(it, planned = false)) }) }
                    open.forEach { meal ->
                        MealRow(
                            meal, eaten = false,
                            onClick = { tapPlanned(meal, today, onLogPlanned, onOpenMeal) },
                            onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
                        )
                    }
                }
            }
        }
        item(key = "activity") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Activity", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { planningActivity = true }) {
                            Icon(if (activity?.plan == null) Icons.Default.Add else Icons.Default.Edit, contentDescription = "Plan activity")
                        }
                    }
                    activity?.plan?.let { Text("Planned: $it") }
                    activity?.measured?.text()?.let { Text(it) }
                }
            }
        }
    }
    if (planningActivity) {
        ActivityDialog(date, today, activity?.plan, onSave = { repository.planActivity(date, it) }, onDismiss = { planningActivity = false })
    }
}

internal fun Eaten.missing(): String? = when (mealsWithoutKcal) {
    0 -> null
    1 -> "Plus 1 meal without calories"
    else -> "Plus $mealsWithoutKcal meals without calories"
}
