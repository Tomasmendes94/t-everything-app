package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Scale
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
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
        "Audiobooks", onBack, scene = Scene.AUDIOBOOKS,
        subtitle = ready?.let { if (it.scanning) "Looking for books…" else if (it.books.size == 1) "1 book" else "${it.books.size} books" },
        actions = { if (ready != null) BooksMenu(onOrganise, onChooseFolder, onRescan = { scope.launch { library.rescan() } }) },
        snackbar = snackbar,
        bottomBar = { state.book?.let { MiniPlayer(player, state, it, all?.get(it.id) ?: BookProgress(), onOpen = { onOpen(it.id) }) } },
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
                library.books.isEmpty() && library.scanning -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = GUTTER, vertical = 24.dp))
                library.books.isEmpty() -> Explain("No audiobooks here", "T found no audio files in “${library.folder}”.", "Choose another folder", onChooseFolder)
                progress != null -> Column {
                    SearchField(query) { query = it }
                    BookGrid(library.books, query, progress, state, player, onOpen)
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) = TTextField(
    query, onChange, Modifier.fillMaxWidth().padding(start = GUTTER, end = GUTTER, top = 18.dp, bottom = 8.dp),
    label = { Text("Search audiobooks") },
    placeholder = { Text("Title or author") },
    trailingIcon = {
        if (query.isNotEmpty()) IconAction(TIcons.Close, "Clear search", { onChange("") }) else TIcon(TIcons.Search, null, Modifier.padding(end = 10.dp))
    },
    singleLine = true,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
)

@Composable
private fun BooksMenu(onOrganise: () -> Unit, onChooseFolder: () -> Unit, onRescan: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(TIcons.More, "More", { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            fun choose(action: () -> Unit): () -> Unit = { open = false; action() }
            DropdownMenuItem({ Text("Organise") }, choose(onOrganise))
            DropdownMenuItem({ Text("Change folder") }, choose(onChooseFolder))
            DropdownMenuItem({ Text("Rescan") }, choose(onRescan))
        }
    }
}

@Composable
private fun Explain(title: String, body: String, action: String, onAction: () -> Unit) = SheetColumn {
    TIcon(TIcons.Headphones, null, Modifier.padding(top = 32.dp, bottom = 8.dp))
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text(body, Modifier.padding(bottom = 10.dp))
    PrimaryButton(onAction, Modifier.fillMaxWidth()) {
        ButtonIcon(TIcons.Folder)
        Text(action)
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
        Text("No audiobooks match your search.", Modifier.fillMaxWidth().padding(horizontal = GUTTER, vertical = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val lead = shown.firstOrNull { it.id == current }
    // From the top for every other search, but where you were when you come back from a book.
    val scroll = rememberSaveable(query, saver = LazyGridState.Saver) { LazyGridState() }
    LazyVerticalGrid(
        GridCells.Adaptive(330.dp), state = scroll, contentPadding = PaddingValues(GUTTER, 0.dp, GUTTER, 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (lead != null) {
            item(lead.id, span = { GridItemSpan(maxLineSpan) }) {
                LeadBook(lead, progress[lead.id] ?: BookProgress(), state.playing && state.book?.id == lead.id, onToggle = { player.toggle(lead.id) }, onOpen = { onOpen(lead.id) })
            }
            if (shown.size > 1) item("more", span = { GridItemSpan(maxLineSpan) }) { SectionHeader("More audiobooks") }
        }
        items(shown.filter { it !== lead }, key = { it.id }) { BookRow(it, progress[it.id] ?: BookProgress(), onOpen = { onOpen(it.id) }) }
    }
}

/** The book you are in, to go on with it from here. */
@Composable
private fun LeadBook(book: Audiobook, progress: BookProgress, playing: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) = Column {
    SectionHeader("Continue")
    TRow(onOpen) {
        Cover(book, 116.dp)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(book.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Quiet(listOfNotNull(book.author, book.chapterNow(progress)).joinToString(" · "))
            Scale(book.placeShare(progress), Tone.Good, Modifier.padding(vertical = 4.dp), marks = emptyList())
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Quiet(book.placeText(progress))
                PrimaryButton(onToggle) {
                    ButtonIcon(if (playing) TIcons.Pause else TIcons.Play)
                    Text(if (playing) "Pause" else "Play")
                }
            }
        }
    }
}

@Composable
private fun BookRow(book: Audiobook, progress: BookProgress, onOpen: () -> Unit) = TRow(onOpen) {
    Cover(book, 90.dp, Modifier.padding(vertical = 8.dp))
    Column(Modifier.weight(1f)) {
        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        book.author?.let { Quiet(it) }
        Quiet(book.chapterAndPlace(progress), Modifier.padding(top = 6.dp))
        if (progress.positionMs > 0 && !progress.finished) Scale(book.placeShare(progress), Tone.Good, marks = emptyList())
    }
    Go()
}

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)

private fun Audiobook.placeShare(progress: BookProgress) = if (durationMs == 0L) 0f else progress.positionMs.toFloat() / durationMs

@Composable
private fun MiniPlayer(player: Player, state: PlayerState, book: Audiobook, progress: BookProgress, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(onClick = onOpen).navigationBarsPadding()) {
        Rule()
        Scale(book.placeShare(progress), Tone.Good, Modifier.padding(start = GUTTER, end = GUTTER, top = 4.dp), marks = emptyList())
        Row(Modifier.padding(start = GUTTER, end = 8.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(book, 48.dp)
            TwoLines(book.title, "${clock(progress.positionMs)} · ${book.leftText(progress)}")
            PlayIcon(book, state.playing) { player.toggle(book.id) }
        }
    }
}
