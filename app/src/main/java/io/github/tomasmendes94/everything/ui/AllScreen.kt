package io.github.tomasmendes94.everything.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.layout.Layout

/** Every module, in your groups. The hidden ones are folded away at the end, and the search finds them too. */
@Composable
fun AllScreen(nav: NavController, app: TApp) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val modules = layout.sorted(app.placed) { it.id }
    var search by rememberSaveable { mutableStateOf("") }
    var unfolded by rememberSaveable { mutableStateOf(false) }

    TScreen("All", onBack = { nav.popBackStack() }, scene = Scene.ALL, actions = {
        IconAction(TIcons.Edit, "Arrange the bar and groups", { nav.navigate("arrange/bar") })
    }) {
        SheetColumn {
            TTextField(
                search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search modules") }, placeholder = { Text("Module name") }, singleLine = true,
                trailingIcon = { TIcon(TIcons.Search, null, Modifier.padding(end = 10.dp)) },
            )
            if (search.isNotBlank()) {
                val found = modules.filter { module ->
                    val names = listOfNotNull(module.title, layout.groupOf(module.id)?.name) + module.shortcuts.map { it.label }
                    names.any { it.contains(search.trim(), ignoreCase = true) }
                }
                if (found.isEmpty()) Text("No module has that name.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Rows(found, layout, nav)
            } else {
                val (hidden, seen) = modules.partition { it.id in layout.hidden }
                layout.groups.forEach { group -> Named(group.name, seen.filter { layout.groupOf(it.id) == group }, layout, nav) }
                Named(if (layout.groups.isEmpty()) null else "Other", seen.filter { layout.groupOf(it.id) == null }, layout, nav)
                if (hidden.isNotEmpty()) {
                    SectionHeader("Hidden (${hidden.size})", if (unfolded) "Fold" else "Show", goes = false) { unfolded = !unfolded }
                    if (unfolded) Rows(hidden, layout, nav)
                }
            }
        }
    }
}

/** A group of yours, with what each of its modules has to say. */
@Composable
fun GroupScreen(nav: NavController, app: TApp, id: String) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val group = layout.groups.firstOrNull { it.id == id }
    TScreen(group?.name.orEmpty(), onBack = { nav.popBackStack() }, actions = {
        IconAction(TIcons.Edit, "Arrange the bar and groups", { nav.navigate("arrange/bar") })
    }) {
        SheetColumn {
            val modules = layout.sorted(app.placed) { it.id }.filter { it.id in group?.modules.orEmpty() && it.id !in layout.hidden }
            if (modules.isEmpty()) Text("Nothing in this group yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val (cards, rows) = modules.partition { it.cardInGroup }
            Rows(rows, layout, nav)
            cards.forEachIndexed { at, card -> Part(hasLine = at > 0 || rows.isNotEmpty()) { card.TodayCard(nav, layout.settings(card)) } }
        }
    }
}

@Composable
private fun Named(name: String?, modules: List<FeatureModule>, layout: Layout, nav: NavController) {
    if (modules.isEmpty()) return
    Column {
        if (name != null) SectionHeader(name)
        Rows(modules, layout, nav)
    }
}

@Composable
private fun Rows(modules: List<FeatureModule>, layout: Layout, nav: NavController) = Column {
    modules.forEach { ModuleRow(it, it.line(layout.settings(it)), onClick = { nav.open(it, layout) }) }
}
