package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.drawStop
import io.github.tomasmendes94.everything.feature.audiobooks.R
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Chapter
import kotlin.math.roundToInt

/** Play and pause in a row of a list. */
@Composable
internal fun PlayIcon(book: Audiobook, playing: Boolean, onClick: () -> Unit) =
    IconAction(if (playing) TIcons.Pause else TIcons.Play, (if (playing) "Pause " else "Play ") + book.title, onClick, tint = MaterialTheme.colorScheme.primary)

/** Back and forward by chapter and by seconds, with play in the middle. */
@Composable
internal fun PlayRow(player: Player, book: Audiobook, parts: List<Chapter>, positionMs: Long, playing: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), if (parts.isEmpty()) Arrangement.SpaceEvenly else Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (parts.isNotEmpty()) RowIcon(TIcons.ChapterBack, "Previous chapter") { player.seek(book.id, parts.previousFrom(positionMs)) }
        SkipButton(R.drawable.ic_skip_back, "15", "Back 15 seconds") { player.skip(book.id, SKIP_BACK_MS) }
        FilledIconButton({ player.toggle(book.id) }, Modifier.size(76.dp)) {
            TIcon(if (playing) TIcons.Pause else TIcons.Play, if (playing) "Pause" else "Play", Modifier.size(35.dp))
        }
        SkipButton(R.drawable.ic_skip_forward, "30", "Forward 30 seconds") { player.skip(book.id, SKIP_FORWARD_MS) }
        if (parts.isNotEmpty()) {
            val next = parts.nextFrom(positionMs)
            RowIcon(TIcons.ChapterNext, "Next chapter", enabled = next != null) { next?.let { player.seek(book.id, it) } }
        }
    }
}

@Composable
private fun RowIcon(@DrawableRes icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp), enabled) {
    TIcon(icon, description, Modifier.size(28.dp), tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SkipButton(@DrawableRes icon: Int, seconds: String, description: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(52.dp)) {
    Box(contentAlignment = Alignment.Center) {
        TIcon(icon, description, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        // The middle of the arrow is a little below the middle of the icon. The seconds have to stay inside it, also with large text.
        val size = with(LocalDensity.current) { 14.dp.toSp() }
        Text(
            seconds, Modifier.padding(top = 3.dp).clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = size, lineHeight = size),
        )
    }
}

/** After a jump: the way back. */
@Composable
internal fun JumpBackRow(jump: Jump, onBack: () -> Unit, onForget: () -> Unit, modifier: Modifier = Modifier) = Note(Tone.Good, modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { LinkButton("Back to ${clock(jump.origin)}", onBack, goes = false, icon = TIcons.Undo) }
        IconAction(TIcons.Close, "Stay here", onForget)
    }
}

@Composable
internal fun SpeedButton(speed: Float, onSpeed: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LinkButton("${speedText(speed)} speed", { open = true }, Modifier.semantics { contentDescription = "Speed ${speedText(speed)}" }, goes = false, icon = TIcons.Speed)
    if (open) SpeedDialog(speed, onSpeed, onDismiss = { open = false })
}

@Composable
private fun SpeedDialog(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    // In steps of 0.05, counted as whole numbers so that 1.1 stays 1.1.
    var steps by remember { mutableIntStateOf((speed * 20).roundToInt()) }
    fun choose(new: Int) {
        steps = new.coerceIn(16, 60)
        onSpeed(steps / 20f)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Speed of this book") },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    TextButton(onClick = { choose(steps - 1) }, Modifier.semantics { contentDescription = "Slower" }) { Text("−", style = MaterialTheme.typography.headlineMedium) }
                    Text(speedText(steps / 20f), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.headlineMedium)
                    TextButton(onClick = { choose(steps + 1) }, Modifier.semantics { contentDescription = "Faster" }) { Text("+", style = MaterialTheme.typography.headlineMedium) }
                }
                SpeedScale(steps, onChange = { steps = it }, onDone = { choose(steps) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(20, 25, 30, 35, 40).forEach { ChoiceChip(steps == it, onClick = { choose(it) }, speedText(it / 20f)) }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedScale(steps: Int, onChange: (Int) -> Unit, onDone: () -> Unit) = Slider(
    steps.toFloat(), { onChange(it.roundToInt()) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Speed" },
    onValueChangeFinished = onDone, valueRange = 16f..60f,
    thumb = { Canvas(Modifier.size(22.dp)) { drawStop(size.width / 2, size.height / 2, 11f) } },
    track = {
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val round = CornerRadius(2.dp.toPx())
            drawRoundRect(Palette.Line, cornerRadius = round)
            drawRoundRect(Tone.Good.strong, size = Size(size.width * (steps - 16) / 44f, size.height), cornerRadius = round)
        }
    },
)

/** The timer is for what plays, not for a book you only look at: then it is not [enabled]. */
@Composable
internal fun SleepButton(leftMs: Long?, enabled: Boolean, onMinutes: (Int?) -> Unit, onEndOfChapter: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        LinkButton(
            leftMs?.let(::clock) ?: "Sleep timer", { open = true }, Modifier.semantics { if (leftMs != null) contentDescription = "Sleep timer, ${clock(leftMs)}" },
            goes = false, icon = TIcons.Sleep, enabled = enabled,
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            fun choose(action: () -> Unit): () -> Unit = { open = false; action() }
            if (leftMs != null) DropdownMenuItem({ Text("Turn off") }, choose { onMinutes(null) })
            listOf(15, 30, 45, 60).forEach { DropdownMenuItem({ Text("$it minutes") }, choose { onMinutes(it) }) }
            DropdownMenuItem({ Text("End of the chapter") }, choose(onEndOfChapter))
        }
    }
}
