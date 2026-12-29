package io.github.tomasmendes94.everything.feature.alerts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import java.time.Instant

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
    TScreen("Alerts", Tint.Alerts, onBack, subtitle = "From your agents, the last 30 days") {
        val all = alerts ?: return@TScreen
        if (all.isEmpty()) {
            Text("No alerts yet. An agent sends one with the tool send_alert.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(all, key = { it.id }) { AlertTile(it, new = it.id in new) }
        }
    }
}

@Composable
private fun AlertTile(alert: Alert, new: Boolean) = Tile(Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth()) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            details(alert), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (new) Tag("New", Tone.Indigo)
        when (alert.priority) {
            Priority.ALARM -> Tag("Alarm", Tone.Pink)
            Priority.HIGH -> Tag("High", Tone.Orange)
            else -> Unit
        }
    }
    Text(alert.title, style = MaterialTheme.typography.titleMedium)
    if (alert.text.isNotEmpty()) Text(alert.text, style = MaterialTheme.typography.bodyMedium)
    alert.link?.let { link ->
        TextButton(onClick = { open(context, link) }, contentPadding = PaddingValues(0.dp)) {
            Text("Open ${link.toUri().host ?: "link"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** At the top of Today, as long as you have not opened them. */
@Composable
fun NewAlerts(repository: AlertRepository, most: Int, from: Priority = Priority.LOW, onOpen: () -> Unit) {
    val alerts by repository.alerts.collectAsStateWithLifecycle()
    val new = alerts.orEmpty().filter { !it.seen && it.priority >= from }.sortedByDescending { it.priority }
    if (new.isEmpty()) return
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        new.take(most).forEach { alert ->
            val color = when (alert.priority) {
                Priority.ALARM -> MaterialTheme.colorScheme.errorContainer
                Priority.HIGH -> Tone.Orange.soft
                else -> MaterialTheme.colorScheme.surface
            }
            Tile(Modifier.fillMaxWidth(), onOpen, color) {
                Text(details(alert), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(alert.title, style = MaterialTheme.typography.titleMedium)
                if (alert.text.isNotEmpty()) Text(alert.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (new.size > most) TextButton(onOpen) { Text("${new.size - most} more") }
    }
}

/** The way to the list when there is nothing new. */
@Composable
fun LastAlert(repository: AlertRepository, onOpen: () -> Unit) {
    val alerts by repository.alerts.collectAsStateWithLifecycle()
    SectionHeader("Alerts", "All alerts", onOpen)
    val last = alerts?.firstOrNull()
    Text(
        if (last == null) "None in the last 30 days" else "Last: ${last.title} · ${ago(last.sent)}",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
