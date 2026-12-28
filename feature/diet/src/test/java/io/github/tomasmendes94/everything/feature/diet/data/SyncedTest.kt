package io.github.tomasmendes94.everything.feature.diet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class SyncedTest {
    private val day = LocalDate.of(2027, 1, 4)

    /** As Firestore gives it back: whole numbers as Long, no empty fields. */
    private fun Any?.stored(): Any? = when (this) {
        is Int -> toLong()
        is Map<*, *> -> filterValues { it != null }.mapValues { it.value.stored() }
        is List<*> -> map { it.stored() }
        else -> this
    }

    @Suppress("UNCHECKED_CAST")
    private fun Meal.roundTrip() = Meal.from(id, fields().stored() as Map<String, Any?>)

    @Test fun `a meal is read back as it was written`() {
        val simple = Meal("a", day, Slot.LUNCH, "Soup", ownKcal = 250, added = 5)
        val detailed = Meal("b", day, Slot.DINNER, "Fish and rice", foods = listOf(Food("Hake", 180, 160), Food("Rice", 150, 195), Food("Salad")))
        assertEquals(simple, simple.roundTrip())
        assertEquals(detailed, detailed.roundTrip())
    }

    @Test fun `a meal that waits for its estimate is read back as it was written`() {
        val waiting = Meal("a", day, Slot.LUNCH, "Lunch", ask = Ask("q", "", "two of these", photo = true, keep = true))
        assertEquals(waiting, waiting.roundTrip())
        assertNull(Meal.from("a", mapOf("name" to "x", "slot" to "LUNCH", "date" to "2027-01-04", "ask" to mapOf("typed" to "x")))?.ask)
    }

    @Test fun `an answer fills in the calories and leaves the rest of the meal`() {
        val answer = MealEstimate("Chicken with rice", listOf(Food("Chicken", 150, 250, 210, 300), Food("Rice", 180, 234, 190, 290)))
        val typed = Meal("a", day, Slot.DINNER, "frango, arroz", ownKcal = 3, added = 5, ask = Ask("q", "frango, arroz"))
        assertEquals(Meal("a", day, Slot.DINNER, "frango, arroz", foods = answer.foods, added = 5), typed.answered(answer))
        // Only a photo without a name takes the name, and only a photo is checked against the scale.
        val photo = Meal("a", day, Slot.LUNCH, "Lunch", weighed = true, ask = Ask("q", "", photo = true))
        assertEquals(Meal("a", day, Slot.LUNCH, "Chicken with rice", foods = answer.foods, estimate = 484), photo.answered(answer))
    }

    @Test fun `without an answer the meal keeps what it had and says so`() {
        val again = Meal("a", day, Slot.LUNCH, "Soup", ownKcal = 250, ask = Ask("q", "Soup"))
        val failed = again.copy(ask = Ask("q", "Soup", failed = true))
        assertEquals(failed, again.answered(null))
        assertEquals(failed, again.answered(MealEstimate("", emptyList())))
        assertEquals(250, failed.kcal)
    }

    @Test fun `the calories of a meal are those of its foods, if all are known`() {
        assertEquals(250, Meal("a", day, Slot.LUNCH, "Soup", ownKcal = 250).kcal)
        assertEquals(355, Meal("a", day, Slot.LUNCH, "x", ownKcal = 9, foods = listOf(Food("Hake", 180, 160), Food("Rice", 150, 195))).kcal)
        assertNull(Meal("a", day, Slot.LUNCH, "x", foods = listOf(Food("Hake", 180, 160), Food("Salad"))).kcal)
        assertNull(Meal("a", day, Slot.LUNCH, "Soup").kcal)
    }

    @Test fun `another amount of a food changes its calories`() {
        assertEquals(Food("Rice", 100, 130), Food("Rice", 150, 195).withGrams(100))
        assertEquals(Food("Rice", null, 195), Food("Rice", 150, 195).withGrams(null))
        assertEquals(Food("Rice", 100, 195), Food("Rice", null, 195).withGrams(100))
        assertEquals(Food("Rice", 100, null), Food("Rice", 150, null).withGrams(100))
    }

    @Test fun `incomplete or odd documents are left out instead of crashing`() {
        assertNull(Meal.from("a", emptyMap()))
        assertNull(Meal.from("a", mapOf("name" to "x", "slot" to "LUNCH", "date" to "soon")))
        assertNull(Meal.from("a", mapOf("name" to "x", "slot" to "TEA", "date" to "2027-01-04")))
        assertEquals(
            Meal("a", day, Slot.LUNCH, "x", foods = listOf(Food("Rice"))),
            Meal.from("a", mapOf("name" to "x", "slot" to "LUNCH", "date" to "2027-01-04", "kcal" to -5L, "foods" to listOf(3L, mapOf("name" to "Rice", "kcal" to "a lot")))),
        )
        assertNull(Weight.from(mapOf("date" to "2027-01-04")))
        assertEquals(Weight(day, 80.0), Weight.from(mapOf("date" to "2027-01-04", "kg" to 80L)))
    }

    @Test fun `settings have sensible defaults`() {
        assertEquals(DietSettings(), DietSettings.from(mapOf("weightMinute" to 5000L)))
        assertEquals(setOf(DayOfWeek.SUNDAY), DietSettings.from(mapOf("weightDays" to listOf(7L, 9L))).weightDays)
        assertEquals(emptySet<DayOfWeek>(), DietSettings.from(mapOf("weightDays" to emptyList<Long>())).weightDays)
    }
}
