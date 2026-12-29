package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.RoundButton
import io.github.tomasmendes94.everything.core.ui.ShareBar
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.R
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import java.time.LocalDate
import kotlinx.coroutines.flow.map

/** Everything you ate on one day, and what you planned for it and did not log yet. */
@Composable
internal fun DayTab(
    repository: DietRepository,
    date: LocalDate,
    today: LocalDate,
    onStep: (Long) -> Unit,
    onToday: () -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onFindClass: (LocalDate) -> Unit,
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
            Column(Modifier.padding(horizontal = 4.dp)) {
                Stepper(date.relative(today), previous = "Day before", next = "Day after", onStep = onStep, back = "Back to today", onReset = onToday.takeIf { date != today })
                val total = eaten?.let(Eaten::of)
                Text(total?.let { kcalText(it.kcal) } ?: "…", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.displayMedium)
                listOfNotNull(total?.range?.let(::rangeText), total?.missing()).forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (total != null && total.kcal > 0) {
                    ShareBar(Slot.entries.map { slot -> eaten.filter { it.slot == slot }.sumOf { it.kcal ?: 0 } to slot.tone }, Modifier.padding(top = 14.dp, bottom = 4.dp))
                }
            }
        }
        items(Slot.entries, key = { it.name }) { slot ->
            val meals = eaten.orEmpty().filter { it.slot == slot }
            val open = planned.orEmpty().filter { plan -> plan.slot == slot && eaten.orEmpty().none { it.id == plan.id } }
            DayTile(slot.title, slot.icon, slot.tone, Icons.Default.Add, "Add to ${slot.title}", onAction = { onOpenMeal(MealRef(planned = date > today, date, slot)) }) {
                val rows = meals.size + open.size
                val white = MaterialTheme.colorScheme.surface
                meals.forEachIndexed { index, meal ->
                    MealRow(meal, eaten = true, groupShape(index, rows), onClick = { onOpenMeal(MealRef(meal, planned = false)) }, color = white)
                }
                open.forEachIndexed { index, meal ->
                    MealRow(
                        meal, eaten = false, groupShape(meals.size + index, rows), color = white.copy(alpha = 0.6f),
                        onClick = { tapPlanned(meal, today, onLogPlanned, onOpenMeal) },
                        onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
                    )
                }
            }
        }
        item(key = "activity") {
            val plan = activity?.plan
            DayTile(
                "Activity", R.drawable.ic_directions_run, Tone.Violet, if (plan == null) Icons.Default.Add else Icons.Default.Edit, "Plan activity",
                onAction = { planningActivity = true },
            ) {
                listOfNotNull(plan?.let { "Planned: $it" }, activity?.sport?.takeIf { date >= today }?.let { if (it.gone) "It is no longer on the timetable." else it.cancelText() }, activity?.measured?.text()).forEach { Text(it, Modifier.padding(start = 4.dp, bottom = 4.dp)) }
            }
        }
    }
    if (planningActivity) {
        ActivityDialog(date, today, activity?.plan, onSave = { repository.planActivity(date, it) }, onFindClass, onDismiss = { planningActivity = false })
    }
}

internal fun Eaten.missing(): String? = when (mealsWithoutKcal) {
    0 -> null
    1 -> "Plus 1 meal without calories"
    else -> "Plus $mealsWithoutKcal meals without calories"
}

/** A meal of the day or the activity, with a button to add to it. */
@Composable
private fun DayTile(title: String, icon: Int, tone: Tone, action: ImageVector, actionName: String, onAction: () -> Unit, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(painterResource(icon), tone)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                RoundButton(action, actionName, onAction)
            }
            content()
        }
    }
}
