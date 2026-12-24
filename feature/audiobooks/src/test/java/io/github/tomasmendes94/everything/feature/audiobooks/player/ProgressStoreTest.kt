package io.github.tomasmendes94.everything.feature.audiobooks.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProgressStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val folder by lazy { File(temporary.root, "progress") }

    private val full = BookProgress(
        positionMs = 11_560_000, speed = 1.35f, playedAt = 1_790_000_000_000, finished = false,
        heard = listOf(Span(0, 5_000), Span(7_000, 11_560_000)), stretches = listOf(Stretch(1_790_000_000_000, 7_000, 11_560_000)),
        jump = Jump(origin = 4_000, landed = 7_000, at = 1_790_000_000_000, listenedMs = 30_000),
    )

    @Test
    fun readsBackWhatItWrote() {
        assertTrue(ProgressStore(folder).isEmpty())
        ProgressStore(folder).write("Author/Title: a “book”", full)
        ProgressStore(folder).write("b", BookProgress(1))
        ProgressStore(folder).write("b", BookProgress(2, finished = true))
        assertEquals(mapOf("Author/Title: a “book”" to full, "b" to BookProgress(2, finished = true)), ProgressStore(folder).read())
    }

    @Test
    fun whatWasRunningWhenTWasKilledStillCounts() {
        val playing = BookProgress(positionMs = 1_000).played(1_000, 50).reached(61_000, 60_050)
        ProgressStore(folder).write("a", playing)
        val after = ProgressStore(folder).read().getValue("a")
        assertNull(after.running)
        assertEquals(61_000, after.positionMs)
        assertEquals(listOf(Span(1_000, 61_000)), after.heard)
        assertEquals(listOf(Stretch(50, 1_000, 61_000)), after.stretches)
        // And it goes on from there as one heard part.
        assertEquals(listOf(Span(1_000, 90_000)), after.played(61_000, 70_000).paused(90_000, 99_000).heard)
    }

    @Test
    fun aBrokenOrHalfWrittenFileDoesNotTakeTheOthersWithIt() {
        ProgressStore(folder).write("a", full)
        File(folder, "broken.json").writeText("{\"id\": \"b\", \"posi")
        File(folder, "half.new").writeText("{")
        assertEquals(mapOf("a" to full), ProgressStore(folder).read())
    }
}
