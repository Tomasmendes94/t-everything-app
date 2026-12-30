package io.github.tomasmendes94.everything.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The name of a part of a screen, with where you can go from there, or what you can do for all of it, on the right. An [action] that [goes] has an arrow. */
@Composable
fun SectionHeader(title: String, action: String? = null, goes: Boolean = true, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        if (action != null) LinkButton(action, onAction, goes = goes)
    }
}

/** The thin line between two rows or two parts. */
@Composable
fun Rule(modifier: Modifier = Modifier) = HorizontalDivider(modifier, color = MaterialTheme.colorScheme.outlineVariant)

/** One row of a list, with a [line] above it. Leave that out for the first one where nothing is above it. */
@Composable
fun TRow(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    line: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) = Column(modifier) {
    if (line) Rule()
    Row(
        Modifier.fillMaxWidth()
            .then(if (onLongClick != null) Modifier.combinedClickable(onLongClick = onLongClick, onClick = onClick ?: {}) else if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content,
    )
}

/** A name with something about it under it, for in a [TRow]. */
@Composable
fun RowScope.TwoLines(title: String, detail: String?, maxLines: Int = 1) = Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** A date or a time at the start of a [TRow], as wide in every row. */
@Composable
fun DateColumn(text: String, width: Dp = 64.dp, color: Color = LocalContentColor.current) = Text(text, Modifier.widthIn(min = width), style = MaterialTheme.typography.titleSmall, color = color)

/** At the end of a [TRow] that opens another screen. */
@Composable
fun Go() = TIcon(TIcons.Go, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)

/** Something to know, with a coloured stem at its left. */
@Composable
fun Note(tone: Tone, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Column(
        modifier.fillMaxWidth().background(tone.soft).drawBehind { drawRect(tone.strong, size = Size(4.dp.toPx(), size.height), topLeft = Offset.Zero) }
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(4.dp), content = content,
    )
}

/** A [Note] in words: [title] says what it is, with a symbol when you have to look at it. */
@Composable
fun Note(tone: Tone, text: String, modifier: Modifier = Modifier, title: String? = null, action: String? = null, isQuiet: Boolean = false, onAction: () -> Unit = {}) = Note(tone, modifier) {
    if (title != null) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (tone === Tone.Warn || tone === Tone.Bad) TIcon(TIcons.Warning, null, tint = tone.ink)
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title == null && (tone === Tone.Warn || tone === Tone.Bad)) TIcon(TIcons.Warning, null, tint = tone.ink)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (action != null) if (isQuiet) QuietButton(action, onAction) else LinkButton(action, onAction, goes = false)
    }
}

/** A few words about the state of something: only coloured text, no box. */
@Composable
fun Tag(text: String, tone: Tone, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = tone.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** A figure with what it is below it, and its icon. */
@Composable
fun Stat(@DrawableRes icon: Int, value: String, label: String, tone: Tone, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Row(modifier.clickable(onClick = onClick).heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        TIcon(icon, null, tint = tone.ink)
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

/** The one figure that a screen is about, with its unit smaller behind it. */
@Composable
fun BigFigure(value: String, unit: String, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) = Row(modifier, Arrangement.spacedBy(8.dp)) {
    Text(value, Modifier.alignByBaseline(), style = MaterialTheme.typography.displayLarge, color = color, maxLines = 1, softWrap = false)
    Text(unit, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
}

/** A picture with the corners that every cover and photo has. */
val PictureShape = RoundedCornerShape(6.dp)
