package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import io.github.tomasmendes94.everything.feature.diet.data.Food
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchTest {
    private val before = LocalDate.of(2026, 11, 2)
    private val oats = Meal("m", before, Slot.BREAKFAST, "Oats", foods = listOf(Food("Oats", 60, 220), Food("Milk", 200, 100)), added = 5, weighed = true)

    @Test fun `the watch gets the meals with calories, the last used first`() {
        val soup = Meal("s", before, Slot.LUNCH, "Soup", ownKcal = 250, added = 9)
        val unknown = Meal("u", before, Slot.LUNCH, "Salad", added = 10)
        assertEquals(listOf(WatchMeal("s", "Soup", 250, "LUNCH"), WatchMeal("m", "Oats", 320, "BREAKFAST")), watchMeals(listOf(oats, soup, unknown)))
    }

    @Test fun `a saved meal is logged with its foods, at the moment of the tap`() {
        val tap = QuickAdd("t", LocalDateTime.of(2027, 1, 4, 20, 0), 320, mealId = "m", name = "Oats")
        val meal = tap.toMeal(oats)
        assertEquals(oats.copy(id = "t", date = LocalDate.of(2027, 1, 4), slot = Slot.DINNER, weighed = false, added = meal.added), meal)
    }

    @Test fun `what was tapped still counts when the saved meal is gone, and calories have no name`() {
        val tap = QuickAdd("t", LocalDateTime.of(2027, 1, 4, 13, 0), 320, mealId = "m", name = "Oats")
        assertEquals("Oats" to 320, tap.toMeal(null).let { it.name to it.kcal })
        assertEquals("Quick add" to 320, tap.copy(mealId = null, name = null).toMeal(null).let { it.name to it.kcal })
    }
}
