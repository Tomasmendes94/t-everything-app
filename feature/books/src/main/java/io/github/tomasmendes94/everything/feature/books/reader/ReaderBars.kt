@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, org.readium.r2.shared.ExperimentalReadiumApi::class)

package io.github.tomasmendes94.everything.feature.books.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.TTopBar
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.drawStop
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
            TRow({ choose(ask.there) }) {
                TwoLines(ask.there.deviceName, "${percent(ask.there.progress)} read", maxLines = 2)
                Go()
            }
            TRow({ choose(ask.here) }) {
                TwoLines("This device", "${percent(ask.here.progress)} read")
                Go()
            }
        }
    },
    confirmButton = { QuietButton("Cancel", close) },
)

@Composable
internal fun BoxScope.OtherPlace(remote: Place, bars: Boolean, dismiss: () -> Unit, go: () -> Unit) {
    // A surface, so that a tap on it does not reach the book.
    Surface(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = GUTTER)
            .padding(bottom = if (bars) 112.dp else 12.dp).widthIn(max = FORM_WIDTH),
    ) {
        Note(Tone.Navy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${remote.deviceName} is at ${percent(remote.progress)}.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                LinkButton("Go there", go, goes = false)
                IconAction(TIcons.Close, "Dismiss", dismiss)
            }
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
    Surface(Modifier.align(Alignment.TopCenter)) {
        TTopBar(title, onBack = close, actions = {
            if (epub != null) {
                IconAction(TIcons.Contents, "Contents", { panel = Panel.Contents })
                if (epub.book.isSearchable) IconAction(TIcons.Search, "Search book", { panel = Panel.Search })
                IconAction(TIcons.Type, "Reading settings", { panel = Panel.Settings })
            } else {
                LinkButton("Go to page", { panel = Panel.Page }, goes = false)
            }
        })
    }
    Surface(Modifier.align(Alignment.BottomCenter)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Rule()
            val progress = dragging?.toDouble() ?: page?.progress ?: 0.0
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = GUTTER), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val label = if (count != null) "Page ${pageAt(progress, count)} of $count" else page?.chapter.orEmpty()
                Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                previous?.let { LinkButton("Back to ${percent(it.progress)}", back, goes = false) }
                Text(percent(progress), style = MaterialTheme.typography.titleSmall)
            }
            StopSlider(
                progress.toFloat(), { dragging = it }, "Reading progress", Modifier.padding(horizontal = GUTTER),
                onDone = { dragging?.let { seek(it.toDouble()) }; dragging = null }, enabled = page != null && count != 1,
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
            TTextField(
                text, { text = it }, singleLine = true, label = { Text("Page 1 to $count") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        dismissButton = { QuietButton("Cancel", dismiss) },
        confirmButton = { TextButton(enabled = number != null, onClick = { number?.let(choose) }) { Text("Go") } },
    )
}

/** A scale whose stop you can drag. */
@Composable
internal fun StopSlider(
    value: Float, onChange: (Float) -> Unit, description: String, modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true, onDone: () -> Unit,
) = Slider(
    value, onChange, modifier.heightIn(min = 48.dp).semantics { contentDescription = description }, enabled, valueRange = range, onValueChangeFinished = onDone,
    thumb = { Canvas(Modifier.size(22.dp)) { drawStop(size.width / 2, size.height / 2, 11f) } },
    track = {
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val round = CornerRadius(2.dp.toPx())
            val share = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            drawRoundRect(Palette.Line, cornerRadius = round)
            drawRoundRect(Tone.Navy.strong, size = Size(size.width * share, size.height), cornerRadius = round)
        }
    },
)
