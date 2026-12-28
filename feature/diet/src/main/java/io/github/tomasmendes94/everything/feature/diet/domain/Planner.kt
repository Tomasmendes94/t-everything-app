package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/** Weeks start on Monday. */
internal fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** The day is part of the ID, so that [copyToNextWeek] can derive the copy's ID from it. */
internal fun newMealId(date: LocalDate): String = "$date-${UUID.randomUUID().toString().take(8)}"

/**
 * The plan of one week moved to the next. Each copy's ID follows from the original's, so copying twice, or
 * on both devices while one is offline, does not give you every meal twice. Copies in [existing] are left out.
 */
internal fun copyToNextWeek(planned: List<Meal>, existing: Set<String>): List<Meal> = planned.map { meal ->
    val date = meal.date.plusWeeks(1)
    // The answer the original waits for does not come to the copy.
    meal.copy(id = "$date-${meal.id.takeLast(8)}", date = date, ask = meal.ask?.copy(failed = true))
}.filter { it.id !in existing }

/** The meal you most likely mean when you log one now. */
internal fun slotAt(time: LocalTime): Slot = when (time.hour) {
    in 5..10 -> Slot.BREAKFAST
    in 12..14 -> Slot.LUNCH
    in 19..22 -> Slot.DINNER
    else -> Slot.SNACK
}

/** The saved meals that fit what you [typed] so far: first those for the same meal of the day, and of these the last used. */
internal fun suggestions(saved: List<Meal>, typed: String, slot: Slot): List<Meal> =
    saved.filter { it.name.contains(typed.trim(), ignoreCase = true) }
        .sortedWith(compareByDescending<Meal> { it.slot == slot }.thenByDescending { it.added })

/** What you ate on one day. */
internal data class Eaten(val kcal: Int, val mealsWithoutKcal: Int, val range: IntRange? = null) {
    companion object {
        fun of(meals: List<Meal>) = Eaten(
            kcal = meals.sumOf { it.kcal ?: 0 },
            mealsWithoutKcal = meals.count { it.kcal == null },
            range = if (meals.none { it.range != null }) null
            else meals.sumOf { it.range?.first ?: it.kcal ?: 0 }..meals.sumOf { it.range?.last ?: it.kcal ?: 0 },
        )
    }
}
