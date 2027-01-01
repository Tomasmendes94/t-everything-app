package io.github.tomasmendes94.everything.feature.diet.ui

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.DayBars
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.monday
import io.github.tomasmendes94.everything.feature.diet.domain.usualBurned
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

/** The planner. On a tablet a grid with a row per day; on a phone, where that does not fit, everything of a day under each other. */
@Composable
internal fun WeekTab(
    repository: DietRepository,
    booked: List<PlannedClass>,
    dayInWeek: LocalDate,
    today: LocalDate,
    onStep: (Long) -> Unit,
    onThisWeek: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onFindClass: (LocalDate) -> Unit,
    onLogPlanned: (Meal) -> Unit,
    say: (String) -> Unit,
) {
    val monday = dayInWeek.monday()
    val week = Days(monday, monday.plusDays(6))
    val plannedOrNull = collected(week) { repository.planned(week) }
    val mealsOrNull = collected(week) { repository.eaten(week) }
    val planned = plannedOrNull.orEmpty()
    val meals = mealsOrNull.orEmpty()
    val eaten = meals.associateBy { it.id }
    val activities = collected(week) { repository.activity(week) }.orEmpty()
    fun activityOn(date: LocalDate): String? {
        val bookedNow = booked.filter { it.date == date }
        return (bookedNow.map { "${it.plan} (booked)" } + listOfNotNull(activities[date]?.planBeside(bookedNow))).joinToString("; ").ifEmpty { null }
    }
    val usual = collected(today) { repository.overview(today, 7) }?.days?.let(::usualBurned)
    var planningActivity by remember { mutableStateOf<LocalDate?>(null) }
    val scope = rememberCoroutineScope()
    val days = (0L..6L).map(monday::plusDays)
    val totals = days.map { date -> meals.filter { it.date == date }.takeIf { it.isNotEmpty() }?.let(Eaten::of)?.kcal }
    val label = when (monday) {
        today.monday() -> "This week"
        today.monday().plusWeeks(1) -> "Next week"
        today.monday().minusWeeks(1) -> "Last week"
        else -> period(monday, week.to)
    }

    // In the table of a tablet a cell is too narrow for anything beside the name.
    val plan: @Composable (Meal, Boolean) -> Unit = { meal, narrow ->
        val log = eaten[meal.id]
        val open = { onOpenMeal(if (log != null) MealRef(log, planned = false) else MealRef(meal, planned = true)) }
        val onLog = { onLogPlanned(meal) }.takeIf { log == null && meal.date <= today }
        if (narrow) NarrowMeal(log ?: meal, eaten = log != null, open, onLog) else MealRow(log ?: meal, eaten = log != null, open, onLog, inWeek = true)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = maxWidth >= 700.dp
        LazyColumn(contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 24.dp)) {
            item(key = "week") {
                Column(Modifier.padding(bottom = 12.dp)) {
                    Stepper(label, previous = "Week before", next = "Week after", onStep = onStep, back = "Back to this week", onReset = onThisWeek.takeIf { monday != today.monday() })
                    if (totals.any { it != null }) {
                        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Quiet("Eaten, kcal a day")
                            usual?.let { Quiet("Usual burn ${it.text()}") }
                        }
                        DayBars(
                            totals, days.map { "${it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())}\n${it.dayOfMonth}" }, days.indexOf(today).takeIf { it >= 0 }, Tone.Good,
                            describe = { "${days[it].short()}, ${totals[it]?.let(::kcalText) ?: "nothing logged"}" }, onSelect = { onOpenDay(days[it]) },
                        )
                    }
                    SecondButton(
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
                        Modifier.padding(top = 10.dp),
                    ) { Text("Copy the week before") }
                }
            }
            if (grid) {
                item(key = "header") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Text("", Modifier.width(DAY_WIDTH))
                        (Slot.entries.map { it.title } + "Activity").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall) }
                    }
                }
                itemsIndexed(days, key = { _, date -> date.toString() }) { index, date ->
                    Rule()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.width(DAY_WIDTH).then(if (date <= today) Modifier.clickable { onOpenDay(date) } else Modifier).heightIn(min = 48.dp).padding(vertical = 4.dp)) {
                            DayName(date, monday, today)
                            // The plan leaves out what you ate without planning it, so the day's total goes with it.
                            totals[index]?.let { Quiet(kcalText(it)) }
                        }
                        Slot.entries.forEach { slot ->
                            Column(Modifier.weight(1f)) {
                                planned.filter { it.date == date && it.slot == slot }.forEach { plan(it, true) }
                                // There is nothing left to plan for a day that is over. What you ate goes in the day itself.
                                if (date >= today) IconAction(TIcons.Add, "Plan ${slot.title}, ${date.short()}", { onOpenMeal(MealRef(planned = true, date, slot)) }, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            val activity = activityOn(date)
                            if (activity != null) Text(activity, Modifier.fillMaxWidth().clickable { planningActivity = date }.heightIn(min = 48.dp).padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
                            else if (date >= today) LinkButton("Plan", onClick = { planningActivity = date }, Modifier.semantics { contentDescription = "Plan activity, ${date.short()}" }, goes = false)
                        }
                    }
                }
            } else {
                itemsIndexed(days, key = { _, date -> date.toString() }) { index, date ->
                    val plans = planned.filter { it.date == date }.sortedBy { it.slot }
                    val activity = activityOn(date)
                    val total = totals[index]
                    val short = plans.isEmpty() && activity == null
                    Rule()
                    Row(
                        Modifier.fillMaxWidth().then(if (date <= today) Modifier.clickable { onOpenDay(date) } else Modifier).heightIn(min = 56.dp).padding(vertical = 4.dp),
                        Arrangement.spacedBy(12.dp), if (short) Alignment.CenterVertically else Alignment.Top,
                    ) {
                        Column(Modifier.width(84.dp).padding(vertical = 4.dp)) { DayName(date, monday, today) }
                        Column(Modifier.weight(1f)) {
                            if (!short) total?.let { Text("${kcalText(it)} eaten", Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium) }
                            else if (total != null) Quiet("Eaten")
                            else if (plannedOrNull != null && mealsOrNull != null) Quiet(if (date < today) "Nothing logged" else "Nothing planned yet")
                            plans.forEach { plan(it, false) }
                            activity?.let {
                                Row(Modifier.fillMaxWidth().clickable { planningActivity = date }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Quiet("Activity: $it") }
                            }
                        }
                        if (short && total != null) Text(kcalText(total), style = MaterialTheme.typography.titleSmall)
                        if (date >= today) PlanMenu(date, inWords = short && total == null, onMeal = { onOpenMeal(MealRef(planned = true, date, it)) }, onActivity = { planningActivity = date })
                    }
                }
            }
        }
    }
    planningActivity?.let { date ->
        ActivityDialog(date, today, activities[date]?.plan, onSave = { repository.planActivity(date, it) }, onFindClass, onDismiss = { planningActivity = null })
    }
}

