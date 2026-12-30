package io.github.tomasmendes94.everything.feature.audiobooks.player

import io.github.tomasmendes94.everything.feature.audiobooks.library.AudioFile
import io.github.tomasmendes94.everything.feature.audiobooks.library.Chapter
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BooksTest {
    @Test
    fun timesReadWell() {
        assertEquals("3:12:40", clock(11_560_000))
        assertEquals("12:05", clock(725_900))
        assertEquals("0:00", clock(-5))
        assertEquals("4 h 10 min", spoken(15_000_000))
        assertEquals("2 h", spoken(7_200_000))
        assertEquals("40 s", spoken(40_000))
        assertEquals(listOf("1×", "1.25×", "0.8×", "3×"), listOf(1f, 1.25f, 0.8f, 3f).map(::speedText))
        val day = LocalDate.of(2026, 1, 2)
        fun at(date: LocalDate) = dayAndTime(date.atTime(21, 40).toInstant(ZoneOffset.UTC).toEpochMilli(), day, ZoneOffset.UTC)
        assertEquals(listOf("Today 21:40", "Yesterday 21:40", "24 Dec 2025 21:40"), listOf(day, day.minusDays(1), LocalDate.of(2025, 12, 24)).map(::at))
    }

    @Test
    fun timeLeftIsAtTheSpeedOfTheBook() {
        assertEquals("1 h 20 min left", book().leftText(BookProgress(positionMs = 3_600_000, speed = 1.5f)))
        assertEquals("Finished", book().leftText(BookProgress(finished = true)))
    }

    @Test
    fun placeSaysChapterAndTime() {
        val book = book()
        assertEquals("Part 2 · 1:30:00 of 3:00:00", book.chapterAndPlace(BookProgress(positionMs = 5_400_000, playedAt = 1)))
        assertEquals("Not started · 3 h", book.chapterAndPlace(BookProgress()))
        assertEquals("Finished · 3 h", book.chapterAndPlace(BookProgress(positionMs = 10_800_000, playedAt = 1, finished = true)))
        assertEquals("Part 2 of 3", book.parts().partOfAll(5_400_000))
        assertEquals("The crossing · 2 of 2", listOf(Chapter("Chapter 1", 0), Chapter("The crossing", 10)).partOfAll(10))
        assertNull(emptyList<Chapter>().partOfAll(0))
    }

    @Test
    fun currentThenRecentThenNewThenFinished() {
        val books = listOf("new b", "New a", "done", "old", "recent", "current").map { book(it) }
        val progress = mapOf(
            "current" to BookProgress(playedAt = 1), "recent" to BookProgress(playedAt = 9), "old" to BookProgress(playedAt = 3),
            "done" to BookProgress(playedAt = 10, finished = true),
        )
        assertEquals(listOf("current", "recent", "old", "New a", "new b", "done"), books.inOrder(progress, "current").map { it.id })
        assertEquals("recent", books.lastPlayed(progress)?.id)
        assertNull(books.lastPlayed(emptyMap()))
    }

    @Test
    fun searchLooksAtTitleAuthorAndFileNames() {
        fun of(title: String, author: String?, path: String) = book(title).copy(author = author, files = listOf(AudioFile(path, "", 1, 1)))
        val books = listOf(of("Os Maias", "Eça de Queirós", "a.mp3"), of("Bobiverse", "Dennis E. Taylor", "Bobiverse/All These Worlds.m4b"), of("Hilldiggers", null, "b.mp3"))
        fun find(query: String) = books.matching(query).map { it.title }
        assertEquals(listOf("Os Maias"), find(" queiros MAIAS "))
        assertEquals(listOf("Bobiverse"), find("these worlds"))
        assertEquals(listOf("Hilldiggers"), find("dig"))
        assertEquals("the kind of file says nothing", emptyList<String>(), find("mp3"))
        assertEquals(books, books.matching("  "))
    }

    @Test
    fun jumpsBetweenChaptersOrFiles() {
        val files = book().parts()
        assertEquals(listOf(Chapter("Part 1", 0), Chapter("Part 2", 3_600_000), Chapter("Part 3", 7_200_000)), files)
        assertEquals(emptyList<Chapter>(), book("a", 60).parts())
        assertEquals(3_600_000, files.previousFrom(3_700_000))
        assertEquals("Only just in it", 0, files.previousFrom(3_602_000))
        assertEquals(7_200_000L, files.nextFrom(3_600_000))
        assertNull(files.nextFrom(7_200_000))
    }

    @Test
    fun theSleepTimerFadesOut() {
        assertEquals(1f, fade(60_000))
        assertEquals(0.5f, fade(FADE_MS / 2))
        assertEquals(0f, fade(-10))
        val end = book().endOfChapter(3_000_000)
        assertEquals(3_600_000, end.endMs)
        assertEquals(300_000, end.leftMs(BookProgress(positionMs = 3_000_000, speed = 2f)))
        assertEquals("The last one ends with the book", 10_800_000, book().endOfChapter(10_000_000).endMs)
    }
}
