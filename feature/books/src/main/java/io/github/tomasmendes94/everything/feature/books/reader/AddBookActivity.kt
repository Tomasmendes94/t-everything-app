package io.github.tomasmendes94.everything.feature.books.reader

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.books.store.BookException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** For a book that you open or share from another app: adds it and opens it. A book you already have opens where you were. */
class AddBookActivity : ComponentActivity() {
    private var problem by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lightEdgeToEdge()
        setContent {
            TTheme {
                Surface(Modifier.fillMaxSize()) {
                    problem?.let {
                        AlertDialog(
                            onDismissRequest = ::finish, text = { Text(it) },
                            confirmButton = { TextButton(onClick = ::finish) { Text("Close") } },
                        )
                    } ?: OpeningBook(null)
                }
            }
        }
        lifecycleScope.launch {
            try {
                val book = (application as BooksHost).bookStore.add(file() ?: throw BookException(BROKEN))
                // In T's own task, and in place of a reader that is still open there: that one would later save its old page.
                startActivity(
                    ReaderActivity.intent(this@AddBookActivity, book.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = (e as? BookException)?.message ?: BROKEN
            }
        }
    }

    /** Only what another app hands over: with a file path, it could make T read T's own private files. */
    private fun file(): Uri? =
        (intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
}
