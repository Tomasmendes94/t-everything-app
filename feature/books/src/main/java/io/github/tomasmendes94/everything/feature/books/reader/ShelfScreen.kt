package io.github.tomasmendes94.everything.feature.books.reader

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.feature.books.R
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

    TScreen("Books", Tint.Books, onBack, snackbar = shelf.snackbar, actions = {
        IconButton(
            enabled = books != null && !shelf.adding,
            onClick = { picker.launch(arrayOf("application/epub+zip", "application/pdf")) },
        ) { Icon(painterResource(R.drawable.book_add), "Add books") }
    }) {
        val list = books
        Column {
            if (shelf.adding) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (list.isNullOrEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (list == null) "Your books will appear here when you're signed in."
                        else "Tap + to add an EPUB or PDF. From Play Books, go to play.google.com › Library & devices › Books › Export.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(144.dp), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val recent = list.first()
                    item(key = recent.id, span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            SectionHeader(if (recent.progress == null) "Recently added" else "Continue")
                            FeaturedBook(recent, onOpen = { open(recent) }) { menu(recent) }
                        }
                    }
                    items(list.drop(1), key = { it.id }) { book ->
                        Surface(onClick = { open(book) }, shape = MaterialTheme.shapes.extraSmall) {
                            Column {
                                BookCover(book, Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        book.title, Modifier.weight(1f), maxLines = 2,
                                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                                    )
                                    menu(book)
                                }
                                BookProgress(book)
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { book ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete everywhere?") },
            text = { Text("This removes “${book.title}” and your reading place from all your devices.") },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = { deleting = null; shelf.remove(store, book, true) }) { Text("Delete everywhere") }
            },
        )
    }
}

@Composable
private fun BookMenu(book: Book, remove: () -> Unit, delete: () -> Unit) {
    var expanded by remember(book.id) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) { Icon(painterResource(R.drawable.book_more), "Options for ${book.title}") }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            if (book.file == FileState.Here) {
                DropdownMenuItem(text = { Text("Remove from this device") }, onClick = { expanded = false; remove() })
            }
            DropdownMenuItem(text = { Text("Delete everywhere") }, onClick = { expanded = false; delete() })
        }
    }
}

@Composable
fun TodayBook(store: BookStore, most: Int, onOpenAll: () -> Unit) {
    val books by store.books.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    Column {
        SectionHeader("Books", "All books", onOpenAll)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            books.orEmpty().take(most).forEach { FeaturedBook(it, onOpen = { context.startActivity(ReaderActivity.intent(context, it.id)) }) }
        }
        if (books?.isEmpty() == true) Text("No books yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A tap opens the shelf: the reader is not a screen of T's own navigation. */
@Composable
internal fun bookLine(store: BookStore): Line? =
    store.books.collectAsStateWithLifecycle(null).value?.let { Line(it.firstOrNull()?.title ?: "No books yet") }

@Composable
private fun FeaturedBook(book: Book, onOpen: () -> Unit, menu: (@Composable () -> Unit)? = null) =
    Tile(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(book, Modifier.width(if (menu == null) 72.dp else 104.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                book.author?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                BookProgress(book)
            }
            menu?.invoke()
        }
    }
