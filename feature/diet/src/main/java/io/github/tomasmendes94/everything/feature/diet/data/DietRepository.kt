package io.github.tomasmendes94.everything.feature.diet.data

import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.data.ModuleStore
import io.github.tomasmendes94.everything.feature.diet.domain.Commute
import io.github.tomasmendes94.everything.feature.diet.domain.DayBalance
import io.github.tomasmendes94.everything.feature.diet.domain.Membership
import io.github.tomasmendes94.everything.feature.diet.domain.copyToNextWeek
import io.github.tomasmendes94.everything.feature.diet.domain.dayBalances
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/** Your meals, plans and weights, the same on every device. Flows give null while loading or signed out. */
class DietRepository(private val store: ModuleStore, scope: CoroutineScope) {
    /** What the weight reminders depend on. */
    data class Weighing(val settings: DietSettings, val weights: List<Weight>)

    /** Weights of about the last year, oldest first. The start is fixed, so that it is one query for all screens. */
    val weighing: StateFlow<Weighing?> = combine(
        store.settings,
        store.documents(WEIGHTS, Days(YearMonth.now().minusYears(1).atDay(1), FAR)),
    ) { settings, weights ->
        if (settings == null || weights == null) return@combine null
        Weighing(DietSettings.from(settings), weights.values.mapNotNull(Weight::from).sortedBy { it.date })
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The classes you planned, from the days around today on. For the reminders, so it is one query that stays. */
    val classes: StateFlow<List<PlannedClass>?> = activity(Days(LocalDate.now().minusDays(7), FAR))
        .map { days -> days?.values?.mapNotNull { it.sport }?.sortedBy { it.date } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    fun eaten(days: Days): Flow<List<Meal>?> = meals(MEALS, days)

    fun planned(days: Days): Flow<List<Meal>?> = meals(PLANNED, days)

    val saved: Flow<List<Meal>?> = store.documents(SAVED).map { documents ->
        documents?.mapNotNull { (id, fields) -> Meal.from(id, fields) }?.sortedBy { it.name.lowercase() }
    }

    fun activity(days: Days): Flow<Map<LocalDate, ActivityDay>?> = store.documents(DAYS, days).map { documents ->
        documents?.values?.mapNotNull(ActivityDay::from)?.associateBy { it.date }
    }

    internal class StoredTimetable(val date: LocalDate, val timetable: Timetable?)

    /** The classes on [date] as backend/classes last read them. */
    internal fun timetable(date: LocalDate): Flow<StoredTimetable?> = store.documents(TIMETABLE, Days(date, date)).map { documents ->
        documents?.let { StoredTimetable(date, it.values.firstOrNull()?.let(Timetable::from)) }
    }

    /** The tips of the last weeks, newest first. */
    fun tips(today: LocalDate): Flow<List<Tip>?> = store.documents(TIPS, Days(today.minusDays(60), FAR)).map { documents ->
        documents?.values?.mapNotNull(Tip::from)?.sortedByDescending { it.date }
    }

    internal data class Overview(val days: List<DayBalance>, val meals: List<Meal>, val weights: List<Weight>)

    /** Today and the [daysBefore] days before it, oldest first. */
    internal fun overview(today: LocalDate, daysBefore: Long): Flow<Overview?> {
        val range = Days(today.minusDays(daysBefore), today)
        return combine(eaten(range), activity(range), weighing) { meals, activity, weighing ->
            if (meals == null || activity == null || weighing == null) return@combine null
            val dates = (0..daysBefore).map(range.from::plusDays)
            val dayFraction = LocalTime.now().toSecondOfDay() / 86_400.0
            Overview(dayBalances(dates, meals, activity, weighing.settings.profile, weighing.weights, today, dayFraction), meals, weighing.weights)
        }
    }

    /** Null when there is none with this ID, or T cannot tell in time. */
    internal suspend fun savedMeal(id: String): Meal? = withTimeoutOrNull(3_000) { saved.filterNotNull().first() }?.firstOrNull { it.id == id }

    /** For reminders: waits for the data, but not forever, since an alarm has only a few seconds. */
    suspend fun loadedWeighing(): Weighing? = withTimeoutOrNull(3_000) { weighing.filterNotNull().first() }

    suspend fun loadedClasses(): List<PlannedClass>? = withTimeoutOrNull(3_000) { classes.filterNotNull().first() }

    fun saveEaten(meal: Meal) = store.save(MEALS, meal.id, meal.fields().paths())

    fun savePlanned(meal: Meal) = store.save(PLANNED, meal.id, meal.fields().paths())

    /** The meal in the log and in the plan, as far as it still waits for the answer to [askId]. Suspends while signed out. */
    internal suspend fun waiting(date: LocalDate, mealId: String, askId: String): List<Meal> =
        waitingIn(MEALS, date, mealId, askId) + waitingIn(PLANNED, date, mealId, askId)

    private suspend fun waitingIn(collection: String, date: LocalDate, mealId: String, askId: String): List<Meal> =
        meals(collection, Days(date, date)).filterNotNull().first().filter { it.id == mealId && it.ask?.id == askId && !it.ask.failed }

    /** Only writes what an answer changes, so that a change to the rest of the meal on another device stays. */
    internal suspend fun saveEstimate(date: LocalDate, mealId: String, askId: String, answer: MealEstimate?) {
        val answered = listOf(MEALS, PLANNED).flatMap { collection ->
            waitingIn(collection, date, mealId, askId).map { meal ->
                val new = meal.answered(answer)
                val before = meal.fields()
                store.save(collection, mealId, new.fields().filter { (name, value) -> before[name] != value }.paths())
                meal to new
            }
        }
        answered.firstOrNull { (meal, new) -> meal.ask?.keep == true && new.ask == null }?.let { (_, new) -> saveForReuse(new) }
    }

    /** Suspends for as long as there is no connection. */
    internal suspend fun sendChanges() = store.sync()

    /** Two saved meals with the same name are the same meal. */
    fun saveForReuse(meal: Meal) = store.save(
        SAVED, savedId(meal.name), meal.copy(estimate = null, weighed = false, added = System.currentTimeMillis(), ask = null).fields().paths(),
    )

    /** For a saved meal, "added" is when you last used it. */
    fun markUsed(savedId: String) = store.save(SAVED, savedId, mapOf(listOf("added") to System.currentTimeMillis()))

    fun deleteEaten(id: String) = store.delete(MEALS, id)

    fun deletePlanned(id: String) = store.delete(PLANNED, id)

    fun deleteSaved(id: String) = store.delete(SAVED, id)

    /** Copies meals and planned activities. Returns how many were added to the week that starts on [monday]. */
    suspend fun copyWeekBefore(monday: LocalDate): Int {
        val before = planned(Days(monday.minusWeeks(1), monday.minusDays(1))).filterNotNull().first()
        val existing = planned(Days(monday, monday.plusDays(6))).filterNotNull().first()
        val copies = copyToNextWeek(before, existing.mapTo(HashSet()) { it.id })
        copies.forEach(::savePlanned)
        val activities = activity(Days(monday.minusWeeks(1), monday.plusDays(6))).filterNotNull().first()
        val plans = (0L..6L).map(monday::plusDays).filter { activities[it]?.plan == null }
            .mapNotNull { day -> activities[day.minusWeeks(1)]?.plan?.let { day to it } }
        plans.forEach { (day, plan) -> planActivity(day, plan) }
        return copies.size + plans.size
    }

    fun saveWeight(date: LocalDate, kg: Double) =
        store.save(WEIGHTS, date.toString(), mapOf(listOf("date") to date.toString(), listOf("kg") to kg))

    fun deleteWeight(date: LocalDate) = store.delete(WEIGHTS, date.toString())

    /** In your own words, so it replaces a class. */
    fun planActivity(date: LocalDate, plan: String?) =
        store.save(DAYS, date.toString(), mapOf("date" to date.toString(), ActivityDay.PLAN to plan, ActivityDay.SPORT to null).paths())

    /** Makes a class the activity of its day. */
    fun planClass(sport: PlannedClass) = store.save(
        DAYS, sport.date.toString(), mapOf("date" to sport.date.toString(), ActivityDay.PLAN to sport.plan, ActivityDay.SPORT to sport.fields()).paths(),
    )

    /** Only writes the days that changed since they were last saved. */
    suspend fun saveMeasured(measured: Map<LocalDate, Measured>) {
        if (measured.isEmpty()) return
        val known = activity(Days(measured.keys.min(), measured.keys.max())).filterNotNull().first()
        measured.filter { (date, value) -> known[date]?.measured != value }.forEach { (date, value) ->
            store.save(DAYS, date.toString(), (value.fields() + ("date" to date.toString())).paths())
        }
    }

    fun saveTip(date: LocalDate, text: String) =
        store.save(TIPS, date.toString(), mapOf("date" to date.toString(), "text" to text).paths())

    fun dismissTip(tip: Tip) = store.save(TIPS, tip.date.toString(), mapOf(listOf("dismissed") to true))

    fun setProfile(profile: Profile) = store.saveSettings(
        DietSettings.HEIGHT to profile.heightCm, DietSettings.BIRTH_YEAR to profile.birthYear, DietSettings.MALE to profile.male,
    )

    fun setQuickAdds(kcal: List<Int>) = store.saveSettings(DietSettings.QUICK_ADDS to kcal)

    fun setCommute(commute: Commute) = store.saveSettings(DietSettings.COMMUTE to commute.fields())

    fun setMembership(membership: Membership) = store.saveSettings(DietSettings.MEMBERSHIP to membership.name)

    fun setWeightDays(days: Set<DayOfWeek>) = store.saveSettings(DietSettings.WEIGHT_DAYS to days.map { it.value }.sorted())

    fun setWeightMinute(minuteOfDay: Int) = store.saveSettings(DietSettings.WEIGHT_MINUTE to minuteOfDay)

    /** Sends and fetches recent changes. Suspends for as long as there is no connection. */
    suspend fun syncCloud(today: LocalDate = LocalDate.now()) =
        store.sync(MEALS, PLANNED, WEIGHTS, DAYS, TIPS, days = Days(today.minusDays(14), today.plusDays(14)))

    private fun meals(collection: String, days: Days) = store.documents(collection, days).map { documents ->
        documents?.mapNotNull { (id, fields) -> Meal.from(id, fields) }?.sortedWith(compareBy({ it.date }, { it.slot }, { it.added }))
    }

    private fun Fields.paths() = mapKeys { listOf(it.key) }

    private companion object {
        const val MEALS = "meals"
        const val PLANNED = "planned"
        const val SAVED = "saved"
        const val WEIGHTS = "weights"
        const val DAYS = "days"
        const val TIPS = "tips"
        const val TIMETABLE = "timetable"
        val FAR: LocalDate = LocalDate.of(2999, 12, 31)

        fun savedId(name: String) = MessageDigest.getInstance("SHA-256").digest(name.trim().lowercase(Locale.ROOT).toByteArray())
            .take(10).joinToString("") { "%02x".format(it) }
    }
}
