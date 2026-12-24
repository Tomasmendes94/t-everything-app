package io.github.tomasmendes94.everything.feature.audiobooks.organise

import io.github.tomasmendes94.everything.feature.audiobooks.library.Disk
import io.github.tomasmendes94.everything.feature.audiobooks.library.Entry
import io.github.tomasmendes94.everything.feature.audiobooks.library.FileInfo
import io.github.tomasmendes94.everything.feature.audiobooks.library.Index
import io.github.tomasmendes94.everything.feature.audiobooks.library.Joined
import io.github.tomasmendes94.everything.feature.audiobooks.library.Move
import io.github.tomasmendes94.everything.feature.audiobooks.library.MoveLog
import io.github.tomasmendes94.everything.feature.audiobooks.library.MoveRun
import io.github.tomasmendes94.everything.feature.audiobooks.library.fileName
import io.github.tomasmendes94.everything.feature.audiobooks.library.groupBooks
import io.github.tomasmendes94.everything.feature.audiobooks.library.isAudio
import io.github.tomasmendes94.everything.feature.audiobooks.library.join
import io.github.tomasmendes94.everything.feature.audiobooks.library.key
import io.github.tomasmendes94.everything.feature.audiobooks.library.nextIndex
import io.github.tomasmendes94.everything.feature.audiobooks.library.parentOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** T being killed: nothing after this happens. */
private class Killed : RuntimeException()

/** A folder in memory that behaves like Android's: it never writes over a file, and gives a name that is taken another ending. */
private class FakeDisk(vararg files: Pair<String, Long>) : Disk {
    val entries = LinkedHashMap<String, Entry>()
    var changesLeft = Int.MAX_VALUE
    var broken: String? = null

    init {
        entries[""] = Entry("", "", folder = true)
        files.forEach { (path, size) ->
            generateSequence(parentOf(path)) { parentOf(it) }.takeWhile { it.isNotEmpty() }.forEach { entries.putIfAbsent(key(it), Entry(it, it, folder = true)) }
            put(path, size)
        }
    }

    private fun put(path: String, size: Long) = Entry(path, path, audio = isAudio(path, null), size = size).also { entries[key(path)] = it }
    fun files() = entries.values.filter { !it.folder }.associate { it.path to it.size }
    fun walk() = entries.values.toList()

    private fun change(file: Entry, to: String): Entry {
        if (changesLeft-- == 0) throw Killed()
        if (file.name == broken) throw IOException("broken")
        assertNotNull("moved something that is not there", entries.remove(key(file.path)))
        return put(to, file.size)
    }

    override fun createFolder(parent: Entry, name: String): Entry {
        if (changesLeft-- == 0) throw Killed()
        val path = join(parent.path, name)
        check(key(path) !in entries)
        return Entry(path, path, folder = true).also { entries[key(path)] = it }
    }

    override fun move(file: Entry, from: Entry, to: Entry): Entry {
        assertEquals(parentOf(file.path), from.path)
        val path = join(to.path, file.name)
        if (key(path) in entries) throw IOException("Already exists")
        return change(file, path)
    }

    override fun rename(file: Entry, name: String): Entry {
        val path = join(parentOf(file.path), name)
        return change(file, if (key(path) in entries) "$path (1)" else path)
    }
}

class MoverTest {
    @get:Rule val folder = TemporaryFolder()
    private val log by lazy { MoveLog(File(folder.root, "moves")) }
    private var clock = 0L
    private var ids = 0

    private fun info(entry: Entry) = FileInfo(entry.size * 1000)

    /** What the library does at every look at the folder. */
    private fun look(index: Index, disk: FakeDisk): Index {
        val run = log.latest(index.folder)?.takeIf { it.state != MoveRun.State.SETTLED }
        val next = nextIndex(index, groupBooks(disk.walk().filter { it.audio }, ::info), run?.takeIf { it.key != index.settled }, ::info, { null }) { "id${ids++}" }
        run?.let { log.settle(it, disk.walk(), clock++) }
        return next
    }

