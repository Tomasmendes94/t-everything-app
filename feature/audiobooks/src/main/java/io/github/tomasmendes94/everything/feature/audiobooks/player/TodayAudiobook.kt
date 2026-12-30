package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.audiobooks.R
import io.github.tomasmendes94.everything.feature.audiobooks.library.Library
import io.github.tomasmendes94.everything.feature.audiobooks.library.LibraryState
import androidx.compose.ui.unit.dp

/** The book you are in, to go on with it in one tap. */
@Composable
fun TodayAudiobook(library: Library, player: Player, withCover: Boolean, onOpenAll: () -> Unit, onOpen: (String) -> Unit) {
    val found by library.state.collectAsStateWithLifecycle()
    val state by player.state.collectAsStateWithLifecycle()
    val all by player.progress.collectAsStateWithLifecycle()
    val progress = all ?: return
    val books = (found as? LibraryState.Ready)?.books.orEmpty()
    val book = state.book ?: books.lastPlayed(progress)

    Column {
        SectionHeader("Audiobooks", action = "All audiobooks".takeIf { books.isNotEmpty() }, onAction = onOpenAll)
        if (book != null) {
            GroupRow(MaterialTheme.shapes.medium, onClick = { onOpen(book.id) }) {
                if (withCover) Cover(book, 64.dp)
                TwoLines(book.title, state.problem?.takeIf { it.bookId == book.id }?.text ?: (progress[book.id] ?: BookProgress()).let(book::leftText))
                PlayButton(state.playing && state.book?.id == book.id, 48.dp) { player.toggle(book.id) }
            }
        } else {
            val line = when (val library = found) {
                LibraryState.NoFolder -> "Choose your audiobook folder"
                LibraryState.NoAccess -> "T cannot open your audiobook folder"
                is LibraryState.Ready -> if (library.books.isNotEmpty()) "Choose a book to listen to" else if (library.scanning) "Looking for books…" else "No audiobooks found"
            }
            GroupRow(groupShape(0, 1), onClick = onOpenAll) {
                IconBadge(painterResource(R.drawable.ic_headphones), Tone.Amber)
                TwoLines(line, null)
            }
        }
    }
}

@Composable
internal fun audiobookLine(library: Library, player: Player, route: (String) -> String): Line? {
    val found by library.state.collectAsStateWithLifecycle()
    val state by player.state.collectAsStateWithLifecycle()
    val progress = player.progress.collectAsStateWithLifecycle().value ?: return null
    val book = state.book ?: (found as? LibraryState.Ready)?.books.orEmpty().lastPlayed(progress) ?: return Line("Choose a book to listen to")
    if (state.playing) return Line("Playing: ${book.title}", isNeeded = true, route(book.id))
    return Line("${book.title} · ${(progress[book.id] ?: BookProgress()).let(book::leftText)}", route = route(book.id))
}
