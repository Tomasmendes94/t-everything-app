package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupingTest {
    private val infos = mutableMapOf<String, FileInfo>()

    private fun groups(vararg paths: String) = groupBooks(paths.map { Entry(it, it, audio = true, size = 1) }, ::info)
    private fun info(file: Entry) = infos[file.path] ?: FileInfo(1000)
    private fun List<Group>.paths() = map { group -> group.files.map { it.path } }
    private fun book(vararg paths: String) = bookOf("id", groups(*paths).single(), null, null, ::info)

    @Test fun `a folder is a book, and so is a loose file`() {
        assertEquals(
            listOf(listOf("a.mp3"), listOf("CD1/x.mp3"), listOf("Herbert/Dune/2.mp3", "Herbert/Dune/10.mp3"), listOf("Herbert/Other/1.mp3")),
            groups("Herbert/Dune/10.mp3", "a.mp3", "Herbert/Other/1.mp3", "Herbert/Dune/2.mp3", "CD1/x.mp3").paths(),
        )
    }

    @Test fun `discs belong to the folder around them`() {
        val group = groups("Dune/CD10/1.mp3", "Dune/CD2/Part 1/1.mp3", "Dune/CD2/Part 2/1.mp3", "Dune/CD1/2.mp3").single()
        assertEquals("Dune", group.folder)
        assertEquals(listOf("Dune/CD1/2.mp3", "Dune/CD2/Part 1/1.mp3", "Dune/CD2/Part 2/1.mp3", "Dune/CD10/1.mp3"), group.files.map { it.path })
    }

    @Test fun `track numbers decide, when every file has its own`() {
        infos["d/a.mp3"] = FileInfo(1, track = "2/3")
        infos["d/b.mp3"] = FileInfo(1, track = "3/3")
        infos["d/c.mp3"] = FileInfo(1, track = "1/3")
        assertEquals(listOf("d/c.mp3", "d/a.mp3", "d/b.mp3"), groups("d/a.mp3", "d/b.mp3", "d/c.mp3").paths().single())
        infos["d/b.mp3"] = FileInfo(1, track = "2/3")
        assertEquals(listOf("d/a.mp3", "d/b.mp3", "d/c.mp3"), groups("d/a.mp3", "d/b.mp3", "d/c.mp3").paths().single())
        infos["d/b.mp3"] = FileInfo(1)
        assertEquals(listOf("d/a.mp3", "d/b.mp3", "d/c.mp3"), groups("d/a.mp3", "d/b.mp3", "d/c.mp3").paths().single())
    }

    @Test fun `tracks that start again on each disc`() {
        listOf("d/CD1/x.mp3" to "1", "d/CD1/a.mp3" to "2", "d/CD2/x.mp3" to "1", "d/CD2/a.mp3" to "2").forEach { (path, track) -> infos[path] = FileInfo(1, track = track) }
        assertEquals(listOf("d/CD1/x.mp3", "d/CD1/a.mp3", "d/CD2/x.mp3", "d/CD2/a.mp3"), groups("d/CD1/a.mp3", "d/CD1/x.mp3", "d/CD2/a.mp3", "d/CD2/x.mp3").paths().single())
    }

    @Test fun `names that T numbered win from the tags`() {
        infos["d/01 - a.mp3"] = FileInfo(1, track = "2")
        infos["d/02 - b.mp3"] = FileInfo(1, track = "1")
        assertEquals(listOf("d/01 - a.mp3", "d/02 - b.mp3"), groups("d/01 - a.mp3", "d/02 - b.mp3").paths().single())
    }

    @Test fun `title and author`() {
        infos["Dune x/1.mp3"] = FileInfo(1, album = "Dune", artist = "Reader", albumArtist = "Frank Herbert")
        infos["Dune x/2.mp3"] = FileInfo(1, album = "DUNE")
        assertEquals("Dune" to "Frank Herbert", book("Dune x/1.mp3", "Dune x/2.mp3").run { title to author })
        infos["Dune x/2.mp3"] = FileInfo(1, album = "Dune disc 2")
        assertEquals("Dune x", book("Dune x/1.mp3", "Dune x/2.mp3").title)
        assertEquals("the storm", book("01_the_storm.mp3").title)
        assertNull(book("01_the_storm.mp3").author)
        infos["01_the_storm.mp3"] = FileInfo(1, title = "The Storm!")
        assertEquals("The Storm!", book("01_the_storm.mp3").title)
        val named = bookOf("id", groups("Dune x/1.mp3").single(), Named("Mine", null), null, ::info)
        assertEquals("Mine" to null, named.title to named.author)
    }

    @Test fun `one chapter per file, unless there are some inside`() {
        assertEquals(listOf(Chapter("One", 0), Chapter("Two", 1000)), book("d/01 One.mp3", "d/02 Two.mp3").chapters)
        assertEquals(emptyList<Chapter>(), book("one.mp3").chapters)
        infos["d/01 One.mp3"] = FileInfo(1000, title = "Dune")
        infos["d/02 Two.mp3"] = FileInfo(1000, title = "Dune")
        assertEquals(listOf("One", "Two"), book("d/01 One.mp3", "d/02 Two.mp3").chapters.map { it.title })
        infos["d/02 Two.mp3"] = FileInfo(1000, title = "Second", chapters = listOf(Chapter("a", 20), Chapter("b", 500), Chapter("past the end", 5000)))
        assertEquals(listOf(Chapter("Dune", 0), Chapter("a", 1000), Chapter("b", 1500)), book("d/01 One.mp3", "d/02 Two.mp3").chapters)
        infos["one.mp3"] = FileInfo(1000, chapters = listOf(Chapter("a", 20), Chapter("b", 500)))
        assertEquals(listOf(Chapter("a", 0), Chapter("b", 500)), book("one.mp3").chapters)
    }

    @Test fun `the cover of a folder comes before its other images`() {
        val images = listOf("d/back.jpg", "d/Folder.jpg", "d/a.png", "d/cover.jpg").map { Entry(it, it) }
        assertEquals(listOf("d/cover.jpg", "d/Folder.jpg", "d/a.png", "d/back.jpg"), coverImages(groups("d/1.mp3").single(), images).map { it.path })
        assertEquals(listOf("Dune.JPG"), coverImages(groups("dune.mp3").single(), listOf(Entry("a.jpg", ""), Entry("Dune.JPG", ""))).map { it.path })
    }
}
