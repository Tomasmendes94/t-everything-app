package io.github.tomasmendes94.everything.ui

import android.content.Intent
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.bubble.bubbleChoices
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.reminders.SystemAccess
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.layout.BubbleItem
import io.github.tomasmendes94.everything.layout.BubbleWhere
import io.github.tomasmendes94.everything.layout.CardSize
import io.github.tomasmendes94.everything.layout.Group
import io.github.tomasmendes94.everything.layout.Layout
import io.github.tomasmendes94.everything.layout.Tab
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** In T's settings: the ways to arrange T. */
@Composable
fun ArrangeSection(nav: NavController, app: TApp) {
    val other by app.layout.other.collectAsStateWithLifecycle()
    var copying by remember { mutableStateOf(false) }
    val name = app.layout.otherName
    SectionCard("Arrange T") {
        LinkRow(TIcons.Today, "Today", "Order, visibility and size") { nav.navigate("arrange/today") }
        LinkRow(TIcons.All, "Bar and groups", "Choose what is one tap away") { nav.navigate("arrange/bar") }
        LinkRow(TIcons.Bubble, "Bubble", "A shortcut that floats on screen") { nav.navigate("arrange/bubble") }
        if (other != null) LabeledRow("Copy from the $name", supporting = "This device has its own arrangement") {
            LinkButton("Copy", { copying = true }, goes = false)
        }
    }
    if (copying) AlertDialog(
        onDismissRequest = { copying = false },
        title = { Text("Copy from the $name?") },
        text = { Text("It replaces how T is arranged on this device.") },
        confirmButton = { TextButton(onClick = { app.layout.copyOther(); copying = false }) { Text("Replace") } },
        dismissButton = { TextButton(onClick = { copying = false }) { Text("Cancel") } },
    )
}

@Composable
private fun LinkRow(@DrawableRes icon: Int, label: String, supporting: String, onOpen: () -> Unit) = TRow(onOpen) {
    TIcon(icon, null)
    TwoLines(label, supporting)
    Go()
}

