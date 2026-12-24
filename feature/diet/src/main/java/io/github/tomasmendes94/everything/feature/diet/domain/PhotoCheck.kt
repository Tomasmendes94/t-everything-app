package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.Meal
import kotlin.math.abs
import kotlin.math.roundToInt

/** The AI's estimates against the meals you weighed. [totalPercent] is above 0 when they are too high. */
internal data class PhotoCheck(val meals: Int, val totalPercent: Int, val typicalPercent: Int) {
    companion object {
        fun of(meals: List<Meal>): PhotoCheck? {
            val pairs = meals.filter { it.weighed }.mapNotNull { meal ->
                val actual = meal.kcal?.takeIf { it > 0 } ?: return@mapNotNull null
                meal.estimate?.let { it to actual }
            }
            if (pairs.isEmpty()) return null
            return PhotoCheck(
                meals = pairs.size,
                totalPercent = (100.0 * pairs.sumOf { it.first } / pairs.sumOf { it.second } - 100).roundToInt(),
                typicalPercent = pairs.map { (estimate, actual) -> abs(100.0 * estimate / actual - 100) }.average().roundToInt(),
            )
        }
    }
}
