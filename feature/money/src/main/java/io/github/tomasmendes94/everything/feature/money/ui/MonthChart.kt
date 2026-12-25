package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import io.github.tomasmendes94.everything.core.ui.Tone
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One kind of figure in a [MonthChart], with one value per month. Null is a month without a figure, which is not zero. */
internal class Bars(val label: String, val tone: Tone, val cents: List<Long?>)

/**
 * Bars next to each other for every one of [months], oldest first. It opens at [selected], or else the newest, and scrolls.
 * The caller shows the figures of [selected] above it. A value below zero has no bar, only its figure.
 */
@Composable
internal fun MonthChart(months: List<YearMonth>, bars: List<Bars>, selected: YearMonth?, onSelect: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    if (months.isEmpty()) return
    val high = bars.maxOf { set -> set.cents.maxOfOrNull { it ?: 0 } ?: 0 }.coerceAtLeast(1)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bars.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                bars.forEach {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(it.tone.strong, CircleShape))
                        Text(it.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // A few months fill the width; many scroll.
            val width = (maxWidth / months.size).coerceAtLeast(maxOf(48.dp, with(LocalDensity.current) { 42.sp.toDp() }))
            // With one newer month beside it, so that you see that there are more.
            val start = rememberLazyListState((months.lastIndex - months.indexOf(selected) - 1).takeIf { selected in months }?.coerceAtLeast(0) ?: 0)
            // The names under the bars grow with the text of the system, and the bars keep their room.
            val height = 124.dp + with(LocalDensity.current) { 44.sp.toDp() }
            LazyRow(Modifier.fillMaxWidth().height(height), start, reverseLayout = true) {
                items(months.indices.reversed().toList(), key = { months[it].toString() }) { index ->
                    val month = months[index]
                    val on = month == selected
                    Column(
                        Modifier.width(width).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                            .selectable(on) { onSelect(month) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = month.format(FULL) + bars.joinToString("") { ", ${it.label} ${it.cents[index]?.euros() ?: "unknown"}" }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(Modifier.weight(1f).padding(top = 4.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
                            bars.forEach { set ->
                                val value = set.cents[index]
                                if (value == null) Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                                else Box(
                                    Modifier.width(if (bars.size > 1) 14.dp else 22.dp)
                                        .height((116f * value.coerceAtLeast(0) / high).dp.coerceAtLeast(2.dp))
                                        .background(if (on || selected == null) set.tone.strong else set.tone.strong.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                                )
                            }
                        }
                        Text(
                            month.format(SHORT),
                            Modifier.padding(top = 6.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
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

private val SHORT = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val FULL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
