package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Tone
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One kind of figure in a [MonthChart], with one value per month. Null is a month without a figure, which is not zero. */
internal class Bars(val label: String, val tone: Tone, val cents: List<Long?>)

/**
 * Bars next to each other for every one of [months], oldest first. It opens at [selected], or else the newest, and scrolls by whole months.
 * [figures] puts those of [selected] in the legend; without it the caller shows them. A value below zero has no bar, only its figure.
 */
@Composable
internal fun MonthChart(
    months: List<YearMonth>, bars: List<Bars>, selected: YearMonth?, onSelect: (YearMonth) -> Unit, modifier: Modifier = Modifier, figures: Boolean = false,
) {
    if (months.isEmpty()) return
    val high = bars.maxOf { set -> set.cents.maxOfOrNull { it ?: 0 } ?: 0 }.coerceAtLeast(1)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (bars.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                bars.forEachIndexed { index, set ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(set.tone.strong, if (index == 0) RoundedCornerShape(2.dp) else CircleShape))
                        val figure = if (figures) " · " + (set.cents.getOrNull(months.indexOf(selected))?.euros() ?: "not known") else ""
                        Text(set.label + figure, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // A few months fill the width. Many scroll, with only whole ones in view.
            val least = maxOf(48.dp, with(LocalDensity.current) { 42.sp.toDp() })
            val width = maxWidth / months.size.coerceAtMost((maxWidth / least).toInt().coerceAtLeast(1))
            // With one newer month beside it, so that you see that there are more.
            val state = rememberLazyListState((months.lastIndex - months.indexOf(selected) - 1).takeIf { selected in months }?.coerceAtLeast(0) ?: 0)
            LazyRow(Modifier.fillMaxWidth(), state, reverseLayout = true, flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start)) {
                items(months.indices.reversed().toList(), key = { months[it].toString() }) { index ->
                    val month = months[index]
                    val on = month == selected
                    Column(
                        Modifier.width(width).clip(RoundedCornerShape(6.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .selectable(on) { onSelect(month) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = month.format(FULL) + bars.joinToString("") { ", ${it.label} ${it.cents[index]?.euros() ?: "unknown"}" }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(Modifier.height(BARS + 6.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
                            bars.forEachIndexed { set, one ->
                                val value = one.cents[index]
                                if (value == null) Text("–", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else Box(
                                    Modifier.width(if (bars.size > 1) 11.dp else 20.dp).height((BARS * (value.coerceAtLeast(0).toFloat() / high)).coerceAtLeast(2.dp))
                                        .background(one.tone.strong, (if (set == 0) 2.dp else 6.dp).let { RoundedCornerShape(topStart = it, topEnd = it) }),
                                )
                            }
                        }
                        Rule(Modifier.padding(horizontal = 2.dp))
                        Text(
                            month.format(SHORT), Modifier.padding(top = 4.dp),
                            style = if (on) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, softWrap = false,
                        )
                        // The year once, under its first month in the chart.
                        Text(
                            if (index == 0 || month.monthValue == 1) month.year.toString() else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private val BARS = 72.dp
private val SHORT = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val FULL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
