package io.github.tomasmendes94.everything.feature.books.reader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.books.R
import io.github.tomasmendes94.everything.feature.books.store.BookException
import io.github.tomasmendes94.everything.feature.books.store.BookStore
import io.github.tomasmendes94.everything.feature.books.store.FileState
import io.github.tomasmendes94.everything.feature.books.store.Opening
import io.github.tomasmendes94.everything.feature.books.store.Place
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.util.use

interface BooksHost {
    val bookStore: BookStore
}

class ReaderActivity : FragmentActivity() {
    companion object {
        private const val BOOK = "book"
        private const val LOCATION = "location"

        fun intent(context: Context, bookId: String) =
            Intent(context, ReaderActivity::class.java).putExtra(BOOK, bookId)
    }

    private val store by lazy { (application as BooksHost).bookStore }
    private val id by lazy { requireNotNull(intent.getStringExtra(BOOK)) }
    private var epub by mutableStateOf<EpubReader?>(null)
    private var pdf by mutableStateOf<PdfReader?>(null)
    private var problem by mutableStateOf<String?>(null)
    private var choice by mutableStateOf<Opening.Ask?>(null)
    private val answer = CompletableDeferred<Place>()
    private var other by mutableStateOf<Place?>(null)
    private var bars by mutableStateOf(false)
    private var previous by mutableStateOf<Page?>(null)
    private var page by mutableStateOf<Page?>(null)
    private var opening: String? = null
    private var place = ReadingPlace(null)
    private var pendingSave: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android restores fragments before the asynchronous open can supply a Publication.
        // Discard the placeholder immediately and build a fresh navigator from our saved place.
        supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        super.onCreate(savedInstanceState)
        supportFragmentManager.findFragmentById(R.id.book_navigator)?.let { stale ->
            supportFragmentManager.commitNow { remove(stale) }
        }
        lightEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(FrameLayout(this).apply {
            addView(FragmentContainerView(context).apply { id = R.id.book_navigator })
            addView(ComposeView(context).apply { setContent { TTheme { Reader() } } })
        })
        val saved = savedInstanceState?.getString(LOCATION)
        // Rotation can happen before a chosen place reaches the store. After a process
        // restart, also check whether another device has moved in the meantime.
        opening = saved.takeIf { lastNonConfigurationInstance != null }
        lifecycleScope.launch {
            try {
                val file = store.open(id)
                if (opening == null) {
                    opening = when (val start = store.opening(id)) {
                        is Opening.At -> start.place?.locator ?: saved
                        is Opening.Ask -> {
                            choice = start
                            answer.await().locator.also { choice = null }
                        }
                    }
                }
                launch {
                    store.otherPlace(id).collect {
                        if (it.locator != page?.locator) {
                            place.otherDeviceMoved()
                            other = it
                        }
                    }
                }
                withContext(Dispatchers.IO) {
                    if (file.isPdf()) readPdf(file) else readEpub(file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = (e as? BookException)?.message ?: BROKEN
            }
        }
    }

    private suspend fun readEpub(file: File) {
        ReadiumInspector(applicationContext).openEpub(file).use { book ->
            val starts = book.positionsByReadingOrder().mapIndexed { index, positions ->
                positions.firstOrNull()?.locations?.totalProgression ?: index.toDouble() / book.readingOrder.size
            }
            withContext(Dispatchers.Main) {
                lifecycle.withResumed {
                    val reader = EpubReader(this@ReaderActivity, book, starts, ::shown, ::toggleBars) {
                        previous = page
                        showBars(true)
                    }
                    val locator = opening?.let(reader::restore)
                    startAt(locator?.let(reader::page))
                    reader.attach(locator)
                    epub = reader
                    showBars(false)
                }
                awaitCancellation()
            }
        }
    }

    private suspend fun readPdf(file: File) {
        val renderer = openPdf(file)
        var reader: PdfReader? = null
        try {
            val count = renderer.pageCount
            val number = opening?.let { pageNumber(it, count) } ?: 1
            withContext(Dispatchers.Main) {
                lifecycle.withResumed {
                    startAt(pdfPage(number, count))
                    reader = PdfReader(renderer, number)
                    pdf = reader
                    showBars(false)
                }
                awaitCancellation()
            }
        } finally {
            withContext(NonCancellable) { reader?.close() ?: renderer.close() }
        }
    }

    private fun showBars(visible: Boolean) {
        bars = visible
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val types = WindowInsetsCompat.Type.systemBars()
        if (visible) controller.show(types) else controller.hide(types)
    }

    private fun toggleBars() = showBars(!bars)

    private fun startAt(target: Page?) {
        place = ReadingPlace(target)
        if (other != null) place.otherDeviceMoved()
    }

    private fun shown(value: Page, pagesInChapter: Int? = null) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !place.shown(value, pagesInChapter)) return
        page = place.current
        if (pendingSave?.isActive == true) return
        pendingSave = lifecycleScope.launch {
            delay(place.waitMillis(SystemClock.elapsedRealtime()))
            // The wait is over. Another look at the clock could be a millisecond short, and then this page is never saved.
            save(leaving = true)
        }
    }

    private fun save(leaving: Boolean) {
        place.save(SystemClock.elapsedRealtime(), leaving) { store.savePlace(id, it.locator, it.progress) }
    }

    override fun onStop() {
        pendingSave?.cancel()
        save(leaving = true)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!place.remoteMoved) outState.putString(LOCATION, page?.locator ?: opening)
        super.onSaveInstanceState(outState)
    }

    private fun jump(back: Boolean = false, action: suspend () -> Unit) {
        previous = if (back) null else page
        lifecycleScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = "T couldn't find that place in this copy."
            }
        }
    }

    private fun go(locator: String, back: Boolean = false) = jump(back) {
        epub?.let { it.go(it.restore(locator)) }
        pdf?.let { it.go(pageNumber(locator, it.count)) }
    }

    @Composable
    private fun Reader() {
        val books by store.books.collectAsStateWithLifecycle(null)
        val book = books?.firstOrNull { it.id == id }
        Box(Modifier.fillMaxSize()) {
            pdf?.Pages({ shown(it) }, ::toggleBars) { problem = "T couldn't display this PDF page." }
            if (pdf == null && epub == null && choice == null) {
                OpeningBook(book?.file as? FileState.Downloading)
            }
            if (bars) {
                ReaderBars(
                    book?.title.orEmpty(), page, previous, epub, pdf?.count,
                    close = ::finish,
                    back = { previous?.let { go(it.locator, back = true) } },
                    seek = { fraction ->
                        jump {
                            epub?.seek(fraction)
                            pdf?.let { it.go(pageAt(fraction, it.count)) }
                        }
                    },
                    goToPage = { number -> jump { pdf?.go(number) } },
                    follow = { locator -> jump { epub?.go(locator) } },
                )
            }
            if (page != null) other?.let { remote ->
                OtherPlace(remote, bars, dismiss = { other = null }) {
                    other = null
                    showBars(true)
                    go(remote.locator)
                }
            }
        }
        choice?.let { ChoosePlace(it, ::finish) { selected -> answer.complete(selected) } }
        problem?.let { message ->
            AlertDialog(
                onDismissRequest = ::finish, text = { Text(message) },
                confirmButton = { TextButton(onClick = ::finish) { Text("Close") } },
            )
        }
    }
}