private val DAY_WIDTH = 88.dp

/** What you can plan for a day: one of its meals, or the activity. */
@Composable
private fun PlanMenu(date: LocalDate, inWords: Boolean, onMeal: (Slot) -> Unit, onActivity: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = "Plan for ${date.short()}"
    Box {
        if (inWords) LinkButton("Plan", onClick = { open = true }, Modifier.semantics { contentDescription = description }, goes = false)
        else IconAction(TIcons.Add, description, { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            Slot.entries.forEach { slot -> DropdownMenuItem(text = { Text(slot.title) }, onClick = { open = false; onMeal(slot) }) }
            DropdownMenuItem(text = { Text("Activity") }, onClick = { open = false; onActivity() })
        }
    }
}

@Composable
private fun NarrowMeal(meal: Meal, eaten: Boolean, onClick: () -> Unit, onLog: (() -> Unit)?) = Column {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp)) {
        Text(meal.name, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Quiet("${if (eaten) "Eaten" else "Planned"} · ${meal.kcalText()}")
    }
    if (onLog != null) LinkButton("Log", onLog, Modifier.semantics { contentDescription = "Log ${meal.name}" }, goes = false)
}

@Composable
private fun DayName(date: LocalDate, monday: LocalDate, today: LocalDate) {
    Text(date.inList(monday), style = MaterialTheme.typography.titleSmall, color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    if (date == today) Quiet("Today")
}
