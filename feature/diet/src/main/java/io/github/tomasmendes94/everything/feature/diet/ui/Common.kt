package io.github.tomasmendes94.everything.feature.diet.ui

import android.provider.ContactsContract.CommonDataKinds.Event
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.RoundButton
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.diet.R
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.Flow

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

/** Its calories, or why there are none yet. */
internal fun Meal.kcalText(): String = when {
    kcal != null || ask == null -> kcalText(kcal)
    ask.failed -> "Could not estimate"
    else -> "Estimating…"
}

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

internal val Slot.icon: Int get() = when (this) {
    Slot.BREAKFAST -> R.drawable.ic_bakery_dining
    Slot.LUNCH -> R.drawable.ic_lunch_dining
    Slot.DINNER -> R.drawable.ic_dinner_dining
    Slot.SNACK -> R.drawable.ic_nutrition
}

internal val Slot.tone: Tone get() = when (this) {
    Slot.BREAKFAST -> Tone.Amber
    Slot.LUNCH -> Tone.Teal
    Slot.DINNER -> Tone.Indigo
    Slot.SNACK -> Tone.Pink
}

/** The day or week you look at, and the buttons for the one before and after. With [onReset], a tap goes [back] to where you started. */
@Composable
internal fun Stepper(label: String, previous: String, next: String, onStep: (Long) -> Unit, back: String = "", onReset: (() -> Unit)? = null) {
    val soft = MaterialTheme.colorScheme.surfaceContainer
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f).then(if (onReset != null) Modifier.clickable(onClick = onReset) else Modifier)) {
            Text(label, style = MaterialTheme.typography.headlineSmall)
            if (onReset != null) Text(back, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, previous, { onStep(-1) }, soft)
        RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, next, { onStep(1) }, soft)
    }
}

/** One meal in a group of rows. A meal that is only planned gets a separate button to change it, because a tap logs it. */
@Composable
internal fun MealRow(
    meal: Meal,
    eaten: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    /** Shows which meal of the day it is, where nothing else does. */
    badge: Boolean = false,
    /** For a narrow column: everything under the name. */
    compact: Boolean = false,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
) = GroupRow(shape, onClick, color = color) {
    if (badge) IconBadge(painterResource(meal.slot.icon), meal.slot.tone)
    val beside = eaten && !compact && meal.kcal != null
    TwoLines(
        meal.name,
        listOfNotNull(
            meal.slot.title.takeIf { badge },
            (if (badge) "planned" else "Planned").takeIf { !eaten } ?: "Eaten".takeIf { compact },
            meal.kcalText().takeIf { !beside },
            meal.range?.takeIf { !badge }?.let { "${number(it.first)}–${number(it.last)}" },
        ).joinToString(" · ").ifEmpty { null },
        maxLines = 2,
    )
    if (beside) Text(kcalText(meal.kcal), style = MaterialTheme.typography.titleMedium)
    if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Change ${meal.name}", Modifier.size(20.dp)) }
}