/** The cards of Today: hold the handle to move one. */
@Composable
fun ArrangeTodayScreen(nav: NavController, app: TApp) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val modules = layout.sorted(app.placed.filter { it.id !in layout.hidden }) { it.id }
    val ids = modules.map { it.id }
    val list = rememberLazyListState()
    val dragging = rememberReorderableLazyListState(list) { from, to -> app.layout.change { reordered(ids.moved(from.index, to.index)) } }

    TScreen("Arrange Today", onBack = { nav.popBackStack() }) {
        LazyColumn(
            Modifier.fillMaxSize(), list, contentPadding = PaddingValues(GUTTER, 0.dp, GUTTER, 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(modules, key = { it.id }) { module ->
                val at = ids.indexOf(module.id)
                fun move(label: String, to: Int) = CustomAccessibilityAction(label) { app.layout.change { reordered(ids.moved(at, to)) }; true }
                ReorderableItem(dragging, key = module.id, Modifier.widthIn(max = FORM_WIDTH)) {
                    if (at > 0) Rule()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 68.dp).semantics {
                            customActions = listOfNotNull(if (at > 0) move("Move up", at - 1) else null, if (at < ids.lastIndex) move("Move down", at + 1) else null)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(48.dp).draggableHandle().clearAndSetSemantics {}, Alignment.CenterStart) { TIcon(TIcons.Drag, null) }
                        Text(module.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        SizeMenu(module.title, layout.size(module.id)) { app.layout.change { resized(module.id, it) } }
                        IconAction(TIcons.Settings, "Options for ${module.title}", { nav.navigate("arrange/module/${module.id}") })
                    }
                }
            }
            item {
                Text(
                    "Hold the two lines to move a module. High priority alerts and alarms still come through when it is off." + if (layout.hidden.isEmpty()) "" else " Hidden modules are under All.",
                    Modifier.widthIn(max = FORM_WIDTH).padding(top = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SizeMenu(module: String, size: CardSize, onChoose: (CardSize) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }, Modifier.width(150.dp).semantics { stateDescription = "$module: ${size.label}" }, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Text(size.label, Modifier.weight(1f))
        TIcon(TIcons.Down, null, Modifier.size(20.dp))
    }
    DropdownMenu(open, onDismissRequest = { open = false }) {
        CardSize.entries.forEach { DropdownMenuItem(text = { Text(it.label) }, onClick = { onChoose(it); open = false }, trailingIcon = { if (it == size) TIcon(TIcons.Check, "Chosen") }) }
    }
}

/** The drag can end on the text below the cards. */
private fun <T> List<T>.moved(from: Int, to: Int) = toMutableList().apply { add(to.coerceIn(indices), removeAt(from)) }

@Composable
private fun Sizes(size: CardSize, onChoose: (CardSize) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    CardSize.entries.forEach { ChoiceChip(it == size, { onChoose(it) }, it.label) }
}

/** One module: where you find it, and what its card shows. */
@Composable
fun ArrangeModuleScreen(nav: NavController, app: TApp, id: String) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val module = app.placed.firstOrNull { it.id == id } ?: return
    val tab = Tab.Module(id)
    val hidden = id in layout.hidden
    TScreen(module.title, onBack = { nav.popBackStack() }) {
        SheetColumn {
            SectionCard("Where it is") {
                SwitchRow("Hidden", "Only under All. Its reminders still come.", hidden) { app.layout.change { hiding(id, it) } }
                val full = tab !in layout.tabs && layout.isFull()
                SwitchRow("In the bar", if (full) "The bar is full. Take something out of it first." else null, tab in layout.tabs, enabled = !full) { app.layout.change { withTab(tab, it) } }
                SwitchRow("In the bubble", null, BubbleItem(id) in layout.bubbleItems) { app.layout.change { offered(BubbleItem(id), it) } }
                val none = Group("", "None", emptyList())
                DropdownSelector("Group", layout.groupOf(id) ?: none, listOf(none) + layout.groups, { it.name }, { group -> app.layout.change { grouped(id, group.id.ifEmpty { null }) } })
            }
            if (!hidden) SectionCard("On Today") { Sizes(layout.size(id)) { app.layout.change { resized(id, it) } } }
            if (module.cardOptions.isNotEmpty()) SectionCard("Its card") { module.cardOptions.forEach { Option(it, module, layout, app) } }
        }
    }
}

@Composable
private fun Option(option: CardOption, module: FeatureModule, layout: Layout, app: TApp) {
    val now = layout.settings(module)
    fun choose(value: Int) = app.layout.change { chosen(module.id, option.id, value) }
    when (option) {
        is CardOption.Switch -> SwitchRow(option.label, null, now[option]) { choose(if (it) 1 else 0) }
        is CardOption.Choice -> {
            Text(option.label)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                option.values.forEach { ChoiceChip(it == now[option], { choose(it) }, option.text(it)) }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, supporting: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    LabeledRow(label, Modifier.toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp), supporting) { Switch(on, onCheckedChange = null, enabled = enabled) }

/** What is in the bar, and your groups. */
@Composable
fun ArrangeBarScreen(nav: NavController, app: TApp) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf<Group?>(null) }
    var adding by remember { mutableStateOf(false) }
    fun change(how: Layout.() -> Layout) = app.layout.change(how)

    fun name(tab: Tab): String? = when (tab) {
        is Tab.Module -> app.placed.firstOrNull { it.id == tab.id }?.title
        is Tab.OfGroup -> layout.groups.firstOrNull { it.id == tab.id }?.name
    }

    TScreen("Bar and groups", onBack = { nav.popBackStack() }) {
        SheetColumn {
            SectionCard("Bar") {
                Text("Between Today and All there is room for ${Layout.MOST_TABS}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                layout.tabs.forEachIndexed { index, tab ->
                    val name = name(tab) ?: "Not in this version"
                    LabeledRow(name) {
                        IconAction(TIcons.Up, "Move $name up", { change { movedTab(tab, -1) } }, enabled = index > 0)
                        IconAction(TIcons.Down, "Move $name down", { change { movedTab(tab, 1) } }, enabled = index < layout.tabs.lastIndex)
                        IconAction(TIcons.Close, "Take $name out", { change { withTab(tab, false) } })
                    }
                }
                if (!layout.isFull()) Box {
                    var open by remember { mutableStateOf(false) }
                    SecondButton(onClick = { open = true }) { Text("Add to the bar") }
                    DropdownMenu(open, onDismissRequest = { open = false }) {
                        val all = layout.groups.map { Tab.OfGroup(it.id) } + layout.sorted(app.placed) { it.id }.map { Tab.Module(it.id) }
                        (all - layout.tabs.toSet()).forEach { tab ->
                            DropdownMenuItem(text = { Text(name(tab).orEmpty()) }, onClick = { change { withTab(tab, true) }; open = false })
                        }
                    }
                }
            }
            layout.groups.forEach { group ->
                SectionCard(group.name) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        layout.sorted(app.placed) { it.id }.forEach { module ->
                            val inIt = module.id in group.modules
                            ChoiceChip(inIt, { change { grouped(module.id, group.id.takeUnless { inIt }) } }, module.title)
                        }
                    }
                    Row {
                        IconAction(TIcons.Edit, "Rename ${group.name}", { naming = group })
                        IconAction(TIcons.Delete, "Delete ${group.name}", { change { without(group.id) } }, tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            SecondButton(onClick = { adding = true }) { Text("New group") }
        }
    }
    if (adding) NameDialog("New group", "", onDismiss = { adding = false }) { change { withGroup(it) } }
    naming?.let { group -> NameDialog("Rename group", group.name, onDismiss = { naming = null }) { change { renamed(group.id, it) } } }
}

@Composable
private fun NameDialog(title: String, start: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onName(name.trim()); onDismiss() }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Where the bubble is, and what it opens. */
@Composable
fun ArrangeBubbleScreen(nav: NavController, app: TApp) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Settings.canDrawOverlays(context)
        onPauseOrDispose {}
    }
    TScreen("Bubble", onBack = { nav.popBackStack() }) {
        SheetColumn {
            SectionCard("Where") {
                Text("A tap opens your choices. Drag it out of the way.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BubbleWhere.entries.forEach { ChoiceChip(it == layout.bubble, { app.layout.change { copy(bubble = it) } }, it.label) }
                }
                if (layout.bubble == BubbleWhere.EVERYWHERE) StatusRow(
                    ok = allowed, label = "Display over other apps", problem = "Until you allow it, the bubble is only inside T.",
                    fix = { SystemAccess.open(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())) },
                )
            }
            SectionCard("What it opens") { Choices(app, layout) }
        }
    }
}

@Composable
private fun Choices(app: TApp, layout: Layout) = bubbleChoices(app.placed).forEach { (item, choice) ->
    SwitchRow(choice.label, null, item in layout.bubbleItems) { app.layout.change { offered(item, it) } }
}
