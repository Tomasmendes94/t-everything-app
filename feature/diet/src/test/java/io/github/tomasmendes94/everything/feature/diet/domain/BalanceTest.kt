package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.ActivityDay
import io.github.tomasmendes94.everything.feature.diet.data.Food
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Measured
import io.github.tomasmendes94.everything.feature.diet.data.Profile
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.data.Tip
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceTest {
    private val today = LocalDate.of(2027, 1, 24)
    private val profile = Profile(heightCm = 178, birthYear = 1987, male = true)

    private fun meal(date: LocalDate, kcal: Int?) = Meal("$date-$kcal", date, Slot.LUNCH, "Soup", kcal)

    private fun days(count: Long, eaten: Int, burned: Int) = (count downTo 1).map { back ->
        DayBalance(today.minusDays(back), Eaten(eaten, 0), Burned(burned, false), Measured(), null)
    }

    @Test fun `rest follows Mifflin-St Jeor`() {
        assertEquals(1717.5, restingKcal(profile, 80.0, 2027)!!, 0.01)
        assertEquals(1551.5, restingKcal(profile.copy(male = false), 80.0, 2027)!!, 0.01)
        assertNull(restingKcal(profile.copy(heightCm = null), 80.0, 2027))
    }

    @Test fun `a measured total counts, without needing a profile`() {
        assertEquals(Burned(2400, false), burned(today, Measured(totalKcal = 2400), profile, 80.0))
        assertEquals(Burned(2400, false), burned(today, Measured(totalKcal = 2400), Profile(), null))
    }

    @Test fun `a total below rest is only part of the day, so T estimates`() =
        assertEquals(Burned(2018, true), burned(today, Measured(activeKcal = 300, totalKcal = 350), profile, 80.0))

    @Test fun `without a measured total T estimates from steps`() {
        assertEquals(Burned(2061, true), burned(today, Measured(), profile, 80.0))
        assertEquals(Burned(2353, true), burned(today, Measured(steps = 10_000), profile, 80.0))
        assertNull(burned(today, Measured(steps = 10_000), profile, null))
        assertNull(burned(today, Measured(steps = 10_000), Profile(), 80.0))
    }

    @Test fun `half a day of rest at noon`() = assertEquals(Burned(1031, true), burned(today, Measured(), profile, 80.0, dayFraction = 0.5))

    @Test fun `a day counts only when both sides are known`() {
        val yesterday = today.minusDays(1)
        val balances = dayBalances(
            listOf(yesterday.minusDays(2), yesterday.minusDays(1), yesterday),
            listOf(meal(yesterday.minusDays(1), 900), meal(yesterday.minusDays(1), null), meal(yesterday, 900), meal(yesterday, 1000)),
            mapOf(yesterday to ActivityDay(yesterday, "Run", Measured(totalKcal = 2300))),
            profile, listOf(Weight(yesterday, 80.0)), today, 0.5,
        )
        assertEquals(listOf(null, null, -400), balances.map { it.balance })
        assertEquals("Run", balances.last().plan)
        assertEquals(Average(1900, 2300, 1, false), average(balances))
        assertNull(average(balances.take(2)))
    }

    @Test fun `the scale confirms the balance or not`() {
        val days = days(21, eaten = 1900, burned = 2400) // 500 a day less, 20 days: 1.3 kg
        val start = Weight(today.minusDays(21), 81.0)
        val agrees = scaleCheck(days, listOf(start, Weight(today.minusDays(1), 79.8)), today)!!
        assertEquals(-1.3, agrees.expectedKg, 0.01)
        assertEquals(-1.2, agrees.actualKg, 0.01)
        assertEquals(today.minusDays(21) to today.minusDays(1), agrees.from to agrees.to)
        assertTrue(agrees.agrees)
        assertFalse(scaleCheck(days, listOf(start, Weight(today.minusDays(1), 81.1)), today)!!.agrees)
    }

    @Test fun `no verdict from too little`() {
        val weights = listOf(Weight(today.minusDays(21), 81.0), Weight(today.minusDays(1), 79.8))
        assertNull(scaleCheck(days(21, 1900, 2400), weights.take(1), today))
        assertNull(scaleCheck(days(21, 1900, 2400), listOf(weights[0], Weight(today.minusDays(10), 80.0)), today))
        assertNull(scaleCheck(days(8, 1900, 2400), weights, today))
    }

    @Test fun `one tip a week, once there is something to go on`() {
        val days = days(5, 1900, 2400)
        assertTrue(tipIsDue(emptyList(), days, today))
        assertTrue(tipIsDue(listOf(Tip(today.minusDays(7), "x", true)), days, today))
        assertFalse(tipIsDue(listOf(Tip(today.minusDays(6), "x", true)), days, today))
        assertFalse(tipIsDue(emptyList(), days(4, 1900, 2400), today))
    }

    @Test fun `the summary for the tip leaves out what is not known`() {
        val yesterday = today.minusDays(1)
        val day = DayBalance(yesterday, Eaten(900, 1), Burned(2300, true), Measured(steps = 5000), null)
        val input = tipInput(listOf(day), listOf(meal(yesterday, 900), meal(yesterday, null)), emptyList(), listOf(Tip(yesterday, "Walk", true)))
        val sent = input.getJSONArray("days").getJSONObject(0)
        assertFalse(sent.has("eatenKcal")) // one meal has no calories
        assertEquals(5000, sent.getInt("steps"))
        assertEquals("""["Lunch: Soup, 900 kcal","Lunch: Soup"]""", sent.getJSONArray("meals").toString())
        assertEquals("""["Walk"]""", input.getJSONArray("earlierTips").toString())
    }

    @Test fun `weighed meals show how good the estimates are`() {
        fun weighed(estimate: Int?, actual: Int?) = meal(today, actual).copy(estimate = estimate, weighed = true)
        assertNull(PhotoCheck.of(listOf(meal(today, 500).copy(estimate = 400), weighed(null, 500), weighed(400, null))))
        assertEquals(PhotoCheck(2, totalPercent = 0, typicalPercent = 20), PhotoCheck.of(listOf(weighed(400, 500), weighed(600, 500))))
        assertEquals(PhotoCheck(1, totalPercent = -20, typicalPercent = 20), PhotoCheck.of(listOf(weighed(400, 500))))
    }

    @Test fun `a day's range covers estimated and exact meals`() {
        val photo = Meal("p", today, Slot.LUNCH, "Rice", foods = listOf(Food("Rice", 150, 195, 170, 230), Food("Egg", 50, 70)))
        assertEquals(240..300, photo.range)
        assertNull(meal(today, 100).range)
        assertEquals(340..400, Eaten.of(listOf(photo, meal(today, 100))).range)
        assertEquals(Food("Rice", 75, 98, 85, 115), photo.foods[0].withGrams(75))
    }

    @Test fun `the usual burned is the average of the week before today`() {
        fun day(back: Long, burned: Burned?) = DayBalance(today.minusDays(back), null, burned, Measured(), null)
        assertNull(usualBurned(listOf(day(1, null), day(0, Burned(500, true)))))
        val days = listOf(day(8, Burned(9000, true)), day(7, Burned(2000, false))) + (6L downTo 2L).map { day(it, null) } + day(1, Burned(2500, false)) + day(0, Burned(500, true))
        assertEquals(Burned(2250, false), usualBurned(days))
    }
}
