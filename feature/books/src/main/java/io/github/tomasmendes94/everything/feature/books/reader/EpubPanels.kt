@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package io.github.tomasmendes94.everything.feature.books.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.util.use

private fun chapters(links: List<Link>, depth: Int = 0): List<Pair<Link, Int>> = buildList {
    for (link in links) {
        add(link to depth)
        addAll(chapters(link.children, depth + 1))
    }
}

@Composable
internal fun Contents(book: Publication, choose: (Locator) -> Unit) {
    val entries = remember(book) { chapters(book.tableOfContents.ifEmpty { book.readingOrder }) }
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        item { SectionHeader("Contents") }
        items(entries) { (link, depth) ->
            val locator = book.locatorFromLink(link)
            Text(
                link.title ?: link.href.toString(),
                Modifier.fillMaxWidth().clickable(enabled = locator != null) { locator?.let(choose) }
                    .padding(start = (depth * 14).dp, top = 14.dp, bottom = 14.dp),
                style = if (depth == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun SearchBook(book: Publication, choose: (Locator) -> Unit) {
    var text by remember { mutableStateOf("") }
    val query = text.trim()
    val results = remember(query) { mutableStateListOf<Locator>() }
    var searching by remember(query) { mutableStateOf(query.isNotEmpty()) }
    var failed by remember(query) { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.isEmpty()) return@LaunchedEffect
        delay(300)
        try {
            withContext(Dispatchers.IO) {
                val iterator = book.search(query) ?: error("No search service")
                iterator.use {
                    while (true) {
                        val batch = it.next()
                        if (batch.isFailure) error("Search failed")
                        val matches = batch.getOrNull()?.locators ?: break
                        withContext(Dispatchers.Main) { results.addAll(matches) }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            searching = false
        }
    }
    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search book") })
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failed) Text("T couldn't search this book.")
        else if (!searching && query.isNotEmpty() && results.isEmpty()) Text("No matches.", Modifier.padding(vertical = 14.dp))
        LazyColumn {
            items(results) { match ->
                Text(
                    buildAnnotatedString {
                        append(match.text.before.orEmpty())
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.text.highlight ?: query) }
                        append(match.text.after.orEmpty())
                    },
                    Modifier.fillMaxWidth().clickable { choose(match) }.padding(vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
internal fun ReadingSettings(prefs: EpubPreferences, change: (EpubPreferences) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        SectionHeader("Reading settings")
        Setting("Letter size", prefs.fontSize ?: 1.0, 0.6f..2.6f) { change(prefs.copy(fontSize = it)) }
        Setting("Line height", prefs.lineHeight ?: 1.4, 1f..2.4f) { change(prefs.copy(lineHeight = it, publisherStyles = false)) }
        Setting("Margins", prefs.pageMargins ?: 1.0, 0.5f..2f) { change(prefs.copy(pageMargins = it)) }
        Choices("Typeface", listOf("Book" to null, "Serif" to FontFamily.SERIF, "Sans" to FontFamily.SANS_SERIF), prefs.fontFamily) {
            change(prefs.copy(fontFamily = it))
        }
        Choices("Page colour", listOf("White" to Theme.LIGHT, "Sepia" to Theme.SEPIA, "Dark" to Theme.DARK), prefs.theme ?: Theme.LIGHT) {
            change(prefs.copy(theme = it))
        }
        Choices("Layout", listOf("Paged" to false, "Scrolling" to true), prefs.scroll ?: false) {
            change(prefs.copy(scroll = it))
        }
    }
}

@Composable
private fun Setting(label: String, value: Double, range: ClosedFloatingPointRange<Float>, change: (Double) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    Text(label, style = MaterialTheme.typography.labelLarge)
    Slider(
        drag ?: value.toFloat(), { drag = it }, valueRange = range,
        onValueChangeFinished = { drag?.let { change(it.toDouble()) }; drag = null },
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
private fun <T> Choices(label: String, items: List<Pair<String, T>>, selected: T, change: (T) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (text, value) -> ChoiceChip(value == selected, { change(value) }, text) }
    }
}
