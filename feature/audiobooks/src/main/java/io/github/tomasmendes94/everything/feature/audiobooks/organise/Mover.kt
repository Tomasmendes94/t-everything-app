package io.github.tomasmendes94.everything.feature.audiobooks.organise

import io.github.tomasmendes94.everything.feature.audiobooks.library.Disk
import io.github.tomasmendes94.everything.feature.audiobooks.library.Entry
import io.github.tomasmendes94.everything.feature.audiobooks.library.Move
import io.github.tomasmendes94.everything.feature.audiobooks.library.byPath
import io.github.tomasmendes94.everything.feature.audiobooks.library.fileName
import io.github.tomasmendes94.everything.feature.audiobooks.library.join
import io.github.tomasmendes94.everything.feature.audiobooks.library.key
import io.github.tomasmendes94.everything.feature.audiobooks.library.parentOf
import io.github.tomasmendes94.everything.feature.audiobooks.library.whereNow
import java.io.IOException

/**
 * Carries out moves. Nothing is ever written over: a place that is taken is not used, and Android itself refuses it as well.
 * [beforeMove] gets each move just before it is made; [entries] is everything in the folder now.
 */
internal class Mover(private val disk: Disk, entries: List<Entry>, private val beforeMove: (Move) -> Unit) {
    private val here = byPath(entries).toMutableMap()

    /** Returns the files that could not be moved. */
    fun move(moves: List<Move>, progress: (done: Int) -> Unit): List<Move> = each(moves, progress) { it.from to it.to }

    /** Puts back what [moves] did, from wherever each file got to. Files that are gone are not in the answer. */
    fun undo(moves: List<Move>, progress: (done: Int) -> Unit): List<Move> =
        each(moves.reversed().filter { whereNow(it, here) != null }, progress) { whereNow(it, here)?.let { now -> now to it.from } }

    /** A place can be taken by a file that is still to be moved itself, so go round until it does not get any further. */
    private fun each(moves: List<Move>, progress: (Int) -> Unit, step: (Move) -> Pair<String, String>?): List<Move> {
        val failed = mutableListOf<Move>()
        var left = moves
        var done = 0
        while (left.isNotEmpty()) {
            val waiting = left.filter { move ->
                try {
                    val (from, to) = step(move) ?: throw IOException("The file is gone")
                    if (!go(from, to, move.size)) return@filter true
                } catch (_: IOException) {
                    failed += move
                }
                progress(++done)
                false
            }
            if (waiting.size == left.size) break
            left = waiting
        }
        return failed + left
    }

    /** False when the place is taken. */
    private fun go(from: String, to: String, size: Long): Boolean {
        if (key(from) == key(to)) return true
        val file = here[key(from)]?.takeIf { !it.folder && it.size == size } ?: throw IOException("The file is gone")
        if (key(to) in here) return false
        val source = parentOf(from)
        val target = parentOf(to)
        val name = fileName(to)
        val moveFirst = key(join(target, file.name)) !in here
        if (source != target && !moveFirst && key(join(source, name)) in here) return false
        val folder = folder(target)

        beforeMove(Move(file.path, to, size))
        val moved = when {
            key(source) == key(target) -> update(file, disk.rename(file, name))
            moveFirst -> update(file, disk.move(file, folder(source), folder)).let { if (it.name == name) it else update(it, disk.rename(it, name)) }
            else -> update(file, disk.rename(file, name)).let { update(it, disk.move(it, folder(source), folder)) }
        }
        // Android found another name better. The file has to be found again under that one.
        if (key(moved.path) != key(to)) beforeMove(Move(file.path, moved.path, size))
        return true
    }

    private fun update(old: Entry, now: Entry): Entry {
        here -= key(old.path)
        here[key(now.path)] = now
        return now
    }

    /** An existing folder keeps how its name is written. */
    private fun folder(path: String): Entry {
        here[key(path)]?.let { return if (it.folder) it else throw IOException("A file has the name of the folder") }
        val made = disk.createFolder(folder(parentOf(path)), fileName(path))
        here[key(made.path)] = made
        if (key(made.path) != key(path)) throw IOException("Android gave the folder another name")
        return made
    }
}
