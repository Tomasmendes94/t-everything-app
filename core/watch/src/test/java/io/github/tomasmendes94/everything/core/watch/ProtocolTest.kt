package io.github.tomasmendes94.everything.core.watch

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ProtocolTest {
    @Test
    fun `the other side reads what was sent`() {
        val day = WatchDay(LocalDate.of(2027, 1, 4), 1240, 1980, true, listOf(50, 100, 250), mapOf("a" to 1), sent = 123)
        assertEquals(day, WatchDay.from(day.toBytes()))
        assertEquals(day.copy(burned = null), WatchDay.from(day.copy(burned = null).toBytes()))
        val entry = QuickAdd("a", LocalDateTime.of(2027, 1, 4, 13, 0), 100, undone = true)
        assertEquals(entry, QuickAdd.from(entry.toBytes()))
        val app = WatchApp(2000, "0.20", "No space")
        assertEquals(app, WatchApp.from(app.toBytes()))
        assertEquals(app.copy(problem = null), WatchApp.from(app.copy(problem = null).toBytes()))
    }
}
