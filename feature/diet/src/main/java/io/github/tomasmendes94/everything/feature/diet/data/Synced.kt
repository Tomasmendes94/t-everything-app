package io.github.tomasmendes94.everything.feature.diet.data

import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.feature.diet.domain.Commute
import io.github.tomasmendes94.everything.feature.diet.domain.Membership
import io.github.tomasmendes94.everything.feature.diet.domain.Point
import io.github.tomasmendes94.everything.feature.diet.domain.SportClass
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException

// What is synced, and how it is written in Firestore:
//   modules/diet               the settings
//   modules/diet/meals/<id>    a meal you ate. One logged from the plan has the ID of the planned meal.
//   modules/diet/planned/<id>  a meal you plan to eat
//   modules/diet/saved/<id>    a meal you keep to use again
//   modules/diet/weights/<day> your weight on that day, e.g. "2027-01-04"
//   modules/diet/days/<day>    the activity you planned, the class if it is one, and what Health Connect measured on the phone
//   modules/diet/tips/<day>    the tip of that week
// Written by backend/classes, which also changes the class in `days` when it moved or is gone:
//   modules/diet/timetable/<day>  the classes of Urban Sports Club on that day, and when they were read
//   modules/diet/jobs/classes     how its last run went

enum class Slot(val title: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snacks") }

data class Food(
    val name: String,
    val grams: Int? = null,
    val kcal: Int? = null,
    /** How far off [kcal] can be, when the AI estimated it. */
    val low: Int? = null,
    val high: Int? = null,
) {
    /** The same food in another amount: the calories go along. */
    fun withGrams(newGrams: Int?): Food {
        if (newGrams == null || grams == null || grams == 0) return copy(grams = newGrams)
        fun Int.scaled() = Math.round(toDouble() * newGrams / grams).toInt()
        return copy(grams = newGrams, kcal = kcal?.scaled(), low = low?.scaled(), high = high?.scaled())
    }

    fun fields(): Fields =
        mapOf("name" to name, "grams" to grams, "kcal" to kcal, "low" to low, "high" to high).filterValues { it != null }

    companion object {
        fun from(fields: Map<*, *>): Food? = (fields["name"] as? String)?.let { name ->
            Food(
                name, fields["grams"].amount(), fields["kcal"].amount(),
                fields["low"].amount(), fields["high"].amount(),
            )
        }
    }
}

/** What the AI was asked about a meal that was saved without waiting for the answer. The answer replaces it. */
data class Ask(
    /** An answer only counts for the meal that still has the same one. */
    val id: String,
    /** What you called the meal, or nothing when there is only a photo. */
    val typed: String,
    val note: String = "",
    /** It is about the photo, which is only on the device that took it. */
    val photo: Boolean = false,
    /** Keep the meal to use again, once its calories are known. */
    val keep: Boolean = false,
    /** There will be no answer. */
    val failed: Boolean = false,
) {
    fun fields(): Fields = mapOf("id" to id, "typed" to typed, "note" to note, "photo" to photo, "keep" to keep, "failed" to failed)

    companion object {
        fun from(fields: Map<*, *>): Ask? = (fields["id"] as? String)?.let { id ->
            Ask(
                id, fields["typed"] as? String ?: "", fields["note"] as? String ?: "",
                fields["photo"] == true, fields["keep"] == true, fields["failed"] == true,
            )
        }
    }
}

/** A meal you ate, planned or saved. */
data class Meal(
    val id: String,
    val date: LocalDate,
    val slot: Slot,
    val name: String,
    /** The calories you gave for the whole meal. Not used when it has [foods]. */
    val ownKcal: Int? = null,
    val foods: List<Food> = emptyList(),
    /** The total the AI first gave for a photo, before you corrected anything. */
    val estimate: Int? = null,
    /** You put the foods on a scale, so this meal shows how good [estimate] was. */
    val weighed: Boolean = false,
    /** When it was entered, in milliseconds. Only for the order on screen. */
    val added: Long = 0,
    /** Set while the AI still has to estimate it, or when that did not work. */
    val ask: Ask? = null,
) {
    /** Null when the calories of the meal, or of one of its foods, are not known. */
    val kcal: Int?
        get() = if (foods.isEmpty()) ownKcal else foods.map { it.kcal }.takeIf { null !in it }?.sumOf { it ?: 0 }

    /** Null unless a part of it is an estimate. */
    val range: IntRange?
        get() = kcal?.takeIf { foods.any { it.low != null || it.high != null } }
            ?.let { foods.sumOf { it.low ?: it.kcal ?: 0 }..foods.sumOf { it.high ?: it.kcal ?: 0 } }

    /** With the AI's answer in place of the question. Without foods in it, it says that it did not work. */
    fun answered(answer: MealEstimate?): Meal = when {
        ask == null -> this
        answer == null || answer.foods.isEmpty() -> copy(ask = ask.copy(failed = true))
        else -> copy(
            name = if (ask.typed.isEmpty()) answer.name else name,
            ownKcal = null,
            foods = answer.foods,
            // Only photos are checked against the meals you weigh.
            estimate = if (ask.photo) answer.foods.sumOf { it.kcal ?: 0 } else null,
            weighed = false,
            ask = null,
        )
    }

    fun fields(): Fields = mapOf(
        "date" to date.toString(),
        "slot" to slot.name,
        "name" to name,
        "kcal" to ownKcal.takeIf { foods.isEmpty() },
        "foods" to foods.takeIf { it.isNotEmpty() }?.map { it.fields() },
        "estimate" to estimate,
        "weighed" to true.takeIf { weighed },
        "added" to added,
        "ask" to ask?.fields(),
    )

    companion object {
        /** Null for what is not a complete meal, such as the rest of one that the other device deleted. */
        fun from(id: String, fields: Fields): Meal? {
            return Meal(
                id = id,
                date = fields["date"].date() ?: return null,
                slot = Slot.entries.firstOrNull { it.name == fields["slot"] } ?: return null,
                name = fields["name"] as? String ?: return null,
                ownKcal = fields["kcal"].amount(),
                foods = (fields["foods"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(Food::from) },
                estimate = fields["estimate"].amount(),
                weighed = fields["weighed"] == true,
                added = (fields["added"] as? Number)?.toLong() ?: 0,
                ask = (fields["ask"] as? Map<*, *>)?.let(Ask::from),
            )
        }
    }
}

data class Weight(val date: LocalDate, val kg: Double) {
    companion object {
        fun from(fields: Fields): Weight? {
            return Weight(fields["date"].date() ?: return null, (fields["kg"] as? Number)?.toDouble() ?: return null)
        }
    }
}

/** What Health Connect knows about one day. Null for what no app measured. */
data class Measured(val steps: Int? = null, val exerciseMinutes: Int? = null, val activeKcal: Int? = null, val totalKcal: Int? = null) {
    fun fields(): Fields = mapOf(STEPS to steps, "exerciseMinutes" to exerciseMinutes, "activeKcal" to activeKcal, "totalKcal" to totalKcal)

    companion object {
        private const val STEPS = "steps"

        fun from(fields: Fields) =
            Measured(fields[STEPS].amount(), fields["exerciseMinutes"].amount(), fields["activeKcal"].amount(), fields["totalKcal"].amount())
    }
}

/** A class of Urban Sports Club that you chose as the activity of [date]. T does not know whether you booked it. */
data class PlannedClass(
    val date: LocalDate,
    val id: String,
    val name: String,
    val studio: String,
    val start: LocalTime,
    /** Until when you can cancel for free, and what it costs after that. */
    val cancelBy: LocalDateTime? = null,
    val fee: String? = null,
    /** It is no longer on the timetable. */
    val gone: Boolean = false,
) {
    /** What the plan of the day says. */
    val plan: String get() = "$name, $studio, $start"

    fun fields(): Fields = mapOf(
        "id" to id, "name" to name, "studio" to studio, "start" to start.toString(), "cancelBy" to cancelBy?.toString(), "fee" to fee,
        "gone" to true.takeIf { gone },
    ).filterValues { it != null }

    companion object {
        fun from(date: LocalDate, fields: Map<*, *>): PlannedClass? = try {
            PlannedClass(
                date, fields["id"] as String, fields["name"] as String, fields["studio"] as String,
                LocalTime.parse(fields["start"] as String), (fields["cancelBy"] as? String)?.let(LocalDateTime::parse), fields["fee"] as? String,
                fields["gone"] == true,
            )
        } catch (_: DateTimeParseException) {
            null
        } catch (_: ClassCastException) {
            null
        } catch (_: NullPointerException) {
            null
        }
    }
}

/** The timetable of one day as it was [at] that moment, in milliseconds. */
internal data class Timetable(val at: Long, val classes: List<SportClass>) {
    companion object {
        fun from(fields: Fields): Timetable? = (fields["at"] as? Number)?.let { at ->
            Timetable(at.toLong(), (fields["classes"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::sportClass) })
        }

        private fun sportClass(fields: Map<*, *>): SportClass? = try {
            SportClass(
                id = fields["id"] as String,
                placeId = fields["placeId"] as String,
                name = fields["name"] as String,
                kind = fields["kind"] as String,
                studio = fields["studio"] as String,
                start = LocalTime.parse(fields["start"] as String),
                end = LocalTime.parse(fields["end"] as String),
                plans = (fields["plans"] as List<*>).mapNotNullTo(HashSet()) { it.int() },
                spots = fields["spots"].int(),
            )
        } catch (_: DateTimeParseException) {
            null
        } catch (_: ClassCastException) {
            null
        } catch (_: NullPointerException) {
            null
        }
    }
}

data class ActivityDay(val date: LocalDate, val plan: String?, val measured: Measured, val sport: PlannedClass? = null) {
    companion object {
        const val PLAN = "plan"
        const val SPORT = "class"

        fun from(fields: Fields): ActivityDay? =
            fields["date"].date()?.let { date ->
                ActivityDay(date, fields[PLAN] as? String, Measured.from(fields), (fields[SPORT] as? Map<*, *>)?.let { PlannedClass.from(date, it) })
            }
    }
}

data class Tip(val date: LocalDate, val text: String, val dismissed: Boolean) {
    companion object {
        fun from(fields: Fields): Tip? {
            return Tip(fields["date"].date() ?: return null, fields["text"] as? String ?: return null, fields["dismissed"] == true)
        }
    }
}

/** Only used to estimate what you burn. */
data class Profile(val heightCm: Int? = null, val birthYear: Int? = null, val male: Boolean? = null)

data class DietSettings(
    val weightDays: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
    val weightMinuteOfDay: Int = 8 * 60,
    val profile: Profile = Profile(),
    /** The amounts on the buttons of the watch, in kcal. */
    val quickAdds: List<Int> = listOf(50, 100, 250),
    /** For classes near your way. Null until you say where you live and work. */
    val commute: Commute? = null,
    val membership: Membership = Membership.M,
) {
    val weightTime: LocalTime get() = LocalTime.of(weightMinuteOfDay / 60, weightMinuteOfDay % 60)

    companion object {
        const val WEIGHT_DAYS = "weightDays"
        const val WEIGHT_MINUTE = "weightMinute"
        const val HEIGHT = "heightCm"
        const val BIRTH_YEAR = "birthYear"
        const val MALE = "male"
        const val QUICK_ADDS = "quickAdds"
        const val COMMUTE = "commute"
        const val MEMBERSHIP = "membership"

        fun from(fields: Fields): DietSettings {
            val defaults = DietSettings()
            return DietSettings(
                weightDays = (fields[WEIGHT_DAYS] as? List<*>)
                    ?.mapNotNullTo(HashSet()) { day -> day.int()?.takeIf { it in 1..7 }?.let(DayOfWeek::of) }
                    ?: defaults.weightDays,
                weightMinuteOfDay = fields[WEIGHT_MINUTE].int()?.takeIf { it in 0 until 24 * 60 } ?: defaults.weightMinuteOfDay,
                profile = Profile(
                    fields[HEIGHT].int()?.takeIf { it in 100..250 },
                    fields[BIRTH_YEAR].int()?.takeIf { it in 1900..2100 },
                    fields[MALE] as? Boolean,
                ),
                quickAdds = (fields[QUICK_ADDS] as? List<*>)?.mapNotNull { kcal -> kcal.int()?.takeIf { it in 1..5000 } }
                    ?.takeIf { it.size == defaults.quickAdds.size } ?: defaults.quickAdds,
                commute = (fields[COMMUTE] as? Map<*, *>)?.let(::commuteFrom),
                membership = Membership.entries.firstOrNull { it.name == fields[MEMBERSHIP] } ?: defaults.membership,
            )
        }
    }
}

/** The line is one list of numbers, because Firestore has no lists within lists. */
internal fun Commute.fields(): Fields = mapOf("home" to home, "work" to work, "line" to line.flatMap { listOf(it.lat, it.lon) })

internal fun commuteFrom(fields: Map<*, *>): Commute? {
    val line = (fields["line"] as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toDouble() }.chunked(2).filter { it.size == 2 }.map { (lat, lon) -> Point(lat, lon) }
    return Commute(fields["home"] as? String ?: return null, fields["work"] as? String ?: return null, line.ifEmpty { return null })
}

/** Firestore returns every whole number as a Long. */
internal fun Any?.int(): Int? = (this as? Number)?.toInt()

private fun Any?.amount(): Int? = int()?.takeIf { it >= 0 }

private fun Any?.date(): LocalDate? = try {
    (this as? String)?.let(LocalDate::parse)
} catch (_: DateTimeParseException) {
    null
}
