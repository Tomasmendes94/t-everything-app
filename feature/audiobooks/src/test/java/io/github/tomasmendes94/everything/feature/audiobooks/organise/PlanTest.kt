package io.github.tomasmendes94.everything.feature.audiobooks.organise

import io.github.tomasmendes94.everything.feature.audiobooks.library.Entry
import io.github.tomasmendes94.everything.feature.audiobooks.library.FileInfo
import io.github.tomasmendes94.everything.feature.audiobooks.library.isAudio
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val infos = mutableMapOf<String, FileInfo>()
    private var entries = emptyList<Entry>()

    private fun folder(vararg files: String) {
        entries = files.map { Entry(it, it, audio = isAudio(it, null), size = 1) }
        entries.filter { it.audio }.forEach { infos.putIfAbsent(it.path, FileInfo(60_000)) }
    }

    private fun plan(vararg wanted: Wanted?) = planMoves(wanted.toList(), entries, infos)
    private fun List<PlannedBook>.moves() = flatMap { it.moves }.associate { it.from to it.to }

    @Test fun `author, title, files`() {
        folder("dune 1.mp3", "dune 2.mp3", "x/other.mp3", "x/third.mp3")
        val plan = plan(Wanted("Frank Herbert", "Dune: the book?", listOf("dune 1.mp3", "dune 2.mp3")), Wanted(null, "Other", listOf("x/other.mp3")))
        assertEquals(
            mapOf("dune 1.mp3" to "Frank Herbert/Dune - the book/dune 1.mp3", "dune 2.mp3" to "Frank Herbert/Dune - the book/dune 2.mp3", "x/other.mp3" to "Other/other.mp3"),
            plan.moves(),
        )
        assertFalse(plan.any { it.numbered })
    }

    @Test fun `what is in place stays there`() {
        folder("frank herbert/Dune/1.mp3", "frank herbert/Dune/2.mp3", "A/B/CD1/1.mp3", "A/B/CD2/1.mp3", "A/B/cover.jpg")
        assertEquals(emptyList<PlannedBook>(), plan(Wanted("Frank Herbert", "Dune", listOf("frank herbert/Dune/1.mp3", "frank herbert/Dune/2.mp3")), Wanted("A", "B", listOf("A/B/CD1/1.mp3", "A/B/CD2/1.mp3")), null))
    }

    @Test fun `numbers only for another order or the same name`() {
        folder("a.mp3", "b.mp3", "CD1/1.mp3", "CD2/1.mp3")
        val plan = plan(Wanted(null, "Dune", listOf("b.mp3", "a.mp3")), Wanted(null, "Two", listOf("CD1/1.mp3", "CD2/1.mp3")))
        assertEquals(mapOf("b.mp3" to "Dune/01 - b.mp3", "a.mp3" to "Dune/02 - a.mp3", "CD1/1.mp3" to "Two/01 - 1.mp3", "CD2/1.mp3" to "Two/02 - 1.mp3"), plan.moves())
        assertTrue(plan.all { it.numbered })
    }

    @Test fun `numbers when the tags say another order`() {
        infos["d/a.mp3"] = FileInfo(1, track = "2")
        infos["d/b.mp3"] = FileInfo(1, track = "1")
        folder("d/a.mp3", "d/b.mp3")
        assertEquals(mapOf("d/a.mp3" to "d/01 - a.mp3", "d/b.mp3" to "d/02 - b.mp3"), plan(Wanted(null, "d", listOf("d/a.mp3", "d/b.mp3"))).moves())
    }

    @Test fun `old numbers make way for new ones`() {
        folder("d/01 - a.mp3", "d/02 - b.mp3", "e/01 - Track.mp3", "e/02 - Track.mp3")
        assertEquals(mapOf("d/02 - b.mp3" to "d/01 - b.mp3", "d/01 - a.mp3" to "d/02 - a.mp3"), plan(Wanted(null, "d", listOf("d/02 - b.mp3", "d/01 - a.mp3"))).moves())
        assertEquals(listOf("e/01 - 02 - Track.mp3", "e/02 - 01 - Track.mp3"), plan(Wanted(null, "e", listOf("e/02 - Track.mp3", "e/01 - Track.mp3"))).single().moves.map { it.to })
    }

    @Test fun `a name that is taken by something else`() {
        folder("Dune/1.mp3", "x/1.mp3")
        assertEquals(mapOf("x/1.mp3" to "Dune/01 - 1.mp3"), plan(Wanted(null, "Dune", listOf("x/1.mp3"))).moves())
    }

    @Test fun `the same author and title is the same book`() {
        folder("part b.mp3", "part a.mp3")
        val book = plan(Wanted("H", "Dune", listOf("part b.mp3")), Wanted("h ", "dune", listOf("part a.mp3"))).single()
        assertEquals(listOf("part a.mp3", "part b.mp3"), book.files)
        assertEquals(listOf(1, 0), book.from)
        assertEquals(listOf("h/dune/part a.mp3", "h/dune/part b.mp3"), book.moves.map { it.to })
    }

    @Test fun `covers go along from a folder that is one book`() {
        folder("Dune x/CD1/1.mp3", "Dune x/CD1/cover.jpg", "Dune x/CD2/2.mp3", "Dune x/CD2/cover.jpg", "Dune x/Scans/map.pdf", "mix/a.mp3", "mix/b.mp3", "mix/a.jpg", "loose.jpg")
        assertEquals(
            mapOf(
                "Dune x/CD1/1.mp3" to "Dune/1.mp3", "Dune x/CD2/2.mp3" to "Dune/2.mp3", "Dune x/CD1/cover.jpg" to "Dune/cover.jpg",
                "Dune x/CD2/cover.jpg" to "Dune/cover (2).jpg", "Dune x/Scans/map.pdf" to "Dune/Scans/map.pdf", "mix/a.mp3" to "A/a.mp3",
            ),
            plan(Wanted(null, "Dune", listOf("Dune x/CD1/1.mp3", "Dune x/CD2/2.mp3")), Wanted(null, "A", listOf("mix/a.mp3"))).moves(),
        )
    }

    @Test fun `names that Android takes`() {
        mapOf("AC/DC" to "AC DC", "...And Justice" to "And Justice", "What?" to "What", "It: \"2\"" to "It - 2", "Mr." to "Mr", " " to "Unknown", "Ação" to "Ação", "a\\b|c" to "a b c")
            .forEach { (text, name) -> assertEquals(name, safeName(text)) }
        assertTrue(safeName("é".repeat(300)).toByteArray().size <= 120)
        folder("x.mp3")
        assertEquals("A/Book - Part 2", plan(Wanted("A", "Part 2", listOf("x.mp3"))).single().folder)
    }

    @Test fun `a folder is not divided over two questions`() {
        folder(*(1..300).map { "a/$it.mp3" }.toTypedArray(), *(1..300).map { "b/$it.mp3" }.toTypedArray(), *(1..1100).map { "c/$it.mp3" }.toTypedArray(), "loose.mp3")
        val portions = portions(infos)
        assertEquals(infos.keys, portions.flatten().toSet())
        assertEquals(infos.size, portions.sumOf { it.size })
        assertTrue(portions.all { it.size <= 500 })
        assertEquals(1, portions.count { portion -> portion.any { it.startsWith("a/") } })
        assertEquals(1, portions.count { portion -> portion.any { it.startsWith("b/") } })
    }

    private fun fields(json: JSONObject) = json.keys().asSequence().associateWith { json.get(it).toString() }

    @Test fun `question and answer`() {
        infos["a.mp3"] = FileInfo(3_700_000, "t", "al", "reader", "author", "3/12")
        folder("a.mp3", "b.mp3")
        val question = question(listOf("a.mp3", "b.mp3"), infos).getJSONArray("files")
        assertEquals(fields(JSONObject("""{"id":0,"path":"a.mp3","minutes":62,"title":"t","album":"al","artist":"author","track":"3/12"}""")), fields(question.getJSONObject(0)))
        assertEquals(fields(JSONObject("""{"id":1,"path":"b.mp3","minutes":1}""")), fields(question.getJSONObject(1)))
        val answer = JSONObject("""{"books":[{"author":null,"title":"B","files":[1,7,1]},{"author":"A","title":"Again","files":[1]}]}""")
        assertEquals(listOf(Wanted(null, "B", listOf("b.mp3"))), wantedFrom(answer, listOf("a.mp3", "b.mp3")))
    }
}
