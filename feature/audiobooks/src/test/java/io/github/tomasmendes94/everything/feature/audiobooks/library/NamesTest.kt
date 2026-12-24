package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    private fun sorted(vararg names: String) = names.toList().shuffled().sortedWith(naturalOrder)

    @Test fun `2 comes before 10, whatever the case`() {
        listOf(
            listOf("Track 1", "track 2", "Track 10"),
            listOf("Dune/2.mp3", "Dune 2/1.mp3"),
            listOf("a/CD2/1.mp3", "a/CD10/1.mp3"),
            listOf("20230101000000000000001.mp3", "20230101000000000000002.mp3"),
            listOf("1", "1a", "2"),
        ).forEach { assertEquals(it, sorted(*it.toTypedArray())) }
        assertTrue(naturalOrder.compare("01", "1") != 0)
    }

    @Test fun `what is audio`() {
        assertTrue(isAudio("a.M4B", "application/octet-stream"))
        assertTrue(isAudio("a", "audio/mpeg"))
        assertFalse(isAudio("a.wma", "audio/x-ms-wma"))
        assertFalse(isAudio("list.m3u", "audio/x-mpegurl"))
        assertFalse(isAudio("cover.jpg", "image/jpeg"))
        assertFalse(isAudio("a.txt", null))
    }

    @Test fun `folders that are a piece of a book`() {
        mapOf("CD1" to 1, "Disc 2" to 2, "disk_03" to 3, "Part 3" to 3, "(CD 4)" to 4, "Parte 2" to 2).forEach { (name, number) -> assertEquals(name, number, partNumber(name)) }
        listOf("Dune", "Part 1 - The Fellowship", "Book 2", "CD", "Party 3").forEach { assertNull(it, partNumber(it)) }
        assertEquals(2, partNumber("Dune - CD2", "Dune"))
        assertNull(partNumber("Dune - CD2", "Frank Herbert"))
    }

    @Test fun `tidy names`() {
        mapOf(
            "01 - The storm.mp3" to "The storm", "03_-_the_storm.mp3" to "the storm", "01.The.Storm.mp3" to "The Storm", "007.mp3" to "007",
            "1984.m4b" to "1984", "12 Rules for Life.m4b" to "12 Rules for Life", "02 Chapter.mp3" to "Chapter", "Dr. No.mp3" to "Dr. No",
        ).forEach { (file, tidy) -> assertEquals(tidy, tidyName(file)) }
    }
}
