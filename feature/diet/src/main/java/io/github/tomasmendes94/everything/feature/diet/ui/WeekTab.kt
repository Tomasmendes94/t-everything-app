package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import io.github.tomasmendes94.everything.feature.diet.domain.monday
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The planner. On a tablet a grid with a row per day; on a phone, where that does not fit, a card per day. */
@Composable
internal fun WeekTab(
    repository: DietRepository,
    dayInWeek: LocalDate,
    today: LocalDate,
    onStep: (Long) -> Unit,
    onThisWeek: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onLogPlanned: (Meal) -> Unit,
    say: (String) -> Unit,
) {
    val monday = dayInWeek.monday()
    val week = Days(monday, monday.plusDays(6))
    val planned = collected(week) { repository.planned(week) }.orEmpty()
    val meals = collected(week) { repository.eaten(week) }.orEmpty()
    val eaten = meals.associateBy { it.id }
    val activities = collected(week) { repository.activity(week) }.orEmpty()
    var planningActivity by remember { mutableStateOf<LocalDate?>(null) }
    val scope = rememberCoroutineScope()
    val days = (0L..6L).map(monday::plusDays)
    val label = when (monday) {
        today.monday() -> "This week"
        today.monday().plusWeeks(1) -> "Next week"
        today.monday().minusWeeks(1) -> "Last week"
        else -> "${monday.short()} – ${week.to.short()}"
    }

    val cell: @Composable (LocalDate, Slot) -> Unit = { date, slot ->
        planned.filter { it.date == date && it.slot == slot }.forEach { meal ->
            val log = eaten[meal.id]
            if (log != null) {
                MealRow(log, eaten = true, onClick = { onOpenMeal(MealRef(log, planned = false)) })
            } else {
                MealRow(
                    meal, eaten = false,
                    onClick = { tapPlanned(meal, today, onLogPlanned, onOpenMeal) },
                    onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
                )
            }
        }
    }
    val dayName: @Composable (LocalDate, Modifier) -> Unit = { date, modifier ->
        // The plan leaves out what you ate without planning it, so the day's total goes with it.
        val kcal = meals.filter { it.date == date }.takeIf { it.isNotEmpty() }?.let(Eaten::of)?.kcal
        DayName(date, today, kcal, if (date <= today) modifier.clickable { onOpenDay(date) } else modifier)
    }
    val addButton: @Composable (LocalDate, Slot) -> Unit = { date, slot ->
        // There is nothing left to plan for a day that is over. What you ate goes in the day itself.
        if (date >= today) IconButton(onClick = { onOpenMeal(MealRef(planned = true, date, slot)) }) {
            Icon(
                Icons.Default.Add, contentDescription = "Plan ${slot.title}, ${date.short()}",
                Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = maxWidth >= 700.dp
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(if (grid) 0.dp else 8.dp)) {
            item(key = "week") {
                Column(Modifier.padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Stepper(label, previous = "Week before", next = "Week after", onStep = onStep, back = "Back to this week", onReset = onThisWeek.takeIf { monday != today.monday() })
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                say(
                                    when (val copied = repository.copyWeekBefore(monday)) {
                                        0 -> "Nothing to copy from the week before"
                                        1 -> "1 item copied"
                                        else -> "$copied items copied"
                                    },
                                )
                            }
                        },
                    ) { Text("Copy the week before") }
                }
            }
            if (grid) {
                item(key = "header") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text("", Modifier.width(DAY_WIDTH))
                        (Slot.entries.map { it.title } + "Activity").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall) }
                    }
                }
                items(days, key = { it.toString() }) { date ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        dayName(date, Modifier.width(DAY_WIDTH - 4.dp).padding(vertical = 12.dp))
                        Slot.entries.forEach { slot ->
                            Column(Modifier.weight(1f)) {
                                cell(date, slot)
                                addButton(date, slot)
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            val plan = activities[date]?.plan
                            if (plan != null || date >= today) TextButton(onClick = { planningActivity = date }) { Text(plan ?: "Plan", maxLines = 2) }
                        }
                    }
                }
            } else {
                items(days, key = { it.toString() }) { date ->
                    Card(Modifier.fillMaxWidth()) {
                        val slots = planned.filter { it.date == date }.map { it.slot }.distinct()
                        Column(Modifier.padding(start = 16.dp, end = 4.dp, bottom = if (slots.isEmpty()) 0.dp else 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                dayName(date, Modifier.weight(1f).heightIn(min = 48.dp))
                                if (activities[date]?.plan == null && date >= today) TextButton(onClick = { planningActivity = date }) { Text("Activity") }
                                // The first meal of the day without a plan; you can change it on the next screen.
                                addButton(date, Slot.entries.firstOrNull { it !in slots } ?: Slot.SNACK)
                            }
                            slots.forEach { slot ->
                                Text(slot.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                cell(date, slot)
                            }
                            activities[date]?.plan?.let { plan ->
                                Text(plan, Modifier.fillMaxWidth().clickable { planningActivity = date }.padding(vertical = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    planningActivity?.let { date ->
        ActivityDialog(date, today, activities[date]?.plan, onSave = { repository.planActivity(date, it) }, onDismiss = { planningActivity = null })
    }
}

private val DAY_WIDTH = 92.dp

@Composable
private fun DayName(date: LocalDate, today: LocalDate, kcal: Int?, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.Center) {
    Text(
        if (date == today) "Today" else date.short(),
        style = MaterialTheme.typography.titleSmall,
        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
    if (kcal != null) Text(kcalText(kcal), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
