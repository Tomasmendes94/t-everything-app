package io.github.tomasmendes94.everything.feature.books.reader

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Scale
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.books.store.Book
import io.github.tomasmendes94.everything.feature.books.store.BookException
import io.github.tomasmendes94.everything.feature.books.store.BookStore
import io.github.tomasmendes94.everything.feature.books.store.FileState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Keep a multi-file import going across rotation, including the remaining files after an error.
private class Shelf : ViewModel() {
    val snackbar = SnackbarHostState()
    var adding by mutableStateOf(false)

    fun add(store: BookStore, files: List<Uri>) = viewModelScope.launch {
        adding = true
        try {
            for (file in files) attempt { store.add(file) }
        } finally {
            adding = false
        }
    }

    fun remove(store: BookStore, book: Book, everywhere: Boolean) = viewModelScope.launch {
        attempt { if (everywhere) store.delete(book.id) else store.removeFromDevice(book.id) }
    }

    private suspend fun attempt(action: suspend () -> Unit) {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            viewModelScope.launch {
                snackbar.showSnackbar((e as? BookException)?.message ?: "T couldn't update your books. Try again.")
            }
        }
    }
}

@Composable
fun ShelfScreen(store: BookStore, onBack: () -> Unit) {
    val shelf = viewModel { Shelf() }
    val books by store.books.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) shelf.add(store, it)
    }
    var deleting by remember { mutableStateOf<Book?>(null) }

    fun open(book: Book) = context.startActivity(ReaderActivity.intent(context, book.id))

    @Composable
    fun menu(book: Book) = BookMenu(book, remove = { shelf.remove(store, book, false) }, delete = { deleting = book })

    fun pick() = picker.launch(arrayOf("application/epub+zip", "application/pdf"))

    val list = books
    TScreen("Books", onBack, scene = Scene.BOOKS, snackbar = shelf.snackbar, actions = {
        // An empty shelf has its own button.
        if (!list.isNullOrEmpty()) {
            LinkButton("Add", ::pick, Modifier.semantics { contentDescription = "Add books" }, goes = false, icon = TIcons.Add, enabled = !shelf.adding)
        }
    }) {
        Column {
            if (shelf.adding) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (list == null) {
                Text(
                    "Your books will appear here when you're signed in.", Modifier.padding(horizontal = GUTTER, vertical = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (list.isEmpty()) {
                EmptyShelf(canAdd = !shelf.adding, ::pick)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(148.dp), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val recent = list.first()
                    item(key = recent.id, span = { GridItemSpan(maxLineSpan) }) {
                        LeadBook(recent, onOpen = { open(recent) }) { menu(recent) }
                    }
                    if (list.size > 1) item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            Rule()
                            SectionHeader("More books")
                        }
                    }
                    items(list.drop(1), key = { it.id }) { book -> ShelfBook(book, onOpen = { open(book) }) { menu(book) } }
                }
            }
        }
    }
    deleting?.let { book ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete everywhere?") },
            text = { Text("This removes “${book.title}” and your reading place from all your devices.") },
            dismissButton = { QuietButton("Cancel", { deleting = null }) },
            confirmButton = {
                DangerButton({ deleting = null; shelf.remove(store, book, true) }) { Text("Delete everywhere") }
            },
        )
    }
}

@Composable
private fun BookMenu(book: Book, remove: () -> Unit, delete: () -> Unit) {
    var expanded by remember(book.id) { mutableStateOf(false) }
    Box {
        IconAction(TIcons.More, "Options for ${book.title}", { expanded = true })
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            if (book.file == FileState.Here) {
                DropdownMenuItem(text = { Text("Remove from this device") }, onClick = { expanded = false; remove() })
            }
            DropdownMenuItem(text = { Text("Delete everywhere", color = MaterialTheme.colorScheme.error) }, onClick = { expanded = false; delete() })
        }
    }
}

@Composable
private fun EmptyShelf(canAdd: Boolean, onAdd: () -> Unit) = SheetColumn {
    TIcon(TIcons.Book, null, Modifier.padding(top = 32.dp, bottom = 8.dp))
    Text("Add your first book", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text("Choose an EPUB or PDF. Your books and reading places sync across your devices.", Modifier.padding(bottom = 10.dp))
    PrimaryButton(onAdd, Modifier.fillMaxWidth(), enabled = canAdd) {
        ButtonIcon(TIcons.Add)
        Text("Add EPUB or PDF")
    }
    Rule(Modifier.padding(top = 28.dp, bottom = 8.dp))
    Text("From Google Play Books", style = MaterialTheme.typography.titleMedium)
    Quiet("On play.google.com, open Library & devices, then Books. Export a book and choose the downloaded file here.")
}

/** The book you read last, to go on with it. */
@Composable
private fun LeadBook(book: Book, onOpen: () -> Unit, menu: @Composable () -> Unit) = Column {
    SectionHeader(if (book.progress == null) "Recently added" else "Continue")
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        BookCover(book, Modifier.width(122.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(book.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                menu()
            }
            Quiet(listOfNotNull(book.author, book.format.name).joinToString(" · "), maxLines = 3)
            book.progress?.let { Scale(it.toFloat(), Tone.Navy, marks = emptyList()) }
            Quiet(readText(book))
            Availability(book)
            PrimaryButton(onOpen, Modifier.padding(top = 8.dp)) {
                ButtonIcon(TIcons.Book)
                Text(if (book.progress == null) "Start reading" else "Continue reading")
            }
        }
    }
}

@Composable
private fun ShelfBook(book: Book, onOpen: () -> Unit, menu: @Composable () -> Unit) = Column(Modifier.clickable(onClick = onOpen), Arrangement.spacedBy(4.dp)) {
    BookCover(book, Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(book.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        menu()
    }
    Quiet(listOfNotNull(book.author, book.format.name).joinToString(" · "), maxLines = 2)
    Quiet(readText(book))
    Availability(book)
}

@Composable
private fun Quiet(text: String, maxLines: Int = Int.MAX_VALUE) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun TodayBook(store: BookStore, most: Int, onOpenAll: () -> Unit) {
    val books by store.books.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    Column {
        SectionHeader("Books", "All books", onAction = onOpenAll)
        books.orEmpty().take(most).forEachIndexed { index, book ->
            TRow({ context.startActivity(ReaderActivity.intent(context, book.id)) }, line = index > 0) {
                BookCover(book, Modifier.width(46.dp))
                TwoLines(book.title, listOfNotNull(book.author, readText(book), whereText(book.file).takeIf { book.file != FileState.Here }).joinToString(" · "))
                Go()
            }
        }
        if (books?.isEmpty() == true) TRow(onOpenAll, line = false) {
            TIcon(TIcons.Book, null)
            TwoLines("No books yet", null)
            Go()
        }
    }
}

/** A tap opens the shelf: the reader is not a screen of T's own navigation. */
@Composable
internal fun bookLine(store: BookStore): Line? =
    store.books.collectAsStateWithLifecycle(null).value?.let { books -> Line(books.firstOrNull()?.let { "${it.title} · ${readText(it)}" } ?: "No books yet") }
