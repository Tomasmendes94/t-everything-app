package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class PlannerTest {
    private val monday = LocalDate.of(2027, 1, 4)

    private fun meal(date: LocalDate, name: String = "Soup") = Meal(newMealId(date), date, Slot.LUNCH, name, 250)

    @Test fun `a week starts on Monday`() {
        assertEquals(monday, monday.monday())
        assertEquals(monday, monday.plusDays(6).monday())
    }

    @Test fun `copying a week keeps the day of the week`() {
        val meals = listOf(meal(monday), meal(monday.plusDays(5), "Fish"))
        val copies = copyToNextWeek(meals, emptySet())
        assertEquals(listOf(monday.plusDays(7) to "Soup", monday.plusDays(12) to "Fish"), copies.map { it.date to it.name })
    }

    @Test fun `copying again adds nothing, also week after week`() {
        val meals = listOf(meal(monday), meal(monday))
        val once = copyToNextWeek(meals, emptySet())
        assertEquals(2, once.map { it.id }.distinct().size)
        assertEquals(once.map { it.id }, copyToNextWeek(meals, emptySet()).map { it.id })
        assertEquals(emptyList<Meal>(), copyToNextWeek(meals, once.mapTo(HashSet()) { it.id }))
        assertEquals(meals[0].id.length, copyToNextWeek(once, emptySet())[0].id.length)
    }

    @Test fun `the day's calories say what is missing`() {
        assertEquals(Eaten(500, 1), Eaten.of(listOf(meal(monday), meal(monday), meal(monday).copy(ownKcal = null))))
    }

    @Test fun `saved meals for this meal of the day come first, then the last used`() {
        fun saved(name: String, slot: Slot, used: Long) = meal(monday, name).copy(slot = slot, added = used)
        val meals = listOf(saved("Apple", Slot.SNACK, 1), saved("Porridge", Slot.BREAKFAST, 2), saved("Toast", Slot.BREAKFAST, 3), saved("Soup", Slot.LUNCH, 4))
        assertEquals(listOf("Toast", "Porridge", "Soup", "Apple"), suggestions(meals, "", Slot.BREAKFAST).map { it.name })
        assertEquals(listOf("Soup"), suggestions(meals, " soup ", Slot.BREAKFAST).map { it.name })
    }

    @Test fun `the slot follows the time of day`() {
        assertEquals(Slot.BREAKFAST, slotAt(LocalTime.of(8, 0)))
        assertEquals(Slot.LUNCH, slotAt(LocalTime.of(13, 30)))
        assertEquals(Slot.SNACK, slotAt(LocalTime.of(16, 30)))
        assertEquals(Slot.DINNER, slotAt(LocalTime.of(20, 0)))
    }
}
