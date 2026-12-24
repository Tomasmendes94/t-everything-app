@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, org.readium.r2.shared.ExperimentalReadiumApi::class)

package io.github.tomasmendes94.everything.feature.books.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TTopBar
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.books.R
import io.github.tomasmendes94.everything.feature.books.store.FileState
import io.github.tomasmendes94.everything.feature.books.store.Opening
import io.github.tomasmendes94.everything.feature.books.store.Place
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.search.isSearchable

@Composable
internal fun OpeningBook(download: FileState.Downloading?) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val progress = download?.progress
        if (progress == null) CircularProgressIndicator() else CircularProgressIndicator(progress = { progress })
        Text(
            when {
                download == null -> "Opening book…"
                progress == null -> "Downloading…"
                else -> "Downloading ${percent(progress.toDouble())}"
            },
        )
    }
}

@Composable
internal fun ChoosePlace(ask: Opening.Ask, close: () -> Unit, choose: (Place) -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text("Where would you like to continue?") },
    text = {
        Column {
            TextButton(onClick = { choose(ask.there) }) { Text("${ask.there.deviceName}: ${percent(ask.there.progress)}") }
            TextButton(onClick = { choose(ask.here) }) { Text("This device: ${percent(ask.here.progress)}") }
        }
    },
    confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
)

@Composable
internal fun BoxScope.OtherPlace(remote: Place, bars: Boolean, dismiss: () -> Unit, go: () -> Unit) {
    Surface(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp)
            .padding(bottom = if (bars) 128.dp else 12.dp),
        shape = MaterialTheme.shapes.medium, color = Tone.Violet.soft,
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${remote.deviceName} is at ${percent(remote.progress)}.", Modifier.weight(1f), color = Tone.Violet.ink)
            TextButton(onClick = go) { Text("Go there") }
            IconButton(onClick = dismiss) { Icon(painterResource(R.drawable.book_close), "Dismiss") }
        }
    }
}

private enum class Panel { Contents, Search, Settings, Page }

@Composable
internal fun BoxScope.ReaderBars(
    title: String, page: Page?, previous: Page?, epub: EpubReader?, count: Int?,
    close: () -> Unit, back: () -> Unit, seek: (Double) -> Unit, goToPage: (Int) -> Unit, follow: (Locator) -> Unit,
) {
    var panel by remember { mutableStateOf<Panel?>(null) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    Surface(Modifier.align(Alignment.TopCenter), shadowElevation = 3.dp) {
        TTopBar(title, onBack = close, actions = {
            if (epub != null) {
                IconButton(onClick = { panel = Panel.Contents }) { Icon(painterResource(R.drawable.book_contents), "Contents") }
                if (epub.book.isSearchable) {
                    IconButton(onClick = { panel = Panel.Search }) { Icon(painterResource(R.drawable.book_search), "Search book") }
                }
                IconButton(onClick = { panel = Panel.Settings }) { Icon(painterResource(R.drawable.book_type), "Reading settings") }
            } else {
                TextButton(onClick = { panel = Panel.Page }) { Text("Go to page") }
            }
        })
    }
    Surface(Modifier.align(Alignment.BottomCenter), shadowElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
            val progress = dragging?.toDouble() ?: page?.progress ?: 0.0
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val label = if (count != null) "Page ${pageAt(progress, count)} of $count" else page?.chapter.orEmpty()
                Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                previous?.let { TextButton(onClick = back) { Text("Back to ${percent(it.progress)}") } }
                Text(percent(progress), style = MaterialTheme.typography.labelLarge, color = Tone.Violet.ink)
            }
            Slider(
                value = progress.toFloat(), onValueChange = { dragging = it }, enabled = page != null && count != 1,
                onValueChangeFinished = { dragging?.let { seek(it.toDouble()) }; dragging = null },
                modifier = Modifier.semantics { contentDescription = "Reading progress" },
            )
        }
    }
    val active = panel ?: return
    if (active == Panel.Page && count != null) {
        PageDialog(count, dismiss = { panel = null }) { panel = null; goToPage(it) }
    } else if (epub != null) {
        ModalBottomSheet(onDismissRequest = { panel = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            val select: (Locator) -> Unit = { panel = null; follow(it) }
            when (active) {
                Panel.Contents -> Contents(epub.book, select)
                Panel.Search -> SearchBook(epub.book, select)
                Panel.Settings -> ReadingSettings(epub.preferences, epub::configure)
                Panel.Page -> Unit
            }
        }
    }
}

@Composable
private fun PageDialog(count: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val number = text.toIntOrNull()?.takeIf { it in 1..count }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Go to page") },
        text = {
            OutlinedTextField(
                text, { text = it }, singleLine = true, label = { Text("Page 1 to $count") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = { TextButton(enabled = number != null, onClick = { number?.let(choose) }) { Text("Go") } },
    )
}
