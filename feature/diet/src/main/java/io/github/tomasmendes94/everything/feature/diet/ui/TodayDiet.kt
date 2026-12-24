package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.slotAt
import java.time.LocalTime

/** The card on the Today screen. */
@Composable
internal fun TodayDiet(repository: DietRepository, onOpen: (HomeTab) -> Unit, onOpenMeal: (MealRef) -> Unit) {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }
    val planned = collected(today) { repository.planned(Days(today, today)) }.orEmpty().filter { plan -> eaten?.none { it.id == plan.id } == true }
    val activity = collected(today) { repository.activity(Days(today, today)) }?.get(today)
    val tip = collected(today) { repository.tips(today) }?.firstOrNull()?.takeIf { !it.dismissed && it.date > today.minusDays(7) }
    val weighing by repository.weighing.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val total = eaten?.let(Eaten::of)
        Text(total?.let { "${kcalText(it.kcal)} eaten" } ?: "Loading…", style = MaterialTheme.typography.titleLarge)
        val lines = listOfNotNull(total?.range?.let(::rangeText), total?.missing(), weighing?.weights?.lastOrNull()?.let { "Weight: ${formatKg(it.kg)}, ${it.date.relative(today)}" })
        lines.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        activity?.plan?.let { Text("Planned activity: $it") }
        activity?.measured?.text()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        planned.forEach { meal ->
            MealRow(
                meal, eaten = false,
                onClick = { repository.saveEaten(meal.copy(added = System.currentTimeMillis())) },
                onEdit = { onOpenMeal(MealRef(meal, planned = true)) },
            )
        }
        tip?.let {
            HorizontalDivider()
            Text("Tip of the week", style = MaterialTheme.typography.labelLarge)
            Text(it.text)
            TextButton(onClick = { repository.dismissTip(it) }) { Text("Got it") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpenMeal(MealRef(planned = false, today, slotAt(LocalTime.now()))) }) { Text("Log a meal") }
            OutlinedButton(onClick = { onOpen(HomeTab.DAY) }) { Text("Open") }
        }
    }
}
