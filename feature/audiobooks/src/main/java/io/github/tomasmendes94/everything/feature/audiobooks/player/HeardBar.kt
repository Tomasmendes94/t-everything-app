package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Tone

/** The whole book: what you heard in colour, what you did not soft, and where you are. Drag it, or tap a place. */
@Composable
internal fun HeardBar(durationMs: Long, positionMs: Long, heard: List<Span>, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dragged by remember(durationMs) { mutableStateOf<Long?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val shown = dragged ?: positionMs
    val line = MaterialTheme.colorScheme.onSurface
    fun at(x: Float, width: Int) = (x / width * durationMs).toLong().coerceIn(0, durationMs)

    Column(modifier.fillMaxWidth()) {
        Text(
            dragged?.let { clock(it) + (if (it < positionMs) "  −" else "  +") + clock(kotlin.math.abs(it - positionMs)) }.orEmpty(),
            Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.titleMedium,
        )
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
        ) { drawBar(durationMs, shown, heard, line) }
        Row(Modifier.fillMaxWidth()) {
            Text(clock(shown), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text(clock(durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun DrawScope.drawBar(durationMs: Long, positionMs: Long, heard: List<Span>, line: Color) {
    if (durationMs <= 0) return
    fun x(ms: Long) = (ms.toFloat() / durationMs * size.width).coerceIn(0f, size.width)
    val high = 16.dp.toPx()
    val top = (size.height - high) / 2
    val round = Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + high, CornerRadius(high / 2))) }
    clipPath(round) {
        drawRect(Tone.Amber.soft, Offset(0f, top), Size(size.width, high))
        // At least a pixel or so, or a few minutes of a long book would not show.
        heard.forEach { drawRect(Tone.Amber.strong, Offset(x(it.from), top), Size((x(it.to) - x(it.from)).coerceAtLeast(1.5.dp.toPx()), high)) }
    }
    val width = 5.dp.toPx()
    val tall = 32.dp.toPx()
    val left = (x(positionMs) - width / 2).coerceIn(0f, size.width - width)
    drawRoundRect(Color.White, Offset(left - width / 2, (size.height - tall) / 2), Size(width * 2, tall), CornerRadius(width))
    drawRoundRect(line, Offset(left, (size.height - tall) / 2), Size(width, tall), CornerRadius(width / 2))
}
