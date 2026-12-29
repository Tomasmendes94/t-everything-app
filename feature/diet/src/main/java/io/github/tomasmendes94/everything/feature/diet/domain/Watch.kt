package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import java.time.ZoneId

/** The saved meals for the watch, the last used first. One without calories is left out: there is nothing to add. */
internal fun watchMeals(saved: List<Meal>): List<WatchMeal> =
    saved.sortedByDescending { it.added }.mapNotNull { meal -> meal.kcal?.let { WatchMeal(meal.id, meal.name, it, meal.slot.name) } }.take(MOST_MEALS)

/** What you tapped on the watch, as a meal of that moment. [saved] is the meal it was, or null when you deleted that or it was only calories. */
internal fun QuickAdd.toMeal(saved: Meal?): Meal {
    val slot = slotAt(at.toLocalTime())
    val added = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return saved?.copy(id = id, date = at.toLocalDate(), slot = slot, estimate = null, weighed = false, added = added, ask = null)
        ?: Meal(id, at.toLocalDate(), slot, name ?: "Quick add", ownKcal = kcal, added = added)
}

/** More than you scroll through on a watch. */
private const val MOST_MEALS = 30
