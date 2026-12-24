package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.audiobooks.R
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Library
import io.github.tomasmendes94.everything.feature.audiobooks.library.LibraryState
import kotlinx.coroutines.launch

@Composable
fun BooksScreen(
    library: Library,
    player: Player,
    onChooseFolder: () -> Unit,
    onOrganise: () -> Unit,
    onOpen: (bookId: String) -> Unit,
    onBack: () -> Unit,
) {
    val found by library.state.collectAsStateWithLifecycle()
    val state by player.state.collectAsStateWithLifecycle()
    val all by player.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.problem) {
        val problem = state.problem ?: return@LaunchedEffect
        snackbar.showSnackbar(problem.text)
        player.forgetProblem()
    }
    val ready = found as? LibraryState.Ready
    var query by rememberSaveable { mutableStateOf("") }

    TScreen(
        "Audiobooks", Tint.Audiobooks, onBack,
        subtitle = ready?.let { if (it.scanning) "Looking for books…" else if (it.books.size == 1) "1 book" else "${it.books.size} books" },
        actions = { if (ready != null) BooksMenu(onOrganise, onChooseFolder, onRescan = { scope.launch { library.rescan() } }) },
        snackbar = snackbar,
        bottomBar = { state.book?.let { MiniPlayer(player, state, it, all?.get(it.id) ?: BookProgress(), onOpen = { onOpen(it.id) }) } },
        header = if (ready?.books.isNullOrEmpty()) null else ({ SearchField(query) { query = it } }),
    ) {
        val progress = all
        when (val library = found) {
            LibraryState.NoFolder -> Explain(
                "Where are your audiobooks?", "Choose the folder they are in. T reads it, and keeps your place in every book on this device.",
                "Choose folder", onChooseFolder,
            )
            LibraryState.NoAccess -> Explain(
                "T cannot open your audiobook folder", "It was moved or deleted, or Android no longer lets T in. Your place in every book is still there. Choose the folder again to go on.",
                "Choose folder", onChooseFolder,
            )
            is LibraryState.Ready -> when {
                library.books.isEmpty() && library.scanning -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(24.dp))
                library.books.isEmpty() -> Explain("No audiobooks here", "T found no audio files in “${library.folder}”.", "Choose another folder", onChooseFolder)
                progress != null -> BookGrid(library.books, query, progress, state, player, onOpen)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) = TTextField(
    query, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    placeholder = { Text("Search audiobooks") },
    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
    trailingIcon = {
        if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Clear, contentDescription = "Clear search") }
    },
    singleLine = true,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
)

@Composable
private fun BooksMenu(onOrganise: () -> Unit, onChooseFolder: () -> Unit, onRescan: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            fun choose(action: () -> Unit): () -> Unit = { open = false; action() }
            DropdownMenuItem({ Text("Organise") }, choose(onOrganise))
            DropdownMenuItem({ Text("Change folder") }, choose(onChooseFolder))
            DropdownMenuItem({ Text("Rescan") }, choose(onRescan))
        }
    }
}

@Composable
private fun Explain(title: String, body: String, action: String, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 460.dp).padding(horizontal = 24.dp, vertical = 48.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            IconBadge(painterResource(R.drawable.ic_headphones), Tone.Amber, size = 72.dp)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun BookGrid(
    books: List<Audiobook>, query: String, progress: Map<String, BookProgress>, state: PlayerState, player: Player, onOpen: (String) -> Unit,
) {
    val current = (state.book ?: books.lastPlayed(progress))?.id
    // Only again when you start another book, not every second that one plays.
    val order = remember(books, current, progress.mapValues { it.value.finished }) { books.inOrder(progress, current) }
    val shown = remember(order, query) { order.matching(query) }
    if (shown.isEmpty()) {
        Text("No audiobooks match your search.", Modifier.fillMaxWidth().padding(24.dp), MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        return
    }
    // From the top for every other search, but where you were when you come back from a book.
    val scroll = rememberSaveable(query, saver = LazyGridState.Saver) { LazyGridState() }
    LazyVerticalGrid(
        GridCells.Adaptive(330.dp), state = scroll, contentPadding = PaddingValues(16.dp, 20.dp, 16.dp, 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(shown, key = { it.id }, span = { GridItemSpan(if (it.id == current) maxLineSpan else 1) }) { book ->
            val playing = state.playing && state.book?.id == book.id
            BookTile(book, progress[book.id] ?: BookProgress(), big = book.id == current, playing, onToggle = { player.toggle(book.id) }, onOpen = { onOpen(book.id) })
        }
    }
}

@Composable
private fun BookTile(book: Audiobook, progress: BookProgress, big: Boolean, playing: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(onOpen, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = if (big) Tone.Amber.soft.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Cover(book, if (big) 116.dp else 76.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(book.title, style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(bookLine(book, progress), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            if (big) PlayButton(playing, 56.dp, onToggle)
        }
    }
}

/** "4 h 10 min left · 34% heard" */
internal fun bookLine(book: Audiobook, progress: BookProgress): String {
    val heard = (book.heardShare(progress) * 100).toInt()
    return if (progress.playedAt == 0L && progress.positionMs == 0L) spoken(book.durationMs) else "${book.leftText(progress)} · $heard% heard"
}

@Composable
private fun MiniPlayer(player: Player, state: PlayerState, book: Audiobook, progress: BookProgress, onOpen: () -> Unit) {
    Surface(onOpen, Modifier.fillMaxWidth(), color = Tone.Amber.soft) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = { if (book.durationMs == 0L) 0f else progress.positionMs.toFloat() / book.durationMs },
                Modifier.fillMaxWidth(), color = Tone.Amber.strong, trackColor = Tone.Amber.soft, drawStopIndicator = {},
            )
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Cover(book, 48.dp)
                TwoLines(book.title, "${clock(progress.positionMs)} · ${book.leftText(progress)}")
                PlayButton(state.playing, 48.dp) { player.toggle(book.id) }
            }
        }
    }
}
