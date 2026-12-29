package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.Ring
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.StatPill
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.R
import io.github.tomasmendes94.everything.feature.diet.Routes
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.domain.Burned
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.slotAt
import io.github.tomasmendes94.everything.feature.diet.domain.usualBurned
import io.github.tomasmendes94.everything.feature.diet.domain.weightReminders
import java.time.LocalTime
import kotlinx.coroutines.delay

/** The top of the Today screen. What you do most is here, where the rest of the day does not move it. */
@Composable
internal fun TodayFigures(
    repository: DietRepository, lastChange: LastChange, burned: Boolean, steps: Boolean, weight: Boolean,
    onOpen: (HomeTab) -> Unit, onOpenMeal: (MealRef) -> Unit,
) {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }?.let(Eaten::of)
    val days = collected(today) { repository.overview(today, 7) }?.days
    val usual = days?.let(::usualBurned)
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    var addingWeight by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            EatenRing(eaten, usual, onClick = { onOpen(HomeTab.DAY) })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (burned) StatPill(
                    painterResource(R.drawable.ic_local_fire_department), "Usually burned", usual?.text() ?: "–", Tone.Amber,
                    onClick = { onOpen(HomeTab.BALANCE) },
                )
                if (steps) StatPill(
                    painterResource(R.drawable.ic_steps), "Steps", days?.last()?.measured?.steps?.let(::number) ?: "–", Tone.Teal,
                    onClick = { onOpen(HomeTab.BALANCE) },
                )
                // On the days of the reminder, until you did.
                val isDue = weighing?.let { weightReminders(it.settings, it.weights, today, today, route = "").isNotEmpty() } == true
                val last = weighing?.weights?.lastOrNull()
                if (weight) StatPill(
                    painterResource(R.drawable.ic_monitor_weight), last?.let { (if (isDue) formatKg(it.kg) else "Weight") + ", ${it.date.relative(today).lowercaseFirst()}" } ?: "Weight",
                    if (isDue) "Add weight" else last?.let { formatKg(it.kg) } ?: "–", Tone.Violet,
                    onClick = { if (isDue) addingWeight = true else onOpen(HomeTab.WEIGHT) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpenMeal(MealRef(planned = false, today, slotAt(LocalTime.now()))) }, Modifier.weight(1.4f).height(54.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, Modifier.padding(end = 6.dp).size(20.dp))
                Text("Log a meal", style = MaterialTheme.typography.titleMedium)
            }
            FilledTonalButton(onClick = { onOpen(HomeTab.DAY) }, Modifier.weight(1f).height(54.dp)) { Text("Open day", style = MaterialTheme.typography.titleMedium) }
        }
        lastChange.change?.let { change ->
            LaunchedEffect(change) {
                delay(8_000)
                lastChange.forget(change)
            }
            GroupRow(CircleShape, onClick = null, color = MaterialTheme.colorScheme.surface) {
                Text(change.text, Modifier.weight(1f).padding(start = 6.dp))
                TextButton(onClick = { change.undo(); lastChange.forget(change) }) { Text("Undo") }
            }
        }
    }
    if (addingWeight) WeightDialog(weighing?.weights.orEmpty(), today, today, repository, onDismiss = { addingWeight = false })
}

