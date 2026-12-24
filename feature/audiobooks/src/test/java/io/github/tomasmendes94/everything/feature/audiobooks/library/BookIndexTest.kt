package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BookIndexTest {
    private var next = 0
    private val empty = Index("tree", "Audiobooks")

    private fun look(index: Index, vararg files: Pair<String, Long>, run: MoveRun? = null): Index {
        val groups = groupBooks(files.map { (path, size) -> Entry(path, path, audio = true, size = size) }) { FileInfo(1000) }
        return nextIndex(index, groups, run, { FileInfo(it.size * 10) }, { null }) { "new${next++}" }
    }

    private fun Index.ids() = books.associate { it.files.first().path to it.id }

    @Test fun `a book keeps its ID when you move or rename it`() {
        val first = look(empty, "Dune/1.mp3" to 1, "Dune/2.mp3" to 2, "x.mp3" to 3)
        val dune = first.ids().getValue("Dune/1.mp3")
        val x = first.ids().getValue("x.mp3")
        assertEquals(mapOf("Herbert/Dune!/1.mp3" to dune, "x.mp3" to x), look(first, "Herbert/Dune!/1.mp3" to 1, "Herbert/Dune!/2.mp3" to 2, "x.mp3" to 3).ids())
        assertEquals("other tags", dune, look(first, "Dune/1.mp3" to 10, "Dune/2.mp3" to 20).ids()["Dune/1.mp3"])
        assertEquals("numbered", x, look(first, "a/01 - x.mp3" to 3).ids()["a/01 - x.mp3"])
        assertEquals("another file", 3, look(first, "Dune/1.mp3" to 1, "y.mp3" to 9, "x.mp3" to 3).ids().values.toSet().size)
    }

    @Test fun `books that are away for a while`() {
        val first = look(empty, "Dune/1.mp3" to 1, "x.mp3" to 3)
        val gone = look(first)
        assertEquals(emptyList<Audiobook>(), gone.books)
        assertEquals(first.ids(), look(gone, "Dune/1.mp3" to 1, "x.mp3" to 3).ids())
        assertEquals(first.ids()["x.mp3"], look(gone, "sub/x.mp3" to 3).ids()["sub/x.mp3"])
    }

    @Test fun `the same names and sizes in two folders stay apart`() {
        val first = look(empty, "a/1.mp3" to 1, "a/2.mp3" to 1, "b/1.mp3" to 1, "b/2.mp3" to 1)
        assertEquals(2, first.ids().values.toSet().size)
        val moved = look(first, "b/1.mp3" to 1, "b/2.mp3" to 1, "c/1.mp3" to 1, "c/2.mp3" to 1)
        assertEquals(mapOf("b/1.mp3" to first.ids()["b/1.mp3"], "c/1.mp3" to first.ids()["a/1.mp3"]), moved.ids())
        assertEquals("a copy is another book", 3, look(first, "a/1.mp3" to 1, "a/2.mp3" to 1, "b/1.mp3" to 1, "b/2.mp3" to 1, "c/1.mp3" to 1).ids().values.toSet().size)
    }

    @Test fun `the ID stays with most of the files`() {
        val first = look(empty, "a/1.mp3" to 1, "a/2.mp3" to 2, "a/3.mp3" to 3)
        val split = look(first, "a/1.mp3" to 1, "b/2.mp3" to 2, "b/3.mp3" to 3)
        assertEquals(first.books.single().id, split.ids()["b/2.mp3"])
        assertEquals(emptyList<Joined>(), split.joined)
    }

    @Test fun `parts that become one book`() {
        val first = look(empty, "Dune b.mp3" to 20, "Dune a.mp3" to 10, "other.mp3" to 5)
        val ids = first.ids()
        val joined = look(first, "Dune/Dune a.mp3" to 10, "Dune/Dune b.mp3" to 20, "other.mp3" to 5)
        val new = joined.ids().getValue("Dune/Dune a.mp3")
        assertFalse("the parts keep their progress for an undo", new in ids.values)
        assertEquals(listOf(Joined(new, listOf(ids.getValue("Dune a.mp3") to 0L, ids.getValue("Dune b.mp3") to 100L))), joined.joined)
        assertEquals("said once, and kept", joined.joined, look(joined, "Dune/Dune a.mp3" to 10, "Dune/Dune b.mp3" to 20).joined)
    }

    @Test fun `in another folder a path says nothing`() {
        val first = look(empty, "1.mp3" to 1, "x.mp3" to 3)
        val other = first.inFolder("other", "Other")
        assertEquals(emptyList<Audiobook>(), other.books)
        val there = look(other, "1.mp3" to 77, "sub/x.mp3" to 3)
        assertEquals(first.ids()["x.mp3"], there.ids()["sub/x.mp3"])
        assertEquals(false, there.ids()["1.mp3"] == first.ids()["1.mp3"])
        assertEquals(first.ids()["1.mp3"], look(there.inFolder("tree", "x"), "1.mp3" to 1).ids()["1.mp3"])
        assertEquals(first, first.inFolder("tree", "x"))
    }

    @Test fun `the index is the same after saving`() {
        val book = Audiobook("a", "T", null, listOf(AudioFile("p", "u", 1, 2, "t"), AudioFile("q", "v", 3, 4)), listOf(Chapter("c", 0)), "cover")
        val index = Index("f", "n", listOf(KnownBook("a", listOf(KnownFile("p", 1)), Named("T", null)), KnownBook("b", emptyList())), listOf(book), listOf(Joined("a", listOf("b" to 5L))), "s")
        assertEquals(index, index(JSONObject(index.toJson().toString())))
        val info = FileInfo(1, "a", null, "c", null, "3/12", "1", listOf(Chapter("x", 9)), true)
        assertEquals(info, fileInfo(JSONObject(info.toJson().toString())))
        assertEquals(3 to 1, info.trackNumber to info.discNumber)
    }
}
