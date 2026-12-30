package io.github.tomasmendes94.everything.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How far along something is, from 0 to 1: a line with the orange stop on it. [marks] divide it; without any it is one piece. */
@Composable
fun Scale(progress: Float, tone: Tone, modifier: Modifier = Modifier, marks: List<Float> = Tenths) {
    val at by animateFloatAsState(progress.coerceIn(0f, 1f), label = "stop")
    Canvas(modifier.fillMaxWidth().height(24.dp)) {
        val tall = 8.dp.toPx()
        val top = (size.height - tall) / 2
        val round = CornerRadius(2.dp.toPx())
        drawRoundRect(Palette.Line, Offset(0f, top), Size(size.width, tall), round)
        drawRoundRect(tone.strong, Offset(0f, top), Size(size.width * at, tall), round)
        marks.forEach { drawRect(Color.White, Offset(size.width * it - 1.dp.toPx(), top), Size(2.dp.toPx(), tall)) }
        drawStop((size.width * at).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height / 2, 9f)
    }
}

/** The stop itself, [radius] dp big. */
fun DrawScope.drawStop(x: Float, y: Float, radius: Float) {
    drawCircle(Palette.Stop, radius.dp.toPx(), Offset(x, y))
    drawCircle(Palette.Ink, radius.dp.toPx() - 1.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
}

private val Tenths = List(9) { (it + 1) / 10f }

/** The line and the stop that mark the chosen place, centred at [x] with its top at [y]. */
fun DrawScope.drawLineAndStop(x: Float, y: Float) {
    val left = x - 21.dp.toPx()
    drawRoundRect(Palette.Action, Offset(left, y), Size(32.dp.toPx(), 4.dp.toPx()), CornerRadius(2.dp.toPx()))
    drawCircle(Palette.Stop, 3.5.dp.toPx(), Offset(left + 39.5.dp.toPx(), y + 2.dp.toPx()))
}

/** Which part of the screen you see. The stop slides to the one you tap. */
@Composable
fun SegmentedTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val at by animateFloatAsState(selected.toFloat(), label = "tab")
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(modifier.fillMaxWidth().drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }) {
        Row(
            // On a tablet they stay together at the left.
            Modifier.widthIn(max = 190.dp * titles.size).fillMaxWidth().height(IntrinsicSize.Min).selectableGroup().drawWithContent {
                drawContent()
                drawLineAndStop(size.width * (at + 0.5f) / titles.size, size.height - 5.5.dp.toPx())
            },
        ) {
            titles.forEachIndexed { index, title ->
                val on = index == selected
                Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp).selectable(on, role = Role.Tab) { onSelect(index) }, Alignment.Center) {
                    Text(
                        title, Modifier.padding(horizontal = 4.dp, vertical = 9.dp), maxLines = if (LocalDensity.current.fontScale > 1.3f) 3 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        style = if (on) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Bars next to each other, one per day, with [labels] under them in one or two lines. A tap on a bar is [onSelect]; a day without a value has a dash. */
@Composable
fun DayBars(values: List<Int?>, labels: List<String>, marked: Int?, tone: Tone, describe: (Int) -> String, onSelect: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    val high = values.maxOf { it ?: 0 }.coerceAtLeast(1)
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { index, value ->
            val chosen = index == marked
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable(enabled = value != null && onSelect != null, onClick = { onSelect?.invoke(index) })
                    .semantics(mergeDescendants = true) { contentDescription = describe(index) }.padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(82.dp), Alignment.BottomCenter) {
                    if (value == null) Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Box(Modifier.width(20.dp).height((82 * value / high).coerceAtLeast(3).dp).background(tone.strong, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)))
                }
                Rule()
                Text(
                    labels[index], Modifier.padding(vertical = 5.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What a total is made of. */
@Composable
fun ShareBar(parts: List<Pair<Int, Tone>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(2.dp)), Arrangement.spacedBy(2.dp)) {
        parts.filter { it.first > 0 }.forEach { (value, tone) -> Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(tone.strong)) }
    }
}
