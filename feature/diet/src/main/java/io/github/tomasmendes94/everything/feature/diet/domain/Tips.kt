package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Tip
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

internal const val TIP_DAYS = 14L

/** At most one tip a week, and only when there is something to base it on. */
internal fun tipIsDue(tips: List<Tip>, days: List<DayBalance>, today: LocalDate): Boolean =
    tips.none { it.date > today.minusDays(7) } && days.count { it.eaten != null } >= 5

/** The summary the AI gets: no names, no photos, only days with their figures and what was eaten. */
internal fun tipInput(days: List<DayBalance>, meals: List<Meal>, weights: List<Weight>, tips: List<Tip>): JSONObject = JSONObject()
    .put("days", JSONArray(days.map { day ->
        JSONObject()
            .put("date", day.date.toString())
            .put("weekday", day.date.dayOfWeek.name.lowercase())
            .put("eatenKcal", day.eaten?.takeIf { it.mealsWithoutKcal == 0 }?.kcal)
            .put("burnedKcal", day.burned?.kcal)
            .put("steps", day.measured.steps)
            .put("exerciseMinutes", day.measured.exerciseMinutes)
            .put("plannedActivity", day.plan)
            .put("weightKg", weights.firstOrNull { it.date == day.date }?.kg)
            .put("meals", JSONArray(meals.filter { it.date == day.date }.map { "${it.slot.title}: ${it.name}" + it.kcal?.let { kcal -> ", $kcal kcal" }.orEmpty() }))
    }))
    .put("earlierTips", JSONArray(tips.sortedByDescending { it.date }.take(4).map { it.text }))