/** What you ate, against what you burn on a usual day. */
@Composable
private fun EatenRing(eaten: Eaten?, usual: Burned?, onClick: () -> Unit) {
    val kcal = eaten?.let { number(it.kcal) } ?: "…"
    val said = "$kcal kcal eaten" + usual?.let { ", of ${it.text()} you burn on a usual day" }.orEmpty()
    Ring(
        progress = if (eaten != null && usual != null) eaten.kcal.toFloat() / usual.kcal else 0f, Tone.Orange, size = 172.dp,
        Modifier.clip(CircleShape).clickable(onClick = onClick).clearAndSetSemantics { contentDescription = said },
    ) {
        Text("Eaten", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(kcal, style = MaterialTheme.typography.headlineLarge)
        Text(if (usual == null) "kcal" else "of ${usual.text()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "~" for a figure that no app measured, as on the balance. */
private fun Burned.text() = (if (estimated) "~" else "") + number(kcal)

private fun String.lowercaseFirst() = if (this == "Today" || this == "Yesterday") lowercase() else this

/** The rest of the day: what you logged, what you planned and the tip. */
@Composable
internal fun TodayMeals(repository: DietRepository, lastChange: LastChange, meals: Boolean, tips: Boolean, onOpenMeal: (MealRef) -> Unit) {
    val today = rememberToday()
    val tip = collected(today) { repository.tips(today) }?.firstOrNull()?.takeIf { tips && !it.dismissed && it.date > today.minusDays(7) }

    Column {
        if (meals) MealsOfToday(repository, lastChange, onOpenMeal)
        tip?.let {
            Tile(Modifier.fillMaxWidth().padding(top = 12.dp), color = Tone.Violet.soft.copy(alpha = 0.55f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.ic_lightbulb), contentDescription = null, Modifier.size(20.dp), tint = Tone.Violet.ink)
                    Text("Tip of the week", style = MaterialTheme.typography.titleSmall, color = Tone.Violet.ink)
                }
                Text(it.text)
                TextButton(onClick = { repository.dismissTip(it) }, contentPadding = PaddingValues(0.dp)) { Text("Got it") }
            }
        }
    }
}

@Composable
private fun MealsOfToday(repository: DietRepository, lastChange: LastChange, onOpenMeal: (MealRef) -> Unit) {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }
    val planned = collected(today) { repository.planned(Days(today, today)) }.orEmpty().filter { plan -> eaten?.none { it.id == plan.id } == true }
    val activity = collected(today) { repository.activity(Days(today, today)) }?.get(today)

    SectionHeader("Meals today")
    val total = eaten?.let(Eaten::of)
    listOfNotNull(total?.range?.let(::rangeText), total?.missing()).joinToString(". ").ifEmpty { null }?.let {
        Text(it, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (eaten?.isEmpty() == true && planned.isEmpty()) {
        Text("Nothing logged yet.", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val exercise = activity?.measured?.exerciseMinutes?.takeIf { it > 0 }?.let { "$it min exercise so far" }
    val rows = eaten.orEmpty().size + planned.size + (if (activity?.plan != null || exercise != null) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        eaten.orEmpty().forEachIndexed { index, meal ->
            MealRow(meal, eaten = true, groupShape(index, rows), onClick = { onOpenMeal(MealRef(meal, planned = false)) }, badge = true)
        }
        planned.forEachIndexed { index, meal ->
            MealRow(
                meal, eaten = false, groupShape(eaten.orEmpty().size + index, rows), badge = true,
                onClick = {
                    repository.saveEaten(meal.copy(added = System.currentTimeMillis()))
                    lastChange.set("${meal.name}: logged as eaten") { repository.deleteEaten(meal.id) }
                },
                onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
            )
        }
        if (activity?.plan != null || exercise != null) GroupRow(groupShape(rows - 1, rows), onClick = null) {
            IconBadge(painterResource(R.drawable.ic_directions_run), Tone.Teal)
            TwoLines(activity?.plan ?: "Exercise", listOfNotNull("Planned activity".takeIf { activity?.plan != null }, exercise).joinToString(" · "))
        }
    }
}

@Composable
internal fun healthLine(repository: DietRepository): Line? {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }?.let(Eaten::of) ?: return null
    val steps = collected(today) { repository.activity(Days(today, today)) }?.get(today)?.measured?.steps
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    if (weighing?.let { weightReminders(it.settings, it.weights, today, today, route = "").isNotEmpty() } == true) {
        return Line("Time to weigh yourself", isNeeded = true, Routes.ADD_WEIGHT)
    }
    return Line(listOfNotNull("${number(eaten.kcal)} kcal eaten", steps?.let { "${number(it)} steps" }).joinToString(" · "))
}
