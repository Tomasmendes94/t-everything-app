package io.github.tomasmendes94.everything.feature.diet.ui

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.Burned
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.Flow

private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d MMM")
private val WEEKDAY = DateTimeFormatter.ofPattern("EEE d")
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM")

internal fun LocalDate.short(): String = format(SHORT_DAY)

internal fun LocalDate.dayMonth(): String = format(DAY_MONTH)

/** For a row in a list of days. The month is only there when it is not the one of [start]. */
internal fun LocalDate.inList(start: LocalDate): String = format(if (month == start.month) WEEKDAY else SHORT_DAY)

/** "23–29 Dec", or "28 Dec – 3 Jan". */
internal fun period(from: LocalDate, to: LocalDate): String =
    if (from.month == to.month) "${from.dayOfMonth}–${to.dayMonth()}" else "${from.dayMonth()} – ${to.dayMonth()}"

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

/** "~" for a figure that no app measured. */
internal fun Burned.text() = (if (estimated) "~" else "") + number(kcal)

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

internal val Slot.tone: Tone get() = when (this) {
    Slot.BREAKFAST -> Tone.Navy
    Slot.LUNCH -> Tone.Good
    Slot.DINNER -> Tone.Action
    Slot.SNACK -> Tone.Plain
}

/** A big figure and its unit as one text, so that a large font can wrap it. */
@Composable
internal fun Figure(value: String, unit: String, style: TextStyle = MaterialTheme.typography.displayMedium, color: Color = LocalContentColor.current) {
    val small = MaterialTheme.typography.titleMedium.toSpanStyle().copy(color = if (color == LocalContentColor.current) MaterialTheme.colorScheme.onSurfaceVariant else color)
    Text(
        buildAnnotatedString {
            append("$value ")
            withStyle(small) { append(unit) }
        },
        style = style, color = color,
    )
}

/** Something about what is above or beside it. */
@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The name of a part of a screen, with a few words about it on the right. */
@Composable
internal fun NotedHeader(title: String, note: String) =
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.SpaceBetween, Arrangement.Center, Alignment.CenterVertically) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Quiet(note)
    }

/** The day or week you look at, and the buttons for the one before and after. With [onReset], a tap goes [back] to where you started. */
@Composable
internal fun Stepper(label: String, previous: String, next: String, onStep: (Long) -> Unit, back: String = "", onReset: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (onReset != null) Modifier.clickable(onClick = onReset) else Modifier)) {
            Text(label, style = MaterialTheme.typography.headlineSmall)
            if (onReset != null) Text(back, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        // The arrows line up with the content below them, not the room around them.
        IconAction(TIcons.Previous, previous, { onStep(-1) }, Modifier.offset(x = 10.dp), MaterialTheme.colorScheme.primary)
        IconAction(TIcons.Go, next, { onStep(1) }, Modifier.offset(x = 10.dp), MaterialTheme.colorScheme.primary)
    }
}

/** One meal, eaten or only planned. A tap opens it. [onLog] is for a planned meal whose day has come. */
@Composable
internal fun MealRow(meal: Meal, eaten: Boolean, onClick: () -> Unit, onLog: (() -> Unit)? = null, /** Among other meals of the day, so it says which one it is. */ inWeek: Boolean = false) =
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        val beside = eaten && !inWeek && meal.kcal != null
        val detail = listOfNotNull(
            if (inWeek) "${meal.slot.title}, ${if (eaten) "eaten" else "planned"}" else "Planned".takeIf { !eaten },
            meal.kcalText().takeIf { !beside },
            meal.range?.let { "${number(it.first)}–${number(it.last)}" },
        ).joinToString(" · ")
        Column(Modifier.weight(1f)) {
            Text(meal.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Quiet(detail)
        }
        if (beside) Text(kcalText(meal.kcal), style = MaterialTheme.typography.titleSmall)
        if (onLog != null) SecondButton(onLog, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Log ${meal.name}" }) { Text("Log") }
    }
