package io.github.tomasmendes94.everything.feature.alerts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun AlertsScreen(repository: AlertRepository, onBack: () -> Unit) {
    val alerts by repository.alerts.collectAsStateWithLifecycle()
    // What was new when you opened the list stays marked until you leave it.
    var new by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            repository.alerts.collect { all ->
                val unseen = all.orEmpty().filterNot { it.seen }
                if (unseen.isNotEmpty()) new = new + unseen.map { it.id }
                repository.markSeen(unseen)
            }
        }
    }
    val unseen = alerts.orEmpty().count { it.id in new }
    TScreen("Alerts", onBack, subtitle = if (unseen == 0) "Last 30 days" else "Last 30 days · $unseen new", scene = Scene.ALERTS) {
        val all = alerts ?: return@TScreen
        BoxWithConstraints {
            val side = maxOf(GUTTER, (maxWidth - FORM_WIDTH) / 2)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 24.dp)) {
                if (all.isEmpty()) item {
                    Text(
                        "No alerts yet. An agent sends one with the tool send_alert.",
                        Modifier.padding(vertical = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                all.groupBy { it.sent.atZone(ZoneId.systemDefault()).toLocalDate() }.entries.forEachIndexed { index, (day, sent) ->
                    item(key = day.toString()) { DayHeader(day, line = index > 0) }
                    items(sent, key = { it.id }) { AlertRow(it, new = it.id in new) }
                }
            }
        }
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE, d MMM")

@Composable
private fun DayHeader(day: LocalDate, line: Boolean) = Column {
    if (line) Rule()
    val today = LocalDate.now()
    val name = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> null
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(name ?: day.format(DAY), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (name != null) Text(day.format(DAY), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlertRow(alert: Alert, new: Boolean) = Column {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = if (new) MaterialTheme.colorScheme.onSurface else muted
    Rule()
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.padding(top = 5.dp).size(10.dp).then(if (new) Modifier.semantics { contentDescription = "New" } else Modifier)) {
            if (new) drawCircle(Palette.Stop, 4.5.dp.toPx())
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    listOfNotNull(alert.source, DateUtils.formatDateTime(context, alert.sent.toEpochMilli(), DateUtils.FORMAT_SHOW_TIME)).joinToString(" · "),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted,
                )
                if (new && alert.priority >= Priority.HIGH) Tag(alert.priority.word, alert.priority.tone)
                else Text(alert.priority.word, style = MaterialTheme.typography.bodySmall, color = muted)
            }
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(8.dp)) {
                TIcon(alert.priority.icon, null, Modifier.padding(top = 1.dp).size(20.dp), tint = alert.priority.tone.ink)
                Text(alert.title, style = MaterialTheme.typography.titleMedium.let { if (new) it else it.copy(fontWeight = FontWeight.Medium) }, color = ink)
            }
            if (alert.text.isNotEmpty()) Text(alert.text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = ink)
            alert.link?.let { link ->
                TextButton(onClick = { open(context, link) }, contentPadding = PaddingValues(0.dp)) {
                    Text("Open ${link.toUri().host ?: "link"}", Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TIcon(TIcons.OpenOut, null, Modifier.padding(start = 6.dp).size(18.dp))
                }
            }
        }
    }
}

private val Priority.word get() = name.lowercase().replaceFirstChar(Char::uppercase)

@get:DrawableRes
private val Priority.icon get() = when (this) {
    Priority.ALARM -> TIcons.Alarm
    Priority.HIGH -> TIcons.Warning
    else -> TIcons.Bell
}

private val Priority.tone get() = when (this) {
    Priority.ALARM -> Tone.Bad
    Priority.HIGH -> Tone.Warn
    Priority.NORMAL -> Tone.Good
    Priority.LOW -> Tone.Plain
}

/** At the top of Today, as long as you have not opened them. */
@Composable
fun NewAlerts(repository: AlertRepository, most: Int, from: Priority = Priority.LOW, onOpen: () -> Unit) {
    val alerts by repository.alerts.collectAsStateWithLifecycle()
    val new = alerts.orEmpty().filter { !it.seen && it.priority >= from }.sortedByDescending { it.priority }
    if (new.isEmpty()) return
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        new.take(most).forEach { alert ->
            Note(if (alert.priority >= Priority.HIGH) alert.priority.tone else Tone.Navy, Modifier.clickable(onClick = onOpen)) {
                Text(details(alert), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TIcon(alert.priority.icon, if (alert.priority >= Priority.HIGH) alert.priority.word else null, Modifier.size(22.dp), tint = alert.priority.tone.ink)
                    Text(alert.title, style = MaterialTheme.typography.titleMedium)
                }
                if (alert.text.isNotEmpty()) Text(alert.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (new.size > most) LinkButton("${new.size - most} more", onOpen)
    }
}

/** The way to the list when there is nothing new. */
@Composable
fun LastAlert(repository: AlertRepository, onOpen: () -> Unit) {
    val alerts by repository.alerts.collectAsStateWithLifecycle()
    SectionHeader("Alerts", "All alerts", onAction = onOpen)
    val last = alerts?.firstOrNull()
    if (last == null) {
        Text(if (alerts == null) "Loading…" else "None in the last 30 days", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        TRow(onOpen, line = false) {
            TIcon(last.priority.icon, null)
            TwoLines(last.title, details(last))
            Go()
        }
    }
}

@Composable
internal fun alertsLine(repository: AlertRepository): Line? {
    val alerts = repository.alerts.collectAsStateWithLifecycle().value ?: return null
    val new = alerts.filterNot { it.seen }
    return when {
        new.size == 1 -> Line("New: ${new[0].title}", isNeeded = true)
        new.isNotEmpty() -> Line("${new.size} new alerts", isNeeded = true)
        else -> Line(alerts.firstOrNull()?.let { "Last: ${it.title} · ${ago(it.sent)}" } ?: "None in the last 30 days")
    }
}

private fun details(alert: Alert) = listOfNotNull(alert.source, ago(alert.sent)).joinToString(" · ")

private fun ago(sent: Instant): String {
    val now = System.currentTimeMillis()
    if (now - sent.toEpochMilli() < DateUtils.MINUTE_IN_MILLIS) return "just now"
    return DateUtils.getRelativeTimeSpanString(sent.toEpochMilli(), now, DateUtils.MINUTE_IN_MILLIS).toString()
}

private fun open(context: Context, link: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
    } catch (_: ActivityNotFoundException) {
        // No browser on this device.
    }
}
