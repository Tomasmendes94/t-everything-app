package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.audiobooks.R
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import kotlin.math.roundToInt

@Composable
internal fun PlayButton(playing: Boolean, size: Dp, onClick: () -> Unit) = FilledIconButton(onClick, Modifier.size(size)) {
    Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play), contentDescription = if (playing) "Pause" else "Play", Modifier.size(size * 0.55f))
}

/** Back and forward by chapter and by seconds, with play in the middle. */
@Composable
internal fun PlayRow(player: Player, book: Audiobook, positionMs: Long, playing: Boolean) {
    val parts = remember(book) { book.parts() }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        if (parts.isNotEmpty()) RowIcon(R.drawable.ic_previous, "Previous chapter") { player.seek(book.id, parts.previousFrom(positionMs)) }
        SkipButton(R.drawable.ic_skip_back, "15", "Back 15 seconds") { player.skip(book.id, SKIP_BACK_MS) }
        PlayButton(playing, 76.dp) { player.toggle(book.id) }
        SkipButton(R.drawable.ic_skip_forward, "30", "Forward 30 seconds") { player.skip(book.id, SKIP_FORWARD_MS) }
        if (parts.isNotEmpty()) {
            val next = parts.nextFrom(positionMs)
            RowIcon(R.drawable.ic_next, "Next chapter", enabled = next != null) { next?.let { player.seek(book.id, it) } }
        }
    }
}

@Composable
private fun RowIcon(@DrawableRes icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) {
    Icon(painterResource(icon), description, Modifier.size(30.dp))
}

@Composable
private fun SkipButton(@DrawableRes icon: Int, seconds: String, description: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(60.dp)) {
    Box(contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), description, Modifier.size(48.dp))
        // The middle of the arrow is a little below the middle of the icon.
        Text(seconds, Modifier.padding(top = 4.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp))
    }
}

/** After a jump: the way back. */
@Composable
internal fun JumpBackRow(jump: Jump, onBack: () -> Unit, onForget: () -> Unit) {
    GroupRow(CircleShape, onClick = onBack, color = Tone.Amber.soft) {
        Icon(painterResource(R.drawable.ic_skip_back), contentDescription = null, tint = Tone.Amber.ink)
        Text("Back to ${clock(jump.origin)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Tone.Amber.ink)
        IconButton(onClick = onForget) { Icon(Icons.Default.Close, contentDescription = "Stay here", tint = Tone.Amber.ink) }
    }
}

@Composable
internal fun SpeedButton(speed: Float, onSpeed: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { open = true }, Modifier.semantics { contentDescription = "Speed ${speedText(speed)}" }) {
        Icon(painterResource(R.drawable.ic_speed), contentDescription = null, Modifier.padding(end = 6.dp).size(20.dp))
        Text(speedText(speed))
    }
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
                Slider(
                    steps.toFloat(), onValueChange = { steps = it.roundToInt() }, onValueChangeFinished = { choose(steps) },
                    valueRange = 16f..60f, modifier = Modifier.semantics { contentDescription = "Speed" },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(20, 25, 30, 35, 40).forEach { ChoiceChip(steps == it, onClick = { choose(it) }, speedText(it / 20f)) }
                }
            }
        },
    )
}

@Composable
internal fun SleepButton(leftMs: Long?, onMinutes: (Int?) -> Unit, onEndOfChapter: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_bedtime), contentDescription = "Sleep timer", Modifier.padding(end = 6.dp).size(20.dp))
            Text(leftMs?.let(::clock) ?: "Sleep")
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            fun choose(action: () -> Unit): () -> Unit = { open = false; action() }
            if (leftMs != null) DropdownMenuItem({ Text("Turn off") }, choose { onMinutes(null) })
            listOf(15, 30, 45, 60).forEach { DropdownMenuItem({ Text("$it minutes") }, choose { onMinutes(it) }) }
            DropdownMenuItem({ Text("End of the chapter") }, choose(onEndOfChapter))
        }
    }
}
