package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.ActivityDay
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.Measured
import io.github.tomasmendes94.everything.feature.diet.data.Profile
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map

/** [estimated] means that no app measured it and T worked it out. */
internal data class Burned(val kcal: Int, val estimated: Boolean)

/** One day, as the balance sees it. */
internal data class DayBalance(val date: LocalDate, val eaten: Eaten?, val burned: Burned?, val measured: Measured, val plan: String?) {
    /** Calories eaten minus burned. Null when one of the two is not fully known. */
    val balance: Int? get() = if (eaten == null || eaten.mealsWithoutKcal > 0 || burned == null) null else eaten.kcal - burned.kcal
}

/** What a body at rest burns in a day (Mifflin-St Jeor). */
internal fun restingKcal(profile: Profile, kg: Double, year: Int): Double? {
    val height = profile.heightCm ?: return null
    val birthYear = profile.birthYear ?: return null
    val male = profile.male ?: return null
    return 10 * kg + 6.25 * height - 5 * (year - birthYear) + if (male) 5 else -161
}

/**
 * The total an app measured, if there is one. Otherwise an estimate: rest plus the active calories an app
 * measured, or a day of sitting (1.2 times rest) plus the steps. The part of today that is over counts for today.
 */
internal fun burned(date: LocalDate, measured: Measured, profile: Profile, kg: Double?, dayFraction: Double = 1.0): Burned? {
    val resting = kg?.let { restingKcal(profile, it, date.year) }?.times(dayFraction)
    // An app that only counts its own workouts gives a total that is lower than rest. That is not a day's total.
    measured.totalKcal?.takeIf { resting == null || it > 0.9 * resting }?.let { return Burned(it, estimated = false) }
    if (resting == null) return null
    val active = measured.activeKcal ?: return Burned((1.2 * resting + stepsKcal(measured.steps ?: 0, profile.heightCm ?: 170, kg)).roundToInt(), estimated = true)
    return Burned((resting + active).roundToInt(), estimated = true)
}

/** Walking costs about half a kcal per kg and km on top of rest; a step is about 0.41 of your height. */
private fun stepsKcal(steps: Int, heightCm: Int, kg: Double): Double = steps * heightCm * 0.0000041 * 0.5 * kg

internal fun dayBalances(
    days: List<LocalDate>,
    meals: List<Meal>,
    activity: Map<LocalDate, ActivityDay>,
    profile: Profile,
    weights: List<Weight>,
    today: LocalDate,
    dayFraction: Double,
): List<DayBalance> {
    val mealsByDay = meals.groupBy { it.date }
    return days.map { date ->
        val measured = activity[date]?.measured ?: Measured()
        // The weight on the day itself or before it; otherwise the first one after.
        val kg = (weights.lastOrNull { it.date <= date } ?: weights.firstOrNull())?.kg
        DayBalance(
            date = date,
            eaten = mealsByDay[date]?.let(Eaten::of),
            burned = burned(date, measured, profile, kg, if (date == today) dayFraction else 1.0),
            measured = measured,
            plan = activity[date]?.plan,
        )
    }
}

internal data class Average(val eaten: Int, val burned: Int, val daysCounted: Int, val estimated: Boolean) {
    val balance get() = eaten - burned
}

/** Over the days of which both sides are known. Null when there are none. */
internal fun average(days: List<DayBalance>): Average? {
    val counted = days.filter { it.balance != null }
    if (counted.isEmpty()) return null
    return Average(
        counted.map { it.eaten!!.kcal }.average().roundToInt(),
        counted.map { it.burned!!.kcal }.average().roundToInt(),
        counted.size,
        counted.any { it.burned!!.estimated },
    )
}

/** What you burn on a usual day, from the week before the last of [days]. Null when it is not known for any of them. */
internal fun usualBurned(days: List<DayBalance>): Burned? = days.dropLast(1).takeLast(7).mapNotNull { it.burned }.ifEmpty { null }
    ?.let { known -> Burned(known.map { it.kcal }.average().roundToInt(), known.any { it.estimated }) }

/** What the balance says your weight did between two times on the scale, against what the scale says. */
internal data class ScaleCheck(val expectedKg: Double, val actualKg: Double, val from: LocalDate, val to: LocalDate) {
    val agrees get() = abs(expectedKg - actualKg) <= 1.0
}

/** A kilogram of body weight is about this many calories. */
private const val KCAL_PER_KG = 7700.0
const val CHECK_DAYS = 21L

/** The real check on the calories, over the three weeks before [today]. Null when too little is known for it. */
internal fun scaleCheck(days: List<DayBalance>, weights: List<Weight>, today: LocalDate): ScaleCheck? {
    val start = today.minusDays(CHECK_DAYS)
    val recent = weights.filter { it.date in start..today }
    val first = recent.firstOrNull() ?: return null
    val last = recent.last()
    val between = ChronoUnit.DAYS.between(first.date, last.date)
    if (between < 14) return null
    val average = average(days.filter { it.date >= first.date && it.date < last.date }) ?: return null
    if (average.daysCounted < between * 2 / 3) return null
    return ScaleCheck(average.balance * between / KCAL_PER_KG, last.kg - first.kg, first.date, last.date)
}
