package io.github.tomasmendes94.everything.feature.audiobooks.organise

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.tomasmendes94.everything.core.ai.Ai
import io.github.tomasmendes94.everything.core.ai.AiException
import io.github.tomasmendes94.everything.feature.audiobooks.library.FolderLibrary
import io.github.tomasmendes94.everything.feature.audiobooks.library.Index
import io.github.tomasmendes94.everything.feature.audiobooks.library.KnownBook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Look
import io.github.tomasmendes94.everything.feature.audiobooks.library.TAG
import io.github.tomasmendes94.everything.feature.audiobooks.library.byPath
import io.github.tomasmendes94.everything.feature.audiobooks.library.key
import io.github.tomasmendes94.everything.feature.audiobooks.library.parentOf
import io.github.tomasmendes94.everything.feature.audiobooks.library.whereNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

/** A book in the proposal, as you can change it. */
internal class Card(val wanted: Wanted) {
    var author by mutableStateOf(wanted.author.orEmpty())
    var title by mutableStateOf(wanted.title)
    var move by mutableStateOf(true)

    /** Null when it is left alone. */
    val now: Wanted? get() = if (move && title.isNotBlank()) Wanted(author.trim().ifEmpty { null }, title.trim(), wanted.files) else null
}

internal class Proposal(val cards: List<Card>, val look: Look) {
    /** The books that need something. The others only count when another one turns out to be the same book. */
    val shown: List<Int> = plan(cards.map { it.now }).flatMap { it.from }.sorted()

    fun plan(wanted: List<Wanted?>): List<PlannedBook> = planMoves(wanted, look.entries, look.infos)
}

internal sealed interface OrganiseState {
    /** [problem] is why the last attempt stopped. */
    data class Start(val problem: String? = null) : OrganiseState
    data class Looking(val doing: String) : OrganiseState
    class Proposed(val proposal: Proposal) : OrganiseState
    data class Moving(val doing: String, val done: Int, val total: Int) : OrganiseState

    /** [failed] are the files that are not where they should be. */
    data class Done(val result: String, val failed: List<String> = emptyList()) : OrganiseState
}

/**
 * Lets the AI say which files are which book, and moves them when you agree. It works in the library's scope: leaving the screen
 * does not stop it, and when you come back you see how far it is.
 */
class Organiser(@Suppress("UNUSED_PARAMETER") context: Context, private val library: FolderLibrary, private val ai: Ai) {
    private val _state = MutableStateFlow<OrganiseState>(OrganiseState.Start())
    internal val state: StateFlow<OrganiseState> = _state

    /** How many files "Undo" would put back. */
    private val _undoable = MutableStateFlow(0)
    internal val undoable: StateFlow<Int> = _undoable

    internal fun look() = work(OrganiseState.Looking("Looking at your folder")) {
        val look = library.look() ?: return@work OrganiseState.Start("T cannot read the audiobook folder.")
        if (look.infos.isEmpty()) return@work OrganiseState.Start("There are no audiobooks in this folder.")
        val portions = portions(look.infos)
        val wanted = portions.flatMapIndexed { index, portion ->
            _state.value = OrganiseState.Looking("The AI sorts out which file belongs to which book" + if (portions.size > 1) " (${index + 1} of ${portions.size})" else "")
            wantedFrom(ai.ask("audiobook-folders", question(portion, look.infos)), portion)
        }
        val proposal = Proposal(wanted.map(::Card), look)
        if (proposal.shown.isEmpty()) OrganiseState.Done("Everything is already tidy. There is nothing to move.") else OrganiseState.Proposed(proposal)
    }

    internal fun move(proposal: Proposal, beforeMoving: suspend () -> Unit) = work(OrganiseState.Moving("Moving files", 0, 0)) {
        val plan = proposal.plan(proposal.cards.map { it.now })
        val moves = plan.flatMap { it.moves }
        if (moves.isEmpty()) return@work OrganiseState.Done("There was nothing to move.")
        withContext(Dispatchers.Main) { beforeMoving() }
        val failed = library.moveFiles { index, tree ->
            val run = library.log.start(index.folder, touched(index, plan), plan.associate { key(it.folder) to it.named }, System.currentTimeMillis())
            Mover(tree, tree.walk()) { library.log.add(run, it) }.move(moves) { _state.value = OrganiseState.Moving("Moving files", it, moves.size) }
        }
        val books = plan.count { book -> book.moves.any { it !in failed } }
        OrganiseState.Done("${count(books, "book")} organised, ${count(moves.size - failed.size, "file")} moved.", failed.map { it.from })
    }

    internal fun undo(beforeMoving: suspend () -> Unit) = work(OrganiseState.Moving("Putting everything back", 0, 0)) {
        withContext(Dispatchers.Main) { beforeMoving() }
        library.moveFiles<OrganiseState> { index, tree ->
            val run = library.log.latest(index.folder) ?: return@moveFiles OrganiseState.Done("There was nothing to put back.")
            library.log.undoing(run, System.currentTimeMillis())
            val entries = tree.walk()
            val here = byPath(entries)
            val gone = run.moves.filter { whereNow(it, here) == null }
            val failed = Mover(tree, entries) {}.undo(run.moves) { _state.value = OrganiseState.Moving("Putting everything back", it, run.moves.size) }
            val back = count(run.moves.size - failed.size - gone.size, "file")
            OrganiseState.Done(
                "$back put back." + if (gone.isEmpty()) "" else " ${count(gone.size, "file")} could not be found any more.",
                failed.map { it.to },
            )
        }
    }

    /** Back to the start, with whether there is something to undo. Not while something is going on. */
    internal fun startOver() {
        if (busy) return
        _state.value = OrganiseState.Start()
    }

    internal fun checkUndo() {
        library.scope.launch(Dispatchers.IO) { countUndoable() }
    }

    private fun countUndoable() {
        val folder = library.folderUri
        _undoable.value = if (folder == null) 0 else library.log.latest(folder)?.moves?.size ?: 0
    }

    private val busy get() = _state.value is OrganiseState.Looking || _state.value is OrganiseState.Moving

    private fun work(start: OrganiseState, block: suspend () -> OrganiseState) {
        if (busy) return
        _state.value = start
        library.scope.launch(Dispatchers.Default) {
            val end = try {
                block()
            } catch (e: AiException) {
                OrganiseState.Start(e.message)
            } catch (e: JSONException) {
                Log.w(TAG, "Unusable answer", e)
                OrganiseState.Start("The AI gave no usable answer. Try again.")
            } catch (e: IOException) {
                Log.w(TAG, "Organising stopped", e)
                OrganiseState.Start(
                    if (start is OrganiseState.Moving) "It stopped, because the folder cannot be reached or the storage is full. What was moved can be undone."
                    else "T cannot read the audiobook folder.",
                )
            }
            withContext(Dispatchers.IO) { countUndoable() }
            _state.value = end
        }
    }
}

internal fun count(number: Int, what: String) = if (number == 1) "1 $what" else "$number ${what}s"

/** The books that can change by [plan], as they are now: whose files move, or into whose folder files move. */
internal fun touched(index: Index, plan: List<PlannedBook>): List<KnownBook> {
    val from = plan.flatMapTo(HashSet()) { book -> book.moves.map { key(it.from) } }
    val folders = plan.mapTo(HashSet()) { key(it.folder) }
    fun inside(path: String) = generateSequence(path) { parentOf(it) }.takeWhile { it.isNotEmpty() }.any { it in folders }
    return index.known.filter { book -> book.files.any { key(it.path) in from || inside(key(it.path)) } }
}
