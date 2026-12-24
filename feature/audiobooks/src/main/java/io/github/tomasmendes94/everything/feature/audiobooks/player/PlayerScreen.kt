package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.NoticeCard
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Chapter
import io.github.tomasmendes94.everything.feature.audiobooks.library.Library
import io.github.tomasmendes94.everything.feature.audiobooks.library.LibraryState

/** One book. Opening it does not load it: what is playing goes on until you press play here. */
@Composable
fun PlayerScreen(library: Library, player: Player, bookId: String, onBack: () -> Unit) {
    val state by player.state.collectAsStateWithLifecycle()
    val all by player.progress.collectAsStateWithLifecycle()
    val books by library.state.collectAsStateWithLifecycle()
    // While the library looks again, the book that plays is still there.
    val book = (books as? LibraryState.Ready)?.books?.firstOrNull { it.id == bookId } ?: state.book?.takeIf { it.id == bookId }
    val progress = all?.let { it[bookId] ?: BookProgress() }

    TScreen("Audiobook", Tint.Audiobooks, onBack) {
        when {
            book == null -> Text(
                "This book is not in your audiobook folder now. T still knows where you were in it.",
                Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            progress != null -> BookPanes(player, state, book, progress)
        }
    }
}

@Composable
private fun BookPanes(player: Player, state: PlayerState, book: Audiobook, progress: BookProgress) {
    val parts = remember(book) { book.parts() }
    var heardTab by rememberSaveable { mutableStateOf(false) }
    val showHeard = heardTab || parts.isEmpty()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        fun LazyListScope.lists() {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (parts.isNotEmpty()) ChoiceChip(!showHeard, onClick = { heardTab = false }, "Chapters")
                    ChoiceChip(showHeard, onClick = { heardTab = true }, "What you heard")
                }
            }
            if (showHeard) heardLists(progress, onSeek = { player.seek(book.id, it) })
            else chapterList(parts, progress.positionMs, onSeek = { player.seek(book.id, it) })
        }
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BookControls(player, state, book, progress, coverSize = minOf(this@BoxWithConstraints.maxHeight * 0.45f, 360.dp))
                }
                // Two rows above the current chapter, so that you see where you are.
                val list = rememberLazyListState(if (showHeard) 0 else (parts.indexAt(progress.positionMs) - 1).coerceAtLeast(0))
                LazyColumn(Modifier.weight(1f), list, PaddingValues(start = 8.dp, top = 20.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { lists() }
            }
        } else {
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                LazyColumn(Modifier.widthIn(max = FORM_WIDTH), contentPadding = PaddingValues(16.dp, 20.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BookControls(player, state, book, progress, coverSize = minOf(this@BoxWithConstraints.maxWidth * 0.62f, 300.dp))
                        }
                    }
                    lists()
                }
            }
        }
    }
}

@Composable
private fun BookControls(player: Player, state: PlayerState, book: Audiobook, progress: BookProgress, coverSize: Dp) {
    val loaded = state.book?.id == book.id
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Cover(book, coverSize)
    Text(
        book.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        maxLines = 3, overflow = TextOverflow.Ellipsis,
    )
    book.author?.let { Text(it, color = quiet, textAlign = TextAlign.Center) }
    val parts = remember(book) { book.parts() }
    parts.getOrNull(parts.indexAt(progress.positionMs))?.let {
        Text(it.title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    state.problem?.takeIf { it.bookId == book.id }?.let {
        NoticeCard("This book stopped", it.text, "Try again", onAction = { player.play(book.id) }, Modifier.padding(top = 12.dp))
    }
    HeardBar(book.durationMs, progress.positionMs, progress.heardNow, onSeek = { player.seek(book.id, it) })
    Text(
        listOf(book.leftText(progress), "${(book.heardShare(progress) * 100).toInt()}% heard").joinToString(" · "),
        Modifier.padding(top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = quiet,
    )
    PlayRow(player, book, progress.positionMs, playing = loaded && state.playing)
    progress.jump?.let { jump ->
        Box(Modifier.padding(top = 14.dp).widthIn(max = 400.dp)) {
            JumpBackRow(jump, onBack = { player.jumpBack(book.id) }, onForget = { player.forgetJump(book.id) })
        }
    }
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SpeedButton(progress.speed, onSpeed = { player.setSpeed(book.id, it) })
        // The timer is for what plays, not for a book you only look at.
        if (loaded) SleepButton(state.sleep?.leftMs(progress), onMinutes = player::sleepAfter, onEndOfChapter = player::sleepAtEndOfChapter)
    }
}

private fun LazyListScope.chapterList(parts: List<Chapter>, positionMs: Long, onSeek: (Long) -> Unit) {
    val current = parts.indexAt(positionMs)
    itemsIndexed(parts) { index, part ->
        GroupRow(groupShape(index, parts.size), onClick = { onSeek(part.startMs) }, color = if (index == current) Tone.Amber.soft else MaterialTheme.colorScheme.surfaceContainer) {
            TwoLines(part.title, if (index == current) "You are here" else null, maxLines = 2)
            Text(clock(part.startMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.heardLists(progress: BookProgress, onSeek: (Long) -> Unit) {
    val stretches = (progress.stretches + listOfNotNull(progress.running?.takeIf { it.length >= SHORTEST_MS })).asReversed()
    if (stretches.isEmpty()) {
        item { Text("Nothing yet. Each time you listen without a pause or a jump gets a line here.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    itemsIndexed(stretches) { index, stretch ->
        GroupRow(groupShape(index, stretches.size), onClick = null) {
            val now = stretch.at == progress.running?.at
            TwoLines("${clock(stretch.from)} to ${clock(stretch.to)}", "${if (now) "Now" else dayAndTime(stretch.at)} · ${spoken(stretch.length)}")
            if (!now) TextButton(onClick = { onSeek(stretch.to) }, Modifier.semantics { contentDescription = "Go to the end of this, ${clock(stretch.to)}" }) { Text("Go to the end") }
        }
    }
    val gaps = progress.heardNow.gaps()
    if (gaps.isEmpty()) return
    item { SectionHeader("Not heard") }
    itemsIndexed(gaps) { index, gap ->
        GroupRow(groupShape(index, gaps.size), onClick = { onSeek(gap.from) }) {
            TwoLines("${clock(gap.from)} to ${clock(gap.to)}", spoken(gap.length))
        }
    }
}
