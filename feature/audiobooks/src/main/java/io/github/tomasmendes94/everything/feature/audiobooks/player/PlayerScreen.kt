package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TPage
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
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

    TPage {
        Column(Modifier.fillMaxSize()) {
            // As the sky of the drawing below it.
            Row(
                Modifier.fillMaxWidth().background(Palette.Sky).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .heightIn(min = 48.dp).padding(start = 4.dp, end = GUTTER),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                IconAction(TIcons.Back, "Back", onBack)
                Text("Audiobook", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                when {
                    book == null -> Text(
                        "This book is not in your audiobook folder now. T still knows where you were in it.",
                        Modifier.padding(horizontal = GUTTER, vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    progress != null -> BookPanes(player, state, book, progress)
                }
            }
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
                if (parts.isEmpty()) Column(listWidth) { SectionHeader("What you heard") }
                else SegmentedTabs(listOf("Chapters", "What you heard"), if (showHeard) 1 else 0, onSelect = { heardTab = it == 1 }, listWidth)
            }
            if (showHeard) heardLists(progress, onSeek = { player.seek(book.id, it) })
            else chapterList(parts, progress.positionMs, onSeek = { player.seek(book.id, it) })
        }
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(book, minOf(this@BoxWithConstraints.maxHeight * 0.45f, 360.dp))
                    BookControls(player, state, book, parts, progress)
                }
                // Two rows above the current chapter, so that you see where you are.
                val list = rememberLazyListState(if (showHeard) 0 else (parts.indexAt(progress.positionMs) - 1).coerceAtLeast(0))
                LazyColumn(Modifier.weight(1f), list, PaddingValues(top = 12.dp, bottom = 24.dp)) { lists() }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                item { CoverBand(book, 200.dp) }
                item { Column(listWidth, horizontalAlignment = Alignment.CenterHorizontally) { BookControls(player, state, book, parts, progress) } }
                lists()
            }
        }
    }
}

private val listWidth = Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = GUTTER)

@Composable
private fun BookControls(player: Player, state: PlayerState, book: Audiobook, parts: List<Chapter>, progress: BookProgress) {
    val loaded = state.book?.id == book.id
    Text(
        book.title, Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center,
        maxLines = 3, overflow = TextOverflow.Ellipsis,
    )
    Text(
        listOfNotNull(book.author, parts.partOfAll(progress.positionMs)).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
    )
    state.problem?.takeIf { it.bookId == book.id }?.let {
        Note(Tone.Bad, it.text, Modifier.padding(top = 12.dp), title = "This book stopped", action = "Try again", onAction = { player.play(book.id) })
    }
    HeardBar(
        book.durationMs, progress.positionMs, progress.heardNow, remember(parts) { parts.map { it.startMs } },
        note = "${book.leftText(progress)} · ${(book.heardShare(progress) * 100).toInt()}% heard", onSeek = { player.seek(book.id, it) },
    )
    PlayRow(player, book, parts, progress.positionMs, playing = loaded && state.playing)
    progress.jump?.let { jump ->
        JumpBackRow(jump, onBack = { player.jumpBack(book.id) }, onForget = { player.forgetJump(book.id) }, Modifier.padding(vertical = 6.dp))
    }
    FlowRow(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
        SpeedButton(progress.speed, onSpeed = { player.setSpeed(book.id, it) })
        SleepButton(state.sleep?.leftMs(progress).takeIf { loaded }, loaded, onMinutes = player::sleepAfter, onEndOfChapter = player::sleepAtEndOfChapter)
    }
}

private fun LazyListScope.chapterList(parts: List<Chapter>, positionMs: Long, onSeek: (Long) -> Unit) {
    val current = parts.indexAt(positionMs)
    itemsIndexed(parts) { index, part ->
        val here = index == current
        CompositionLocalProvider(LocalContentColor provides if (here) Tone.Good.ink else MaterialTheme.colorScheme.onSurface) {
            TRow({ onSeek(part.startMs) }, if (here) listWidth.background(Tone.Good.soft) else listWidth, line = index > 0) {
                if (here) TIcon(TIcons.Sound, "You are here", Modifier.padding(start = 12.dp))
                Text(
                    part.title, Modifier.weight(1f).padding(start = if (here) 0.dp else 6.dp), style = if (here) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(clock(part.startMs), Modifier.padding(end = if (here) 12.dp else 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun LazyListScope.heardLists(progress: BookProgress, onSeek: (Long) -> Unit) {
    val stretches = (progress.stretches + listOfNotNull(progress.running?.takeIf { it.length >= SHORTEST_MS })).asReversed()
    if (stretches.isEmpty()) {
        item { Text("Nothing yet. Each time you listen without a pause or a jump gets a line here.", listWidth.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    itemsIndexed(stretches) { index, stretch ->
        TRow(modifier = listWidth, line = index > 0) {
            val now = stretch.at == progress.running?.at
            TwoLines("${clock(stretch.from)} to ${clock(stretch.to)}", "${if (now) "Now" else dayAndTime(stretch.at)} · ${spoken(stretch.length)}")
            if (!now) LinkButton(
                "Go to the end", { onSeek(stretch.to) }, Modifier.semantics { contentDescription = "Go to the end of this, ${clock(stretch.to)}" }, goes = false,
            )
        }
    }
    val gaps = progress.heardNow.gaps()
    if (gaps.isEmpty()) return
    item { Column(listWidth) { SectionHeader("Not heard") } }
    items(gaps) { gap ->
        TRow({ onSeek(gap.from) }, listWidth) {
            TwoLines("${clock(gap.from)} to ${clock(gap.to)}", spoken(gap.length))
            Go()
        }
    }
}
