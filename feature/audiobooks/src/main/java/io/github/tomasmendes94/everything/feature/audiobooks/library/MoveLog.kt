package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** A file going from one place in the audiobook folder to another. The [size] tells that it is still the same file. */
internal data class Move(val from: String, val to: String, val size: Long)

/** One time that the organiser moved files. */
internal class MoveRun(
    val file: File,
    val folder: String,
    /** The books it touched, as they were. */
    val before: List<KnownBook>,
    /** What the new folders were called in the proposal, by [key]. */
    val names: Map<String, Named>,
    val moves: List<Move>,
    val state: State,
    val stateAt: Long,
) {
    /** SETTLED: the index knows where everything is. In the other two states T was stopped before that. */
    enum class State { MOVING, UNDOING, SETTLED }

    val key get() = "${file.name}/$state/$stateAt"
}

/**
 * Where a file of a run is. A move to another folder under another name goes in two steps, so T can also have been stopped halfway.
 * Null when it is nowhere to be found.
 */
internal fun whereNow(move: Move, files: Map<String, Entry>): String? {
    val halfway = listOf(join(parentOf(move.to), fileName(move.from)), join(parentOf(move.from), fileName(move.to)))
    return (listOf(move.to) + halfway + move.from).firstNotNullOfOrNull { path -> files[key(path)]?.takeIf { it.size == move.size }?.path }
}

internal fun byPath(files: List<Entry>) = files.associateBy { key(it.path) }

/**
 * What the organiser did, one file per run, one line per move. A line is on disk before the move is made, so whatever happens,
 * it can be undone.
 */
internal class MoveLog(private val dir: File) {
    fun latest(folder: String): MoveRun? =
        dir.listFiles().orEmpty().filter { it.name.endsWith(".jsonl") }.sortedByDescending { it.name }.firstNotNullOfOrNull { file -> read(file)?.takeIf { it.folder == folder } }

    fun start(folder: String, before: List<KnownBook>, names: Map<String, Named>, at: Long): MoveRun {
        dir.mkdirs()
        // The names sort by age, also when the clock was set back.
        val number = (dir.listFiles().orEmpty().mapNotNull { it.name.substringBefore('.').toLongOrNull() }.maxOrNull() ?: 0) + 1
        val run = MoveRun(File(dir, "%08d.jsonl".format(number)), folder, before, names, emptyList(), MoveRun.State.MOVING, at)
        write(run)
        return run
    }

    fun add(run: MoveRun, move: Move) = append(run.file, move.toJson())

    fun undoing(run: MoveRun, at: Long) = append(run.file, state(MoveRun.State.UNDOING, at))

    /** Leaves only what can still be undone, or nothing at all. */
    fun settle(run: MoveRun, files: List<Entry>, at: Long) {
        val here = byPath(files)
        val left = run.moves.mapNotNull { move ->
            val now = whereNow(move, here)
            when {
                // Perhaps its folder could not be read just now. After an undo there is nothing more to do for it.
                now == null -> move.takeIf { run.state == MoveRun.State.MOVING }
                key(now) == key(move.from) -> null
                else -> move.copy(to = now)
            }
        }
        if (left.isEmpty()) run.file.delete()
        else write(MoveRun(run.file, run.folder, run.before, run.names, left, MoveRun.State.SETTLED, at))
    }

    private fun write(run: MoveRun) {
        val names = JSONArray(run.names.map { (folder, named) -> named.toJson().put("folder", folder) })
        val first = JSONObject().put("folder", run.folder).put("before", JSONArray(run.before.map { it.toJson() })).put("names", names)
            .put("state", run.state.name).put("at", run.stateAt)
        writeSafely(run.file, (listOf(first) + run.moves.map { it.toJson() }).joinToString("\n", postfix = "\n"))
    }

    /** Begins on a new line, because the last one can be half a line from when T was stopped. */
    private fun append(file: File, line: JSONObject) = FileOutputStream(file, true).use {
        it.write("\n$line\n".toByteArray())
        it.fd.sync()
    }

    private fun read(file: File): MoveRun? {
        // Half a line is a move that was never made.
        val lines = file.readLines().filter { it.isNotBlank() }.mapNotNull { try { JSONObject(it) } catch (_: JSONException) { null } }
        val first = lines.firstOrNull()?.takeIf { it.has("before") } ?: return null
        val state = lines.last { it.has("state") }
        val moves = lines.filter { it.has("from") }.map { Move(it.getString("from"), it.getString("to"), it.getLong("size")) }
        return MoveRun(
            file, first.getString("folder"), first.getJSONArray("before").objects().map(::knownBook),
            first.getJSONArray("names").objects().associate { it.getString("folder") to named(it) },
            moves.associateBy { it.from }.values.toList(), // the last word on a file counts
            MoveRun.State.valueOf(state.getString("state")), state.getLong("at"),
        )
    }

    private fun Move.toJson() = JSONObject().put("from", from).put("to", to).put("size", size)

    private fun state(state: MoveRun.State, at: Long) = JSONObject().put("state", state.name).put("at", at)
}
