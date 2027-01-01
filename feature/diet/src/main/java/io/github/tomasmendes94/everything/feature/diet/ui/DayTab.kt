package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.ShareBar
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.Burned
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.usualBurned
import java.time.LocalDate

/** Everything you ate on one day, and what you planned for it and did not log yet. */
@Composable
internal fun DayTab(
    repository: DietRepository,
    booked: List<PlannedClass>,
    date: LocalDate,
    today: LocalDate,
    onStep: (Long) -> Unit,
    onToday: () -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onFindClass: (LocalDate) -> Unit,
    onLogPlanned: (Meal) -> Unit,
) {
    val eaten = collected(date) { repository.eaten(Days(date, date)) }?.filter { it.date == date }
    val activities = collected(date) { repository.activity(Days(date, date)) }
    val activity = activities?.get(date)
    var planningActivity by remember { mutableStateOf(false) }
    val planned = collected(date) { repository.planned(Days(date, date)) }?.filter { it.date == date }
    val open = planned.orEmpty().filter { plan -> eaten.orEmpty().none { it.id == plan.id } }
    val usual = collected(today) { repository.overview(today, 7) }?.days?.let(::usualBurned)

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "day", span = StaggeredGridItemSpan.FullLine) {
            Column(Modifier.padding(bottom = 10.dp)) {
                Stepper(date.relative(today), previous = "Day before", next = "Day after", onStep = onStep, back = "Back to today", onReset = onToday.takeIf { date != today })
                Total(eaten, open, usual)
            }
        }
        items(Slot.entries, key = { it.name }) { slot ->
            val meals = eaten.orEmpty().filter { it.slot == slot }
            val plans = open.filter { it.slot == slot }
            Column(Modifier.padding(bottom = 4.dp)) {
                Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    FlowRow(Modifier.weight(1f), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(slot.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        val kcal = meals.mapNotNull { it.kcal }
                        val later = plans.mapNotNull { it.kcal }
                        if (kcal.isNotEmpty()) Text(kcalText(kcal.sum()), style = MaterialTheme.typography.titleSmall)
                        else if (later.isNotEmpty()) Quiet("${number(later.sum())} planned")
                        else if (eaten != null) Quiet("–")
                    }
                    LinkButton(
                        "Add", onClick = { onOpenMeal(MealRef(planned = date > today, date, slot)) },
                        Modifier.semantics { contentDescription = "Add to ${slot.title}" }, goes = false, icon = TIcons.Add,
                    )
                }
                meals.forEach { MealRow(it, eaten = true, onClick = { onOpenMeal(MealRef(it, planned = false)) }) }
                plans.forEach {
                    MealRow(it, eaten = false, onClick = { onOpenMeal(MealRef(it, planned = true)) }, onLog = { onLogPlanned(it) }.takeIf { date <= today })
                }
            }
        }
        item(key = "activity") {
            val bookedNow = booked.filter { it.date == date }
            val plan = activity?.planBeside(bookedNow)
            Column {
                Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text("Activity", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    if (date >= today) LinkButton("Find a class", onClick = { onFindClass(date) })
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        bookedNow.forEach {
                            Text(it.plan, style = MaterialTheme.typography.bodyLarge)
                            Quiet(listOfNotNull("Booked", it.cancelText().takeIf { date >= today }).joinToString(" · "))
                        }
                        if (plan != null || bookedNow.isEmpty()) Text(plan ?: if (activities == null) "…" else "Nothing planned", style = MaterialTheme.typography.bodyLarge)
                        listOfNotNull("Planned".takeIf { plan != null }, activity?.measured?.text(soFar = date == today)).joinToString(" · ").ifEmpty { null }?.let { Quiet(it) }
                        activity?.sport?.takeIf { plan != null && date >= today && !it.gone }?.cancelText()?.let { Quiet(it) }
                    }
                    IconAction(if (plan == null) TIcons.Add else TIcons.Edit, "Plan activity", { planningActivity = true })
                }
                if (plan != null && activity?.sport?.gone == true && date >= today) GoneNote()
            }
        }
    }
    if (planningActivity) {
        ActivityDialog(date, today, activity?.plan, onSave = { repository.planActivity(date, it) }, onFindClass, onDismiss = { planningActivity = false })
    }
}

/** What you ate so far, against what you burn on a usual day, and which meals it came from. */
@Composable
private fun Total(eaten: List<Meal>?, open: List<Meal>, usual: Burned?) {
    val total = eaten?.let(Eaten::of)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Figure(total?.let { number(it.kcal) } ?: "…", "kcal")
        if (total != null && usual != null && usual.kcal > 0) Column(horizontalAlignment = Alignment.End) {
            val percent = total.kcal * 100 / usual.kcal
            Quiet("of ${usual.text()} usual")
            Tag("$percent% eaten", if (percent > 100) Tone.Warn else Tone.Good)
        }
    }
    listOfNotNull(total?.range?.let(::rangeText), total?.missing()).forEach { Quiet(it) }
    if (total == null) return
    val parts = Slot.entries.map { slot -> slot to eaten.filter { it.slot == slot }.sumOf { it.kcal ?: 0 } }.filter { it.second > 0 }
    val planned = open.sumOf { it.kcal ?: 0 }
    val rest = maxOf(planned, (usual?.kcal ?: 0) - total.kcal)
    if (parts.isEmpty() && planned == 0) return
    ShareBar(parts.map { (slot, kcal) -> kcal to slot.tone } + (rest to Rest), Modifier.padding(top = 8.dp, bottom = 5.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        parts.forEach { (slot, kcal) -> Legend("${slot.title} ${number(kcal)}", slot.tone) }
        if (planned > 0) Legend("Planned ${number(planned)}", Rest)
    }
}

/** What you did not eat yet. */
private val Rest = Tone(Palette.Paper, Palette.Line, Palette.Muted)

@Composable
private fun Legend(text: String, tone: Tone) = Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).background(tone.strong, RoundedCornerShape(2.dp)))
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun Eaten.missing(): String? = when (mealsWithoutKcal) {
    0 -> null
    1 -> "Plus 1 meal without calories"
    else -> "Plus $mealsWithoutKcal meals without calories"
}