    private fun organise(index: Index, disk: FakeDisk, wanted: List<Wanted?>): List<Move> {
        val plan = planMoves(wanted, disk.walk(), disk.walk().filter { it.audio }.associate { it.path to info(it) })
        val run = log.start(index.folder, touched(index, plan), plan.associate { key(it.folder) to it.named }, clock++)
        return Mover(disk, disk.walk()) { log.add(run, it) }.move(plan.flatMap { it.moves }) {}
    }

    private fun undo(disk: FakeDisk): List<Move> {
        val run = log.latest("tree")!!
        log.undoing(run, clock++)
        return Mover(disk, disk.walk()) {}.undo(run.moves) {}
    }

    private fun mess() = FakeDisk(
        "Dune b.mp3" to 20, "Dune a.mp3" to 10, "box/CD1/1.mp3" to 5, "box/CD2/1.mp3" to 5, "box/cover.jpg" to 1, "mix/x.mp3" to 7, "mix/y.mp3" to 8, "z/z.mp3" to 9,
    )
    private val wanted = listOf(
        Wanted("Herbert", "Dune", listOf("Dune a.mp3", "Dune b.mp3")), Wanted(null, "Box", listOf("box/CD1/1.mp3", "box/CD2/1.mp3")),
        Wanted("Y", "Why", listOf("mix/y.mp3")), Wanted("X", "Ex", listOf("mix/x.mp3")),
    )
    private fun Index.idOf(path: String) = books.single { book -> book.files.any { it.path == path } }.id

    @Test fun `tidy up, and put everything back`() {
        val disk = mess()
        val start = disk.files()
        val before = look(Index("tree", "T"), disk)
        assertEquals(emptyList<Move>(), organise(before, disk, wanted))
        val after = look(before, disk)
        assertEquals(
            mapOf(
                "Herbert/Dune/Dune a.mp3" to 10L, "Herbert/Dune/Dune b.mp3" to 20L, "box/CD1/1.mp3" to 5L, "box/CD2/1.mp3" to 5L, "box/cover.jpg" to 1L,
                "X/Ex/x.mp3" to 7L, "Y/Why/y.mp3" to 8L, "z/z.mp3" to 9L,
            ),
            disk.files(),
        )
        val a = before.idOf("Dune a.mp3")
        val dune = after.idOf("Herbert/Dune/Dune a.mp3")
        assertTrue(before.books.none { it.id == dune })
        assertEquals(dune, after.idOf("Herbert/Dune/Dune b.mp3"))
        assertEquals(listOf(Joined(dune, listOf(a to 0L, before.idOf("Dune b.mp3") to 10_000L))), after.joined)
        assertEquals("Dune" to "Herbert", after.books.single { it.id == dune }.run { title to author })
        assertEquals(before.idOf("box/CD1/1.mp3"), after.idOf("box/CD2/1.mp3"))

        assertEquals(emptyList<Move>(), undo(disk))
        val back = look(after, disk)
        assertEquals(start, disk.files())
        assertEquals(before.books, back.books)
        assertNull(log.latest("tree"))

        organise(back, disk, wanted)
        val again = look(back, disk)
        assertEquals("the parts, not the joined book of the first time", listOf(a, before.idOf("Dune b.mp3")), again.joined.last().parts.map { it.first })
    }

    @Test fun `killed at any moment, nothing is lost and all of it can be undone`() {
        var killed = true
        var changes = 0
        while (killed) {
            File(folder.root, "moves").deleteRecursively()
            val disk = mess()
            val start = disk.files()
            val before = look(Index("tree", "T"), disk)
            disk.changesLeft = changes++
            killed = try {
                organise(before, disk, wanted)
                false
            } catch (_: Killed) {
                true
            }
            disk.changesLeft = Int.MAX_VALUE
            // Also when it was killed after the index was saved, but before the log was closed.
            val files = log.latest("tree")!!.file.readText()
            val once = look(before, disk)
            log.latest("tree")?.file?.writeText(files)
            val after = look(once, disk)
            assertEquals(once.copy(settled = null), after.copy(settled = null))
            assertEquals(start.values.sorted(), disk.files().values.sorted())
            val known = before.books.map { it.id }.toSet()
            // "mix" was two books, so one of those has to get a new ID. So does Dune, once its parts are one book.
            val new = after.books.filter { it.id !in known }.flatMap { book -> book.files.map { fileName(it.path) } }
            assertTrue("$new is new after $changes changes", (new - setOf("Dune a.mp3", "Dune b.mp3")).let { it.size <= 1 && it.all { name -> name in listOf("x.mp3", "y.mp3") } })

            // And the undo is killed as well, at its second change.
            if (log.latest("tree") != null) {
                disk.changesLeft = 1
                try { undo(disk) } catch (_: Killed) {}
                disk.changesLeft = Int.MAX_VALUE
                val halfway = look(after, disk)
                if (log.latest("tree") != null) assertEquals(emptyList<Move>(), undo(disk))
                val back = look(halfway, disk)
                assertEquals(start, disk.files())
                assertEquals(before.books, back.books)
            } else {
                assertEquals(start, disk.files())
            }
        }
        assertTrue(changes > 8)
    }

