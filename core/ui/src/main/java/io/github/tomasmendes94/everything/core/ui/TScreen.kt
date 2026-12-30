package io.github.tomasmendes94.everything.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** On a tablet a form or a list of settings does not get wider than this. */
val FORM_WIDTH = 640.dp

/** Between the content and the side of the screen. */
val GUTTER = 20.dp

/** Whether the screen that asks is a place in the bar. Then it has no arrow back: you leave it with the bar. */
val LocalIsTab = staticCompositionLocalOf<@Composable () -> Boolean> { { false } }

/** The paper-cut picture of Lisbon at the top of a main screen. All have the same sun, sky and horizon, and room for a title at the left. */
enum class Scene(@param:DrawableRes internal val picture: Int) {
    TODAY(R.drawable.scene_today),
    ALL(R.drawable.scene_all),
    HEALTH(R.drawable.scene_health),
    MONEY(R.drawable.scene_money),
    LISBON(R.drawable.scene_lisboa),
    BIRTHDAYS(R.drawable.scene_birthdays),
    AUDIOBOOKS(R.drawable.scene_audiobooks),
    BOOKS(R.drawable.scene_books),
    ALERTS(R.drawable.scene_alerts),
}

/**
 * A screen of T. The main screen of a module has a [scene], which folds away while you scroll down; every other screen has a plain title.
 * Another [part], such as a tab, starts with the picture. [lead] is an action in the place of the [subtitle], only with a [scene]. [header] is what stays above the content, such as the tabs.
 */
@Composable
fun TScreen(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    scene: Scene? = null,
    lead: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    part: Any? = null,
    snackbar: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val back = onBack.takeUnless { LocalIsTab.current() }
    val fold = remember(part) { Fold() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { if (scene == null) TTopBar(title, subtitle, back, actions) else SceneBar(title, subtitle, back, scene, lead, fold, isLow = header != null, actions) },
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        bottomBar = bottomBar,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            header?.invoke(this)
            Box(Modifier.weight(1f).fillMaxWidth().then(if (scene != null) Modifier.nestedScroll(fold) else Modifier).padding(bottom = insets.calculateBottomPadding())) { content() }
        }
    }
}

/** A white page without a title, for a screen that is made in its own way. */
@Composable
fun TPage(color: Color = MaterialTheme.colorScheme.background, content: @Composable BoxScope.() -> Unit) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { Box(Modifier.fillMaxSize().background(color), content = content) }

/** How much of the picture and the big title is folded away. It folds before the content scrolls, and unfolds when that is back at its top. */
@Stable
private class Fold : NestedScrollConnection {
    var room by mutableFloatStateOf(0f)
    var folded by mutableFloatStateOf(0f)
    val share get() = if (room == 0f) 0f else (folded / room).coerceIn(0f, 1f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0) move(-available.y) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y > 0) move(-available.y) else Offset.Zero

    private fun move(by: Float): Offset {
        val before = folded
        folded = (before + by).coerceIn(0f, room)
        return Offset(0f, before - folded)
    }
}

private val barInsets @Composable get() = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

@Composable
private fun SceneBar(
    title: String, subtitle: String?, onBack: (() -> Unit)?, scene: Scene, lead: (@Composable () -> Unit)?, fold: Fold, isLow: Boolean, actions: @Composable RowScope.() -> Unit,
) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.fillMaxWidth().clipToBounds().drawBehind {
            drawRect(lerp(Palette.Sky, Color.White, fold.share))
            if (fold.share == 1f) drawRect(line, Offset(0f, size.height - 1.dp.toPx()))
        },
    ) {
        // Large text needs the room itself.
        val pictured = LocalDensity.current.fontScale <= 1.3f
        if (pictured) Box(Modifier.matchParentSize(), Alignment.BottomEnd) {
            Image(painterResource(scene.picture), contentDescription = null, Modifier.requiredSize(412.dp, 164.dp).graphicsLayer { alpha = 1 - fold.share })
        }
        Column(Modifier.windowInsetsPadding(barInsets)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = if (onBack == null) GUTTER else 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                onBack?.let { IconAction(TIcons.Back, "Back", it) }
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (subtitle != null) Text(
                        subtitle,
                        // On a phone it stays clear of the picture.
                        Modifier.widthIn(max = if (pictured && LocalConfiguration.current.screenWidthDp < 600) 220.dp else Dp.Unspecified).graphicsLayer { alpha = 1 - (2 * fold.share).coerceAtMost(1f) },
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    )
                    if (lead != null && fold.share < 0.5f) Box(Modifier.graphicsLayer { alpha = 1 - 2 * fold.share }) { lead() }
                    // The same words as the big title below, so only for the eye.
                    Text(
                        title, Modifier.graphicsLayer { alpha = (2 * fold.share - 1).coerceAtLeast(0f) }.clearAndSetSemantics {},
                        style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                actions()
            }
            Text(
                title,
                Modifier.layout { measurable, constraints ->
                    val all = measurable.measure(constraints)
                    fold.room = all.height.toFloat()
                    layout(all.width, (all.height - fold.folded).roundToInt().coerceAtLeast(0)) { all.place(0, -fold.folded.roundToInt()) }
                }.graphicsLayer { alpha = 1 - fold.share }.padding(start = GUTTER, end = GUTTER, top = if (isLow) 0.dp else 10.dp, bottom = if (isLow) 6.dp else 24.dp).semantics { heading() },
                style = MaterialTheme.typography.displayMedium,
            )
        }
    }
}

/** A plain title with a line under it. */
@Composable
fun TTopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).windowInsetsPadding(barInsets)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack == null) GUTTER else 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            onBack?.let { IconAction(TIcons.Back, "Back", it) }
            Column(Modifier.weight(1f).padding(horizontal = if (onBack == null) 0.dp else 6.dp, vertical = 6.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            actions()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }

/** What a form or a list of settings goes in: it scrolls, and stays readable on a tablet. */
@Composable
fun SheetColumn(spacing: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = GUTTER, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content,
        )
    }
}
