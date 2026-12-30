package io.github.tomasmendes94.everything.bubble

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.R
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.layout.BubbleItem
import io.github.tomasmendes94.everything.layout.BubbleWhere
import io.github.tomasmendes94.everything.layout.Layout
import io.github.tomasmendes94.everything.routeIntent
import kotlin.math.roundToInt

/** Something in the bubble: it opens [route], or does [run] without opening T. */
class BubbleChoice(val label: String, @DrawableRes val icon: Int, val tone: Tone, val route: String? = null, val run: () -> Unit = {})

/** All that the bubble can offer. */
fun bubbleChoices(modules: List<FeatureModule>): Map<BubbleItem, BubbleChoice> = buildMap {
    modules.forEach { module ->
        val place = module.place ?: return@forEach
        put(BubbleItem(module.id), BubbleChoice(module.title, place.icon, place.tone, place.home))
        // One that only opens the module is the module itself.
        module.shortcuts.filter { it.label != module.title }.forEach { put(BubbleItem(module.id, it.id), BubbleChoice(it.label, place.icon, place.tone, it.route)) }
        module.actions.forEach { put(BubbleItem(module.id, it.id), BubbleChoice(it.label, it.icon, place.tone, run = it.run)) }
    }
}

internal fun Layout.chosenForBubble(modules: List<FeatureModule>): List<BubbleChoice> = bubbleChoices(modules).let { all -> bubbleItems.mapNotNull { all[it] } } +
    BubbleChoice("Open T", R.drawable.ic_group, Tone.Indigo, route = "")

internal fun BubbleChoice.choose(context: Context) {
    if (route == null) run() else context.startActivity(
        if (route.isEmpty()) context.packageManager.getLaunchIntentForPackage(context.packageName) else routeIntent(context, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

internal val BUBBLE = 56.dp

/** Where you left the bubble: at which side, and how far down, from 0 to 1. The same in T and over other apps. */
internal class BubblePlace(context: Context) {
    private val prefs = context.getSharedPreferences("bubble", Context.MODE_PRIVATE)
    val atLeft get() = prefs.getBoolean("left", false)
    val down get() = prefs.getFloat("down", 0.7f)

    fun save(atLeft: Boolean, down: Float) = prefs.edit { putBoolean("left", atLeft).putFloat("down", down.coerceIn(0f, 1f)) }
}

/** The bubble inside T. Also there when you want it over other apps, but Android does not allow that yet. */
@Composable
fun BubbleInT(app: TApp) {
    val layout by app.layout.layout.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Settings.canDrawOverlays(context)
        onPauseOrDispose {}
    }
    if (layout.bubble == BubbleWhere.OFF || layout.bubble == BubbleWhere.EVERYWHERE && allowed) return

    var open by remember { mutableStateOf(false) }
    val place = remember { BubblePlace(context) }
    BackHandler(open) { open = false }
    if (open) {
        Box(Modifier.background(Color.Black.copy(alpha = 0.3f)).safeDrawingPadding()) {
            OpenBubble(place, layout.chosenForBubble(app.placed), onChoose = { open = false; it.choose(context) }, onClose = { open = false })
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val room = with(LocalDensity.current) { Offset((maxWidth - BUBBLE).toPx(), (maxHeight - BUBBLE).toPx().coerceAtLeast(1f)) }
        var at by remember { mutableStateOf(Offset.Zero) }
        fun settle() { at = Offset(if (place.atLeft) 0f else room.x, place.down * room.y) }
        LaunchedEffect(room) { settle() }
        BubbleFace(
            Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
                .pointerInput(room) {
                    detectDragGestures(onDragEnd = { place.save(at.x < room.x / 2, at.y / room.y); settle() }, onDragCancel = { settle() }) { change, by ->
                        change.consume()
                        at = Offset((at.x + by.x).coerceIn(0f, room.x), (at.y + by.y).coerceIn(0f, room.y))
                    }
                }
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { open = true }
                .semantics { contentDescription = "T bubble" },
        )
    }
}

/** Only how it looks: a finger is handled in two ways, see [BubbleInT] and [BubbleOverlay]. It is at the edge, where dragging it would otherwise be Android's gesture to go back. */
@Composable
internal fun BubbleFace(modifier: Modifier = Modifier) = Box(modifier.size(BUBBLE).systemGestureExclusion().padding(4.dp).shadow(4.dp, CircleShape).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
    Text("T", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
}

/** Fills the screen. The choices are next to where the bubble was, and a tap anywhere else closes it. */
@Composable
internal fun OpenBubble(place: BubblePlace, choices: List<BubbleChoice>, onChoose: (BubbleChoice) -> Unit, onClose: () -> Unit) =
    BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onClose)) {
        val top = (maxHeight - BUBBLE) * place.down
        val above = place.down > 0.5f
        val side = if (place.atLeft) Alignment.Start else Alignment.End
        BubbleFace(Modifier.align(if (place.atLeft) Alignment.TopStart else Alignment.TopEnd).padding(top = top).semantics { contentDescription = "Close the bubble" })
        Column(
            Modifier.align(if (above) (if (place.atLeft) Alignment.BottomStart else Alignment.BottomEnd) else if (place.atLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = if (above) 8.dp else top + BUBBLE, bottom = if (above) maxHeight - top else 8.dp)
                .verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
            Arrangement.spacedBy(8.dp), side,
        ) {
            choices.forEach { choice ->
                Surface({ onChoose(choice) }, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                    Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                        IconBadge(painterResource(choice.icon), choice.tone, 36.dp)
                    }
                }
            }
        }
    }
