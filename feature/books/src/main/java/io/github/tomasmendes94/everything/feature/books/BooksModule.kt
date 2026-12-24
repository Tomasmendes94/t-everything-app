package io.github.tomasmendes94.everything.feature.books

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.files.fileCloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.feature.books.reader.ReadiumInspector
import io.github.tomasmendes94.everything.feature.books.reader.ShelfScreen
import io.github.tomasmendes94.everything.feature.books.reader.TodayBook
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

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(SHELF) { ShelfScreen(store, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayCard(nav: NavController) = TodayBook(store, onOpenAll = { nav.navigate(SHELF) })

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()
}

private const val SHELF = "books/shelf"
