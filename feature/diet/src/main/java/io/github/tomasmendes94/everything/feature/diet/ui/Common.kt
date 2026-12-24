package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import kotlinx.coroutines.flow.Flow
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d MMM")

internal fun LocalDate.short(): String = format(SHORT_DAY)

internal fun LocalDate.relative(today: LocalDate): String = when (this) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    today.plusDays(1) -> "Tomorrow"
    else -> short()
}

internal fun number(value: Int): String = NumberFormat.getIntegerInstance().format(value)

internal fun kcalText(kcal: Int?): String = kcal?.let { "${number(it)} kcal" } ?: "No calories yet"

internal fun rangeText(range: IntRange): String = "Between ${number(range.first)} and ${number(range.last)} kcal"

/** Collects a flow that depends on [key]. For a moment after [key] changes, it still gives the old value. */
@Composable
internal fun <T> collected(key: Any?, flow: () -> Flow<T?>): T? {
    val value by remember(key) { flow() }.collectAsStateWithLifecycle(null)
    return value
}

/** T may have been open since yesterday. */
@Composable
internal fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    return today
}

/** "< Today >". With [onReset], a tap on the label goes [back] to where you started. */
@Composable
internal fun Stepper(label: String, previous: String, next: String, onStep: (Long) -> Unit, back: String = "", onReset: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onStep(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = previous) }
        Column(
            Modifier.weight(1f).then(if (onReset != null) Modifier.clickable(onClick = onReset) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (onReset != null) Text(back, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = { onStep(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = next) }
    }
}

/** One meal in a list. A meal that is only planned gets a separate button to change it, because a tap logs it. */
@Composable
internal fun MealRow(meal: Meal, eaten: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (eaten) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Eaten", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(meal.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    "Planned".takeIf { !eaten },
                    kcalText(meal.kcal),
                    meal.range?.let { "${number(it.first)}–${number(it.last)}" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Change ${meal.name}", Modifier.size(20.dp)) }
        }
    }
}
