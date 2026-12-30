package io.github.tomasmendes94.everything.feature.books

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.files.fileCloud
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.books.reader.ReadiumInspector
import io.github.tomasmendes94.everything.feature.books.reader.ShelfScreen
import io.github.tomasmendes94.everything.feature.books.reader.TodayBook
import io.github.tomasmendes94.everything.feature.books.reader.bookLine
import io.github.tomasmendes94.everything.feature.books.store.BookStore
import io.github.tomasmendes94.everything.feature.books.store.CloudBookStore
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope

/** Your EPUB and PDF books, and where you are in them, on every device. */
class BooksModule(context: Context, cloud: Cloud, scope: CoroutineScope) : FeatureModule {
    override val id = "books"
    override val title = "Books"

    val store: BookStore = context.applicationContext.let {
        CloudBookStore(it, cloud.module(id), fileCloud(it, cloud), ReadiumInspector(it), scope)
    }

    override val place = Place(TIcons.Book, Tone.Navy, SHELF)
    override val cardInGroup get() = true
    override val cardOptions = listOf(MOST)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(SHELF) { ShelfScreen(store, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun line(card: CardSettings) = bookLine(store)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayBook(store, card[MOST], onOpenAll = { nav.navigate(SHELF) })

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()
}

private val MOST = CardOption.Choice("most", "How many books", listOf(1, 2, 3), 1)
private const val SHELF = "books/shelf"
