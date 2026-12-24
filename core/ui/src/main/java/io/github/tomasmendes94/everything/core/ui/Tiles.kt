package io.github.tomasmendes94.everything.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The name of a part of a screen, with what you can do for all of it on the right. */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

private val LocalOnSoft = compositionLocalOf { false }

/** The colour of a field or a choice: soft on the white sheet, white on what is soft itself. */
@Composable
internal fun softColor() = if (LocalOnSoft.current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer

/** Around fields and choices that are not on the white sheet, so that they stand out. */
@Composable
fun OnSoft(content: @Composable () -> Unit) = CompositionLocalProvider(LocalOnSoft provides true, content = content)

/** A soft block that holds one thing. */
@Composable
fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    val inside: @Composable () -> Unit = { OnSoft { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content) } }
    if (onClick == null) Surface(modifier, MaterialTheme.shapes.medium, color, content = inside)
    else Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = color, content = inside)
}

/** One figure: what it is, and how much. */
@Composable
fun FigureTile(label: String, value: String, modifier: Modifier = Modifier, tag: String? = null, tone: Tone = Tone.Indigo) = Tile(modifier) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Text(value, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
    tag?.let { Tag(it, tone) }
}

/** A few words on a colour. */
@Composable
fun Tag(text: String, tone: Tone, modifier: Modifier = Modifier) = Text(
    text, modifier.background(tone.soft, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    style = MaterialTheme.typography.labelMedium, color = tone.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

/** An icon on a coloured circle. */
@Composable
fun IconBadge(icon: Painter, tone: Tone, size: Dp = 40.dp) = Box(Modifier.size(size).background(tone.soft, CircleShape), Alignment.Center) {
    Icon(icon, contentDescription = null, Modifier.size(size * 0.56f), tint = tone.ink)
}

/** A figure of today in a coloured pill, next to a [Ring]. */
@Composable
fun StatPill(icon: Painter, label: String, value: String, tone: Tone, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = tone.soft, contentColor = tone.ink) {
        Row(Modifier.height(52.dp).padding(start = 5.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 34.dp, height = 42.dp).background(Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp)), Alignment.Center) {
                Icon(icon, contentDescription = null, Modifier.size(20.dp))
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** How far along something is, with the figure itself in the middle. */
@Composable
fun Ring(progress: Float, tone: Tone, size: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), label = "ring")
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = this.size.minDimension * 0.13f
            val corner = Offset(width / 2, width / 2)
            val area = Size(this.size.width - width, this.size.height - width)
            drawArc(tone.soft, 0f, 360f, useCenter = false, corner, area, style = Stroke(width))
            if (shown > 0f) drawArc(tone.strong, -90f, 360f * shown, useCenter = false, corner, area, style = Stroke(width, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** Rows that belong together: round at the outside of the group, nearly square where they meet. */
fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 22.dp else 5.dp
    val bottom = if (index == count - 1) 22.dp else 5.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** One row of a group. Put them 2 dp apart. */
@Composable
fun GroupRow(
    shape: Shape,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable RowScope.() -> Unit,
) {
    val inside: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
        )
    }
    if (onClick == null) Surface(modifier, shape, color, content = inside) else Surface(onClick, modifier, shape = shape, color = color, content = inside)
}

/** A name with something about it under it, for in a [GroupRow]. */
@Composable
fun RowScope.TwoLines(title: String, detail: String?, maxLines: Int = 1) = Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** Which part of the screen you see: buttons that touch, the chosen one filled. */
@Composable
fun SegmentedTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        titles.forEachIndexed { index, title ->
            val on = index == selected
            val left = if (on || index == 0) 22.dp else 8.dp
            val right = if (on || index == titles.lastIndex) 22.dp else 8.dp
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(left, right, right, left))
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.75f))
                    .selectable(on, role = Role.Tab) { onSelect(index) },
                Alignment.Center,
            ) {
                Text(
                    title, Modifier.padding(horizontal = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** One of a few choices. */
@Composable
fun ChoiceChip(selected: Boolean, onClick: () -> Unit, label: String) = FilterChip(
    selected, onClick, label = { Text(label) }, border = null,
    colors = FilterChipDefaults.filterChipColors(
        containerColor = softColor(),
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)

/** Bars next to each other, one per day. A tap on a bar is [onSelect]; a day without a value has a dot. */
@Composable
fun DayBars(values: List<Int?>, letters: List<String>, marked: Int?, tone: Tone, describe: (Int) -> String, onSelect: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    val high = values.maxOf { it ?: 0 }.coerceAtLeast(1)
    Row(modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEachIndexed { index, value ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = value != null && onSelect != null, onClick = { onSelect?.invoke(index) })
                    .semantics(mergeDescendants = true) { contentDescription = describe(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f), Alignment.BottomCenter) {
                    if (value == null) Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    else Box(Modifier.width(22.dp).height((82 * value / high).coerceAtLeast(10).dp).background(tone.strong, RoundedCornerShape(11.dp)))
                }
                Text(
                    letters[index],
                    Modifier.padding(top = 6.dp).background(if (index == marked) tone.soft else Color.Transparent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (index == marked) tone.ink else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What a total is made of. */
@Composable
fun ShareBar(parts: List<Pair<Int, Tone>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(14.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        parts.filter { it.first > 0 }.forEach { (value, tone) -> Box(Modifier.weight(value.toFloat()).fillMaxSize().background(tone.strong, RoundedCornerShape(4.dp))) }
    }
}

/** A small action on a [Tile] or next to a title. */
@Composable
fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit, color: Color = MaterialTheme.colorScheme.surface) = FilledIconButton(
    onClick, colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = MaterialTheme.colorScheme.onSurface),
) { Icon(icon, contentDescription = description, Modifier.size(22.dp)) }
