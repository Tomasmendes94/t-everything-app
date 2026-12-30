package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.drawStop
import kotlin.math.abs

/**
 * The whole book: what you heard in colour, where its parts begin ([starts]), and the stop where you are. Drag it, or tap a place.
 * [note] is between the times below it, and makes room for how far you go while you drag.
 */
@Composable
internal fun HeardBar(durationMs: Long, positionMs: Long, heard: List<Span>, starts: List<Long>, note: String, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dragged by remember(durationMs) { mutableStateOf<Long?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val shown = dragged ?: positionMs
    fun at(x: Float, width: Int) = (x / width * durationMs).toLong().coerceIn(0, durationMs)

    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier.fillMaxWidth().height(48.dp)
                // Near the edge of the screen a drag would otherwise be Android's "back".
                .systemGestureExclusion()
                .semantics {
                    contentDescription = "Place in the book"
                    stateDescription = "${clock(positionMs)} of ${clock(durationMs)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(positionMs.toFloat(), 0f..durationMs.toFloat().coerceAtLeast(1f))
                    setProgress { seek(it.toLong()); true }
                }
                .pointerInput(durationMs) { detectTapGestures { seek(at(it.x, size.width)) } }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = at(it.x, size.width) },
                        onDragEnd = { dragged?.let(seek); dragged = null },
                        onDragCancel = { dragged = null },
                    ) { change, _ -> dragged = at(change.position.x, size.width) }
                },
        ) { drawBar(durationMs, shown, heard, starts) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(clock(shown), style = MaterialTheme.typography.labelMedium)
            Text(
                dragged?.let { (if (it < positionMs) "−" else "+") + clock(abs(it - positionMs)) } ?: note,
                Modifier.weight(1f), textAlign = TextAlign.Center,
                style = if (dragged != null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                color = if (dragged != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(clock(durationMs), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun DrawScope.drawBar(durationMs: Long, positionMs: Long, heard: List<Span>, starts: List<Long>) {
    if (durationMs <= 0) return
    fun x(ms: Long) = (ms.toFloat() / durationMs * size.width).coerceIn(0f, size.width)
    val high = 8.dp.toPx()
    val top = (size.height - high) / 2
    val round = Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + high, CornerRadius(2.dp.toPx()))) }
    clipPath(round) {
        drawRect(Palette.Line, Offset(0f, top), Size(size.width, high))
        // At least a pixel or so, or a few minutes of a long book would not show.
        heard.forEach { drawRect(Tone.Good.strong, Offset(x(it.from), top), Size((x(it.to) - x(it.from)).coerceAtLeast(1.5.dp.toPx()), high)) }
        // A book with very many parts would be more marks than line.
        val mark = 2.dp.toPx()
        if (starts.size * 3 * mark < size.width) starts.filter { it > 0 }.forEach { drawRect(Color.White, Offset(x(it) - mark / 2, top), Size(mark, high)) }
    }
    val stop = 11.dp.toPx()
    drawStop(x(positionMs).coerceIn(stop, size.width - stop), size.height / 2, 11f)
}
