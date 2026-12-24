package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.slotAt
import io.github.tomasmendes94.everything.feature.diet.domain.weightReminders
import kotlinx.coroutines.delay
import java.time.LocalTime

/** The card on the Today screen. What you do most is at the top, where the rest of the day does not move it. */
@Composable
internal fun TodayDiet(repository: DietRepository, lastChange: LastChange, onOpen: (HomeTab) -> Unit, onOpenMeal: (MealRef) -> Unit) {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }
    val planned = collected(today) { repository.planned(Days(today, today)) }.orEmpty().filter { plan -> eaten?.none { it.id == plan.id } == true }
    val activity = collected(today) { repository.activity(Days(today, today)) }?.get(today)
    val tip = collected(today) { repository.tips(today) }?.firstOrNull()?.takeIf { !it.dismissed && it.date > today.minusDays(7) }
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    var addingWeight by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val total = eaten?.let(Eaten::of)
        Text(total?.let { "${kcalText(it.kcal)} eaten" } ?: "Loading…", style = MaterialTheme.typography.titleLarge)
        listOfNotNull(total?.range?.let(::rangeText), total?.missing()).forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpenMeal(MealRef(planned = false, today, slotAt(LocalTime.now()))) }) { Text("Log a meal") }
            OutlinedButton(onClick = { onOpen(HomeTab.DAY) }) { Text("Open day") }
        }
        lastChange.change?.let { change ->
            LaunchedEffect(change) {
                delay(8_000)
                lastChange.forget(change)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(change.text, Modifier.weight(1f))
                TextButton(onClick = { change.undo(); lastChange.forget(change) }) { Text("Undo") }
            }
        }
        if (!eaten.isNullOrEmpty()) Column { eaten.forEach { EatenLine(it, onClick = { onOpenMeal(MealRef(it, planned = false)) }) } }
        planned.forEach { meal ->
            MealRow(
                meal, eaten = false,
                onClick = {
                    repository.saveEaten(meal.copy(added = System.currentTimeMillis()))
                    lastChange.set("${meal.name}: logged as eaten") { repository.deleteEaten(meal.id) }
                },
                onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
            )
        }
        // On the days of the reminder, until you did.
        val weightIsDue = weighing?.let { weightReminders(it.settings, it.weights, today, today, route = "").isNotEmpty() } == true
        val weight = weighing?.weights?.lastOrNull()
        if (weight != null || weightIsDue) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                weight?.let { "Weight: ${formatKg(it.kg)}, ${it.date.relative(today)}" } ?: "No weight yet",
                Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (weightIsDue) TextButton(onClick = { addingWeight = true }) { Text("Add weight") }
        }
        activity?.plan?.let { Text("Planned activity: $it") }
        activity?.measured?.text()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        tip?.let {
            HorizontalDivider()
            Text("Tip of the week", style = MaterialTheme.typography.labelLarge)
            Text(it.text)
            TextButton(onClick = { repository.dismissTip(it) }) { Text("Got it") }
        }
    }
    if (addingWeight) WeightDialog(weighing?.weights.orEmpty(), today, today, repository, onDismiss = { addingWeight = false })
}

/** "Lunch  Chicken with rice  690": enough to see what you logged. */
@Composable
private fun EatenLine(meal: Meal, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(meal.slot.title, Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(meal.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(meal.kcal?.let(::number) ?: "–")
    }
}
