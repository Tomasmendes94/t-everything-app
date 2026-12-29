package io.github.tomasmendes94.everything.wear

import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class DiaryTest {
    private val now = LocalDateTime.of(2027, 1, 4, 13, 0)
    private val today = now.toLocalDate()
    private val entry = QuickAdd("a", now, 100)

    private fun day(eaten: Int, vararg handled: Pair<String, Int>) = WatchDay(today, eaten, null, false, listOf(50, 100, 250), mapOf(*handled))

    @Test
    fun `a tap counts once, before and after the phone has it`() {
        val tapped = Diary(day(500)).add(entry)
        assertEquals(600, tapped.eaten(today))
        // Figures that left the phone before it got the entry.
        assertEquals(630, tapped.received(day(530)).eaten(today))
        val done = tapped.received(day(600, "a" to QuickAdd.ADDED))
        assertEquals(600, done.eaten(today))
        assertEquals(emptyList<QuickAdd>(), done.waiting())
        // Later figures no longer mention it, because the watch took the entry away.
        assertEquals(700, done.received(day(700)).eaten(today))
    }

    @Test
    fun `undo takes off only what the phone counted`() {
        val before = Diary(day(500)).add(entry).undo("a")
        assertEquals(500, before.eaten(today))
        // The phone had already saved it when you undid it.
        val late = before.received(day(600, "a" to QuickAdd.ADDED))
        assertEquals(500, late.eaten(today))
        assertEquals(listOf(entry.copy(undone = true)), late.waiting())
        assertEquals(500, late.received(day(500, "a" to QuickAdd.UNDONE)).eaten(today))
    }

    @Test
    fun `a new day starts at zero, and yesterday's entries still wait`() {
        val tomorrow = today.plusDays(1)
        val diary = Diary(day(500)).add(entry)
        assertEquals(0, diary.eaten(tomorrow))
        assertEquals(listOf(entry), diary.received(day(0).copy(date = today.plusDays(9))).waiting())
    }

    @Test
    fun `undo is offered for the last entry, for ten minutes`() {
        val diary = Diary().add(entry).add(QuickAdd("b", now.plusMinutes(1), 50))
        assertEquals("b", diary.undoable(now.plusMinutes(2))?.id)
        assertEquals("a", diary.undo("b").undoable(now.plusMinutes(2))?.id)
        assertNull(diary.undoable(now.plusMinutes(11)))
    }

    @Test
    fun `the meals for this time of day come first, and of these the last used`() {
        val soup = WatchMeal("s", "Soup", 250, "LUNCH")
        val oats = WatchMeal("o", "Oats", 420, "BREAKFAST")
        val fish = WatchMeal("f", "Fish", 500, "LUNCH")
        val diary = Diary(day(0).copy(meals = listOf(soup, oats, fish)))
        assertEquals(listOf(oats, soup, fish), diary.meals(8))
        assertEquals(listOf(soup, fish, oats), diary.meals(13))
        assertEquals(emptyList<WatchMeal>(), Diary().meals(13))
    }

    @Test
    fun `it is the same after a restart`() {
        val diary = Diary(day(500, "x" to 1)).add(entry).undo("a")
        assertEquals(diary, Diary.from(diary.toJson()))
        assertEquals(Diary(), Diary.from(Diary().toJson()))
    }
}