    @Test fun `one file that fails does not stop the rest`() {
        val disk = mess().apply { broken = "Dune a.mp3" }
        val before = look(Index("tree", "T"), disk)
        assertEquals(listOf("Dune a.mp3"), organise(before, disk, wanted).map { it.from })
        assertTrue("Herbert/Dune/Dune b.mp3" in disk.files())
        val after = look(before, disk)
        assertEquals(before.idOf("Dune b.mp3"), after.idOf("Herbert/Dune/Dune b.mp3"))
        assertEquals(before.idOf("Dune a.mp3"), after.idOf("Dune a.mp3"))
    }

    @Test fun `never over another file`() {
        val disk = FakeDisk("a/1.mp3" to 1, "b/1.mp3" to 2)
        val move = Move("a/1.mp3", "b/1.mp3", 1)
        assertEquals(listOf(move), Mover(disk, disk.walk()) {}.move(listOf(move)) {})
        assertEquals(mapOf("a/1.mp3" to 1L, "b/1.mp3" to 2L), disk.files())
        val changed = Move("a/1.mp3", "c/1.mp3", 99)
        assertEquals("it is another file by now", listOf(changed), Mover(disk, disk.walk()) {}.move(listOf(changed)) {})
    }

    @Test fun `names that are passed on`() {
        val disk = FakeDisk("d/01 - a.mp3" to 1, "d/a.mp3" to 2, "x/a.mp3" to 3)
        val moves = listOf(Move("d/a.mp3", "d/01 - a.mp3", 2), Move("d/01 - a.mp3", "d/02 - a.mp3", 1), Move("x/a.mp3", "d/a.mp3", 3))
        val start = disk.files()
        assertEquals(emptyList<Move>(), Mover(disk, disk.walk()) {}.move(moves) {})
        assertEquals(mapOf("d/01 - a.mp3" to 2L, "d/02 - a.mp3" to 1L, "d/a.mp3" to 3L), disk.files())
        assertEquals(emptyList<Move>(), Mover(disk, disk.walk()) {}.undo(moves) {})
        assertEquals(start, disk.files())
    }

    @Test fun `a file you deleted meanwhile does not stop the undo`() {
        val disk = mess()
        val before = look(Index("tree", "T"), disk)
        organise(before, disk, wanted)
        val after = look(before, disk)
        disk.entries.remove(key("X/Ex/x.mp3"))
        assertEquals(emptyList<Move>(), undo(disk))
        val back = look(after, disk)
        assertNull(log.latest("tree"))
        assertEquals(before.books.map { it.id }.toSet() - before.idOf("mix/x.mp3") + before.idOf("mix/y.mp3"), back.books.map { it.id }.toSet())
    }

    @Test fun `half a line in the log is a move that was not made`() {
        val run = log.start("tree", emptyList(), emptyMap(), 1)
        log.add(run, Move("a", "b", 1))
        run.file.appendText("{\"from\":\"c\",\"t")
        log.undoing(run, 2)
        val read = log.latest("tree")!!
        assertEquals(listOf(Move("a", "b", 1)), read.moves)
        assertEquals(MoveRun.State.UNDOING, read.state)
        assertNull(log.latest("another folder"))
    }
}
