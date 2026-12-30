package io.github.tomasmendes94.everything.feature.lisbon

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
fun LisbonScreen(repository: LisbonRepository, onBack: () -> Unit) {
    val all by repository.tips.collectAsStateWithLifecycle()
    val lastRun by repository.lastRun.collectAsStateWithLifecycle()
    val today = rememberToday()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var refusing by remember { mutableStateOf<Tip?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    TScreen(
        "Lisbon", Tint.Lisbon, onBack, subtitle = lastRun?.let(::updated), snackbar = snackbar,
        header = { SegmentedTabs(listOf("This week", "Plan ahead", "Saved"), tab, onSelect = { tab = it }) },
    ) {
        val tips = remember(all, today) { all?.sorted(today) } ?: return@TScreen
        val card: @Composable (Tip) -> Unit = { tip ->
            TipTile(
                tip, today,
                onInterested = { repository.say(tip, if (tip.opinion == Opinion.INTERESTED) null else Opinion.INTERESTED) },
                onNo = { refusing = tip },
            )
        }
        when (tab) {
            0 -> TipList("Nothing for the rest of this week. New tips come on Monday morning.", tips.thisWeek.isEmpty()) {
                tips.thisWeek.forEach { (day, some) ->
                    item(day.toString()) { SectionHeader(day.relative(today)) }
                    items(some, key = { it.id }) { card(it) }
                }
            }
            1 -> TipList("Nothing to book ahead now.", tips.later.isEmpty()) { items(tips.later, key = { it.id }) { card(it) } }
            else -> TipList("Tap Interested on a tip to keep it here.", tips.saved.isEmpty()) { items(tips.saved, key = { it.id }) { card(it) } }
        }
    }
    refusing?.let { tip ->
        WhyNot(tip, onDismiss = { refusing = null }) { reason ->
            refusing = null
            repository.say(tip, Opinion.NO, reason)
            scope.launch {
                val result = snackbar.showSnackbar("Hidden", actionLabel = "Undo", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) repository.say(tip, tip.opinion)
            }
        }
    }
}

@Composable
private fun TipList(nothing: String, empty: Boolean, content: LazyListScope.() -> Unit) {
    if (empty) {
        Text(nothing, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TipTile(tip: Tip, today: LocalDate, onInterested: () -> Unit, onNo: () -> Unit) = Tile(Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth()) {
    val context = LocalContext.current
    Text(tip.title, style = MaterialTheme.typography.titleMedium)
    Text(tip.whenAndWhere(today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tip.price?.let { if (it == "free") Tag("Free", Tone.Teal) else Tag(it, Tone.Indigo) }
        if (tip.big) Tag(tip.sale(today), Tone.Orange)
    }
    if (tip.summary.isNotEmpty()) Text(tip.summary, style = MaterialTheme.typography.bodyMedium)
    tip.howToGetIn?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { open(context, Intent(Intent.ACTION_VIEW, tip.link.toUri())) }, contentPadding = PaddingValues(0.dp)) { Text("Open page") }
        TextButton(onClick = { open(context, tip.forCalendar(today)) }, Modifier.padding(start = 12.dp), contentPadding = PaddingValues(0.dp)) { Text("Add to calendar") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(tip.opinion == Opinion.INTERESTED, onInterested, "Interested")
        ChoiceChip(false, onNo, "Not for me")
    }
}

private val REASONS = listOf("Not my thing", "Too far", "Too expensive", "I know it already")

/** Why is optional, but the next run learns more from it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhyNot(tip: Tip, onDismiss: () -> Unit, onHide: (String?) -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Not for you?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${tip.title} gets hidden. If you say why, the next tips take it into account.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    REASONS.forEach { ChoiceChip(reason == it, { reason = if (reason == it) null else it }, it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onHide(reason) }) { Text("Hide") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** On Today: the next [most] of this week. */
@Composable
fun TodayLisbon(repository: LisbonRepository, most: Int, onOpen: () -> Unit) {
    val all by repository.tips.collectAsStateWithLifecycle()
    val today = rememberToday()
    SectionHeader("Lisbon", "All tips", onOpen)
    val tips = remember(all, today) { all?.sorted(today) } ?: return
    val next = tips.next().take(most)
    if (next.isEmpty()) {
        Text("New tips come on Monday", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        next.forEachIndexed { index, tip ->
            GroupRow(groupShape(index, next.size), onOpen) { TwoLines(tip.title, tip.whenAndWhere(today)) }
        }
    }
}

@Composable
internal fun lisbonLine(repository: LisbonRepository): Line? {
    val all = repository.tips.collectAsStateWithLifecycle().value ?: return null
    val today = rememberToday()
    val tip = all.sorted(today).next().firstOrNull() ?: return Line("New tips come on Monday")
    // Something you marked, and today is the day.
    return Line("${tip.title} · ${tip.next(today)?.relative(today)}", isNeeded = tip.opinion == Opinion.INTERESTED && tip.next(today) == today)
}

/** This week, with what you marked first. */
private fun Tips.next(): List<Tip> = thisWeek.values.flatten().sortedBy { it.opinion == null }

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")
private val UPDATED = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")

private fun LocalDate.relative(today: LocalDate) = when (this) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> format(DAY)
}

internal fun Tip.whenAndWhere(today: LocalDate): String {
    val next = next(today) ?: days.last()
    val more = days.count { it > next }
    val day = next.relative(today) + when {
        more == 0 -> ""
        // Every day up to the last one.
        next.plusDays(more.toLong()) == days.last() -> " to ${days.last().format(DAY)}"
        else -> " and $more more ${if (more == 1) "day" else "days"}"
    }
    // The town, unless the name of the place has it already or it is the city itself.
    val town = area?.takeIf { !it.startsWith("Lisbo", ignoreCase = true) && place?.contains(it, ignoreCase = true) != true }
    return listOfNotNull(day, time?.toString(), place, town).joinToString(" · ")
}

internal fun Tip.sale(today: LocalDate): String = when {
    saleDay == null -> "Just announced"
    saleDay > today -> "On sale from ${saleDay.format(DAY)}"
    else -> "On sale now"
}

private fun updated(run: LastRun): String {
    val good = run.succeeded?.atZone(ZoneId.systemDefault())?.format(UPDATED)
    return when {
        run.failed -> if (good == null) "The last search failed" else "The last search failed. Updated $good"
        good == null -> "The first tips come on Monday"
        else -> "Updated $good"
    }
}

private fun Tip.forCalendar(today: LocalDate) = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
    val day = next(today) ?: days.last()
    val start = day.atTime(time ?: LocalTime.MIDNIGHT)
    // An event for the whole day is counted in UTC.
    val zone = if (time == null) ZoneOffset.UTC else ZoneId.of("Europe/Lisbon")
    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.atZone(zone).toInstant().toEpochMilli())
    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (if (time == null) start.plusDays(1) else start.plusHours(2)).atZone(zone).toInstant().toEpochMilli())
    putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, time == null)
    putExtra(CalendarContract.Events.TITLE, title)
    putExtra(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(place, area).joinToString(", "))
    putExtra(CalendarContract.Events.DESCRIPTION, link)
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser or calendar on this device.
    }
}

/** T may have been open since yesterday. */
@Composable
private fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    return today
}
