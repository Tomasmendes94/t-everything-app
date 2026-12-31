package io.github.tomasmendes94.everything.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.layout.CardSize
import io.github.tomasmendes94.everything.layout.Layout
import io.github.tomasmendes94.everything.update.UpdateState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TodayScreen(nav: NavController, app: TApp) {
    val updater = app.updater
    val email by app.cloud.account.email.collectAsStateWithLifecycle()
    val update by updater.state.collectAsStateWithLifecycle()
    val mayInstall = rememberMayInstall(updater)
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val modules = layout.sorted(app.placed) { it.id }
    val cards = modules.filter { layout.shown(it.id) != CardSize.OFF }
    val tops: @Composable () -> Unit = {
        app.modules.forEach { if (it.place == null) it.TodayUrgent(nav) }
        modules.forEach { if (layout.shown(it.id) == CardSize.FULL) it.TodayTop(nav, layout.settings(it)) else it.TodayUrgent(nav) }
    }
    val today = LocalDate.now().format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMMM")))
    TScreen(
        "Today", onBack = null, subtitle = today, scene = Scene.TODAY,
        actions = {
            if (email != null) IconAction(TIcons.Edit, "Arrange Today", { nav.navigate("arrange/today") { launchSingleTop = true } })
            IconAction(TIcons.Settings, "Settings", { nav.navigate("settings") { launchSingleTop = true } })
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 700.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 32.dp else GUTTER, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!mayInstall) InstallPermissionCard()
                if (update is UpdateState.Available || update is UpdateState.Installing) UpdateNote(update, onInstall = updater::installInBackground)
                if (email == null) {
                    SignInCard(app.cloud.account)
                    // Whatever you chose: you may need it to sign in.
                    modules.filter { it.worksSignedOut }.forEach { Part { it.TodayCard(nav, layout.settings(it)) } }
                } else if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        // Two columns, filled in turns. The figures of the day are the first on the left.
                        repeat(2) { column ->
                            Column(Modifier.weight(1f)) {
                                if (column == 0) tops()
                                cards.filterIndexed { index, _ -> index % 2 != column }.forEach { ModuleCard(it, layout, nav) }
                            }
                        }
                    }
                } else {
                    tops()
                    cards.forEach { ModuleCard(it, layout, nav) }
                }
            }
        }
    }
}

/** What you chose to see of the module. */
@Composable
private fun ModuleCard(module: FeatureModule, layout: Layout, nav: NavController) = key(module.id) {
    val settings = layout.settings(module)
    if (layout.shown(module.id) == CardSize.FULL) {
        Part { module.TodayCard(nav, settings) }
    } else {
        val line = module.line(settings)
        if (line?.isNeeded == true || layout.shown(module.id) == CardSize.LINE) {
            ModuleRow(module, line, onClick = { nav.navigate(line?.route ?: module.place!!.home) { launchSingleTop = true } })
        }
    }
}

/** One part of a screen, such as a card, with a line above it. When it has nothing to show, the line is not there either. */
@Composable
internal fun Part(hasLine: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier.fillMaxWidth().drawBehind { if (hasLine && size.height > 0) drawRect(line, size = Size(size.width, 1.dp.toPx())) }.layout { measurable, constraints ->
            val inside = measurable.measure(constraints)
            val above = if (inside.height == 0) 0 else 5.dp.roundToPx()
            layout(inside.width, inside.height + 3 * above) { inside.place(0, above) }
        },
        content = content,
    )
}

/** A module as one row, with what it has to say when that is known. */
@Composable
fun ModuleRow(module: FeatureModule, line: Line?, onClick: () -> Unit) {
    val place = module.place ?: return
    TRow(onClick) {
        TIcon(place.icon, null, Modifier.padding(start = 6.dp))
        Column(Modifier.weight(1f)) {
            Text(module.title, style = MaterialTheme.typography.titleMedium)
            line?.let {
                Text(
                    it.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = if (it.isNeeded) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                    color = if (it.isNeeded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Go()
    }
}

fun Layout.settings(module: FeatureModule) = CardSettings(options[module.id].orEmpty())

@Composable
private fun UpdateNote(state: UpdateState, onInstall: () -> Unit) =
    Note(Tone.Action, updateText(state), Modifier.padding(bottom = 8.dp), action = "Update now".takeIf { state is UpdateState.Available }, onAction = onInstall)
