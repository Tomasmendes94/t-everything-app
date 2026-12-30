package io.github.tomasmendes94.everything.feature.audiobooks.organise

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.audiobooks.library.fileName
import io.github.tomasmendes94.everything.feature.audiobooks.library.parentOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** [beforeMoving] stops playback, because the file that is playing can be moved too. */
@Composable
fun OrganiseScreen(organiser: Organiser, beforeMoving: suspend () -> Unit, onBack: () -> Unit) {
    val state by organiser.state.collectAsStateWithLifecycle()
    val undoable by organiser.undoable.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { organiser.checkUndo() }
    val back = {
        organiser.startOver() // a proposal of last week is no use; moving goes on
        onBack()
    }
    BackHandler(onBack = back)

    TScreen("Organise audiobooks", back) {
        when (val now = state) {
            is OrganiseState.Start -> SheetColumn {
                Explanation()
                now.problem?.let { Note(Tone.Bad, it, title = "Your books are not organised") }
                PrimaryButton(organiser::look, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Look at my folder") }
                UndoButton(undoable) { organiser.undo(beforeMoving) }
            }
            is OrganiseState.Looking -> Working(now.doing, null)
            is OrganiseState.Moving ->
                if (now.total == 0) Working(now.doing, null) else Working("${now.doing}: ${now.done} of ${now.total}", now.done.toFloat() / now.total)
            is OrganiseState.Proposed -> ProposalList(now.proposal) { organiser.move(now.proposal, beforeMoving) }
            is OrganiseState.Done -> SheetColumn {
                Text(now.result, style = MaterialTheme.typography.headlineSmall)
                if (now.failed.isNotEmpty()) Note(Tone.Bad) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TIcon(TIcons.Warning, null, tint = Tone.Bad.ink)
                        Text("${count(now.failed.size, "file")} could not be moved", style = MaterialTheme.typography.titleSmall)
                    }
                    now.failed.take(20).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (now.failed.size > 20) Text("and ${now.failed.size - 20} more", style = MaterialTheme.typography.bodySmall)
                }
                PrimaryButton(back, Modifier.fillMaxWidth()) { Text("Done") }
                UndoButton(undoable) { organiser.undo(beforeMoving) }
            }
        }
    }
}

@Composable
private fun Explanation() {
    Text("The AI looks at the names, lengths and tags of your files, not at the audio, and proposes a folder for each book: author, then title.")
    Text("You see the proposal first. Nothing is deleted, and you can undo it.")
}

@Composable
private fun UndoButton(files: Int, onUndo: () -> Unit) {
    if (files > 0) SecondButton(onUndo, Modifier.fillMaxWidth()) { Text("Undo: put ${count(files, "file")} back") }
}

@Composable
private fun Working(doing: String, progress: Float?) = Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (progress == null) CircularProgressIndicator() else LinearProgressIndicator({ progress }, Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth())
        Text(doing)
        if (progress == null) Hint("This can take a few minutes for a large folder.")
    }
}

@Composable
private fun ProposalList(proposal: Proposal, onMove: () -> Unit) {
    // Off the main thread: with thousands of files it would be felt while typing.
    var plan by remember(proposal) { mutableStateOf<List<PlannedBook>?>(null) }
    LaunchedEffect(proposal) {
        snapshotFlow { proposal.cards.map { it.now } }.conflate().map(proposal::plan).flowOn(Dispatchers.Default).collect { plan = it }
    }
    if (plan == null) return
    Column(Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyColumn(Modifier.weight(1f).widthIn(max = FORM_WIDTH), contentPadding = PaddingValues(horizontal = GUTTER, vertical = 8.dp)) {
            item {
                SectionHeader("Review the proposed moves")
                Text("Check each title and author. Switch off any book you want to leave in place.", Modifier.padding(top = 4.dp, bottom = 18.dp))
            }
            items(proposal.shown, key = { it }) { index -> BookMove(proposal, index, plan?.firstOrNull { index in it.from }) }
            item {
                val tidy = proposal.cards.filterIndexed { index, _ -> index !in proposal.shown }
                val inPlace = when (tidy.size) {
                    0 -> ""
                    1 -> "“${tidy.single().title}” is already in the right place. "
                    else -> "${tidy.size} other books are already in the right place. "
                }
                Note(Tone.Good, inPlace + "You can undo the moves after they finish.", Modifier.padding(vertical = 8.dp))
            }
        }
        Rule()
        val books = plan?.size ?: 0
        PrimaryButton(onMove, Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = GUTTER, vertical = 12.dp), enabled = books > 0) {
            Text("Move files (${count(books, "book")})")
        }
    }
}

@Composable
private fun BookMove(proposal: Proposal, index: Int, planned: PlannedBook?) = Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
    val card = proposal.cards[index]
    Rule()
    Row(Modifier.heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        TIcon(TIcons.Folder, null)
        Text(if (card.move) "Move this book" else "Leave this book alone", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(card.move, { card.move = it }, Modifier.semantics { contentDescription = "Move ${card.title}" })
    }
    // Next to each other, unless large text needs the room.
    if (LocalDensity.current.fontScale > 1.3f) {
        TitleField(card, Modifier.fillMaxWidth())
        AuthorField(card, Modifier.fillMaxWidth())
    } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TitleField(card, Modifier.weight(1.2f))
        AuthorField(card, Modifier.weight(1f))
    }
    Path("Now") { now(card.wanted.files).forEach { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
    if (!card.move) return@Column
    Path("Goes to") { Text(planned?.folder?.replace("/", " / ") ?: "It is already in the right place") }
    val others = planned?.from.orEmpty().filter { it != index }
    if (others.isNotEmpty()) Hint("Becomes one book with what is now in ${others.joinToString { now(proposal.cards[it].wanted.files).first() }}.")
    if (planned?.numbered == true) Hint("The files get a number in front, so that they stay in order.")
}

@Composable
private fun TitleField(card: Card, modifier: Modifier) = TTextField(
    card.title, { card.title = it }, modifier, enabled = card.move, label = { Text("Title") }, isError = card.title.isBlank(), singleLine = true,
    supportingText = if (card.title.isBlank()) ({ Text("Needs a title") }) else null,
)

@Composable
private fun AuthorField(card: Card, modifier: Modifier) =
    TTextField(card.author, { card.author = it }, modifier, enabled = card.move, label = { Text("Author") }, singleLine = true)

@Composable
private fun Path(label: String, places: @Composable ColumnScope.() -> Unit) = Row {
    Text(label, Modifier.widthIn(min = 72.dp).padding(end = 8.dp, top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f), content = places)
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Where the files are: "Dune CD1 (12 files)", or the name of a loose file. At most four lines. */
internal fun now(files: List<String>): List<String> {
    val places = files.groupBy(::parentOf).flatMap { (folder, own) -> if (folder.isEmpty()) own.map(::fileName) else listOf("$folder (${count(own.size, "file")})") }
    return if (places.size <= 4) places else places.take(3) + "and ${places.size - 3} more places"
}
