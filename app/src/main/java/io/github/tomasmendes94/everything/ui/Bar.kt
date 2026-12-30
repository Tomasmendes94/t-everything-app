package io.github.tomasmendes94.everything.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.bubble.BubbleInT
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.ui.LocalIsTab
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.drawLineAndStop
import io.github.tomasmendes94.everything.layout.Layout
import io.github.tomasmendes94.everything.layout.Tab

const val TODAY = "today"
const val ALL = "all"

/** One place in the bar, with its icon: a group has that of its last module. */
private class Place(val route: String, val label: String, @DrawableRes val icon: Int)

/** Your places, between Today and All. One that this version of T does not have is left out. */
private fun Layout.places(modules: List<FeatureModule>): List<Place> =
    listOf(Place(TODAY, "Today", TIcons.Today)) + tabs.mapNotNull { tab ->
        when (tab) {
            is Tab.Module -> modules.firstOrNull { it.id == tab.id }?.let { Place(it.place!!.home, it.title, it.place!!.icon) }
            is Tab.OfGroup -> groups.firstOrNull { it.id == tab.id }?.let { group ->
                Place("group/${group.id}", group.name, sorted(modules) { it.id }.lastOrNull { it.id in group.modules }?.place?.icon ?: TIcons.Folder)
            }
        }
    } + Place(ALL, "All", TIcons.All)

/** Whether this is the screen [route], whatever tab or month it shows. */
private fun NavBackStackEntry.isAt(route: String): Boolean {
    val pattern = destination.route?.substringBefore('?') ?: return false
    return pattern == route || pattern == "group/{id}" && route == "group/${arguments?.getString("id")}"
}

/** Goes to a place in the bar, as you left it. Back from there is always Today. */
private fun NavController.switchTo(route: String) {
    if (currentBackStackEntry?.isAt(route) == true) return
    if (route == TODAY) {
        popBackStack(TODAY, inclusive = false, saveState = true)
        return
    }
    // All groups are one destination for the navigation, so it would bring back another group than you asked for.
    val remembers = !route.startsWith("group/")
    navigate(route) {
        // Something on top of another screen, such as a tapped reminder, would come back in the place of that screen.
        popUpTo(TODAY) { saveState = previousBackStackEntry?.destination?.route == TODAY }
        launchSingleTop = true
        restoreState = remembers
    }
}

/** Opens [module] from All or a group: as a place in the bar when it is one, else on top of this screen. */
fun NavController.open(module: FeatureModule, layout: Layout) {
    val home = module.place!!.home
    if (Tab.Module(module.id) in layout.tabs) switchTo(home) else navigate(home) { launchSingleTop = true }
}

/** The bar is there on its own places only: on a phone at the bottom, on a tablet at the side. A screen you open from there has all the room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WithBar(nav: NavController, app: TApp, content: @Composable () -> Unit) {
    val email by app.cloud.account.email.collectAsStateWithLifecycle()
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val places = if (email == null) emptyList() else layout.places(app.placed)
    val here = entry?.let { now -> places.firstOrNull { now.isAt(it.route) } }
    val screen = LocalConfiguration.current
    val atTheSide = screen.screenWidthDp >= 600 && screen.screenHeightDp >= 480
    val side = here != null && atTheSide
    // Under the keyboard it would only take room.
    val bottom = here != null && !atTheSide && !WindowInsets.isImeVisible
    val taken = WindowInsets.systemBars.only(if (side) WindowInsetsSides.Start else WindowInsetsSides.Bottom)

    val at by animateFloatAsState(places.indexOf(here).coerceAtLeast(0).toFloat(), label = "place")

    Row {
        if (side) Column(
            Modifier.width(88.dp).fillMaxHeight().background(Palette.Paper).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).verticalScroll(rememberScrollState())
                .selectableGroup().padding(top = 12.dp).drawBehind { drawLineAndStop(size.width / 2, 82.dp.toPx() * at) },
        ) {
            places.forEach { PlaceButton(it, it === here, Modifier.fillMaxWidth().height(82.dp)) { nav.switchTo(it.route) } }
        }
        Column(Modifier.weight(1f)) {
            Box(Modifier.weight(1f).then(if (side || bottom) Modifier.consumeWindowInsets(taken) else Modifier)) {
                // Asked by each screen for itself: while one slides over the other, there are two.
                CompositionLocalProvider(
                    LocalIsTab provides { (LocalLifecycleOwner.current as? NavBackStackEntry)?.let { now -> places.any { now.isAt(it.route) } } == true },
                    content = content,
                )
                BubbleInT(app)
            }
            if (bottom) Row(
                Modifier.fillMaxWidth().background(Palette.Paper).drawBehind {
                    drawRect(Palette.Line, size = Size(size.width, 1.dp.toPx()))
                    drawLineAndStop(size.width * (at + 0.5f) / places.size, 1.5.dp.toPx())
                }.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).selectableGroup(),
            ) {
                places.forEach { PlaceButton(it, it === here, Modifier.weight(1f).heightIn(min = 72.dp)) { nav.switchTo(it.route) } }
            }
        }
    }
}

@Composable
private fun PlaceButton(place: Place, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.selectable(chosen, role = Role.Tab, onClick = onClick), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        TIcon(place.icon, null, tint = color)
        Text(place.label, Modifier.padding(horizontal = 2.dp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
    }
}
