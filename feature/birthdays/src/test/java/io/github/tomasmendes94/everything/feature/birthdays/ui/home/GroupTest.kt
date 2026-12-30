package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GroupTest {
    private val today = LocalDate.of(2026, 12, 10)

    @Test
    fun `today, the rest of this month, and later`() {
        assertEquals(Group.TODAY, Group.of(today, today))
        assertEquals(Group.THIS_MONTH, Group.of(LocalDate.of(2026, 12, 31), today))
        assertEquals(Group.LATER, Group.of(LocalDate.of(2027, 1, 1), today))
        assertEquals(Group.LATER, Group.of(LocalDate.of(2027, 12, 9), today))
    }
}
