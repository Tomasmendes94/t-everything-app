package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

data class Point(val lat: Double, val lon: Double)

/** Your way to work. The [line] starts at home and ends at work. */
data class Commute(val home: String, val work: String, val line: List<Point>)

/** What Urban Sports Club calls Essential, Classic, Premium and Max for private members. [plan] is its number on the site. */
enum class Membership(val plan: Int) { S(1), M(2), L(3), XL(6) }

/** One class on the timetable of Urban Sports Club. */
internal data class SportClass(
    val id: String,
    /** Where it is. Several classes share one. */
    val placeId: String,
    val name: String,
    /** Such as "Yoga". */
    val kind: String,
    val studio: String,
    val start: LocalTime,
    val end: LocalTime,
    /** The [Membership.plan] of those that can go. */
    val plans: Set<Int>,
    /** How many places are free. Null until the page of the class itself was read: the timetable does not say. */
    val spots: Int? = null,
)

/** Opens the class in the app of Urban Sports Club, or on the site when that is not installed. */
internal fun classLink(id: String) = "https://urbansportsclub.com/en/activities?class=$id"

/** [km] is how far [at] is from where you start. */
internal data class NearbyClass(val sport: SportClass, val km: Double, val at: Point) {
    val further: Boolean get() = km > NEAR_KM
}

/** Further than this from your way is only just worth it, and further than [FAR_KM] is not. */
internal const val NEAR_KM = 3.0
internal const val FAR_KM = 4.0

/** On a working day, classes from the first hour are shown, and those from the second come first. */
internal val EARLIEST: LocalTime = LocalTime.of(16, 0)
internal val AFTER_WORK: LocalTime = LocalTime.of(17, 0)

/** In the weekend or on a national holiday of Portugal. backend/classes has the same rule, so change both. */
internal val LocalDate.isDayOff: Boolean get() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY || isHoliday

private val HOLIDAYS = setOf("01-01", "04-25", "05-01", "06-10", "08-15", "10-05", "11-01", "12-01", "12-08", "12-25").mapTo(HashSet()) { MonthDay.parse("--$it") }

/** Good Friday and Corpus Christi move along with Easter, which is always on a Sunday. */
private val LocalDate.isHoliday: Boolean get() = MonthDay.from(this) in HOLIDAYS || easter(year).let { this == it.minusDays(2) || this == it.plusDays(60) }

/** https://en.wikipedia.org/wiki/Date_of_Easter#Anonymous_Gregorian_algorithm */
private fun easter(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val days = h + l - 7 * m + 114
    return LocalDate.of(year, days / 31, days % 31 + 1)
}

/** When a class starts: in [from] until [to], without [to] itself. */
internal enum class Hours(val from: LocalTime, val to: LocalTime?) {
    ANY(LocalTime.MIN, null),
    MORNING(LocalTime.MIN, LocalTime.NOON),
    AFTERNOON(LocalTime.NOON, AFTER_WORK),

    /** With those from [EARLIEST], which the screen keeps apart. */
    AFTER(EARLIEST, null);

    operator fun contains(time: LocalTime) = time >= from && (to == null || time < to)
}

/** Which classes you want to see: up to [km] from home, or from your way to work. */
internal data class Search(val hours: Hours, val fromHome: Boolean, val km: Double)

/** What T shows when you ask for nothing else: after work near your way home, and on a day off at any hour near home. */
internal fun usualSearch(date: LocalDate) = if (date.isDayOff) Search(Hours.ANY, fromHome = true, FAR_KM) else Search(Hours.AFTER, fromHome = false, FAR_KM)

/** From which hour the timetable of [date] is needed. */
internal fun firstHour(date: LocalDate, hours: Hours): Int = if (!date.isDayOff && hours == Hours.AFTER) EARLIEST.hour else 5

/** The classes of [search] that you can go to with [membership]. A class whose place is not in [places] is left out. */
internal fun reachable(classes: List<SportClass>, search: Search, membership: Membership, commute: Commute, places: Map<String, Point>): List<NearbyClass> {
    val start = if (search.fromHome) commute.line.take(1) else commute.line
    return classes.filter { membership.plan in it.plans && it.start in search.hours }
        .mapNotNull { sport -> places[sport.placeId]?.let { NearbyClass(sport, kmFrom(it, start), it) } }
        .filter { it.km <= search.km }
        // The site can have the same class twice.
        .distinctBy { listOf(it.sport.placeId, it.sport.name, it.sport.start) }
        .sortedWith(compareBy({ it.sport.start }, { it.km }))
}

/**
 * For Today: the first [most] classes of the first day in [days] on which there still are any, or null. Not of a day in
 * [planned], for which you chose already. On a working day only those after work, and never one that is full. Asks no more
 * than it needs: [find] gives the classes of a day, and [withSpots] the same ones with their free places.
 */
internal suspend fun nextClasses(
    days: List<LocalDate>, planned: Set<LocalDate>, now: LocalDateTime, most: Int,
    find: suspend (LocalDate) -> List<NearbyClass>, withSpots: suspend (List<NearbyClass>) -> List<NearbyClass>,
): Pair<LocalDate, List<NearbyClass>>? {
    for (day in days - planned) {
        val open = ArrayList<NearbyClass>()
        for (some in find(day).filter { day.atTime(it.sport.start) > now && (day.isDayOff || it.sport.start >= AFTER_WORK) }.chunked(most)) {
            open += withSpots(some).filter { it.sport.spots != 0 }
            if (open.size >= most) break
        }
        if (open.isNotEmpty()) return day to open.take(most)
    }
    return null
}

/** The class that an event in your calendar is about, or null. Urban Sports Club puts a link to it in the [description]. */
internal fun bookedClass(title: String, description: String, start: LocalDateTime): PlannedClass? {
    val id = BOOKED.find(description)?.groupValues?.get(1) ?: return null
    return PlannedClass(
        start.toLocalDate(), id, name = title.substringBefore(" - ").trim().ifEmpty { "Class" },
        studio = title.substringAfter(" - ", "").trim().ifEmpty { "Urban Sports Club" }, start.toLocalTime(), booked = true,
    )
}

private val BOOKED = Regex("urbansportsclub\\.com/\\S*[?&;]class=(\\d+)")

/** The classes you [booked], and those you only [planned]. */
internal fun together(booked: List<PlannedClass>, planned: List<PlannedClass>): List<PlannedClass> =
    (booked + planned.filter { plan -> booked.none { it.id == plan.id } }).sortedWith(compareBy({ it.date }, { it.start }))

/** In a straight line to the nearest point of [line]. */
internal fun kmFrom(point: Point, line: List<Point>): Double {
    // Flat is good enough for a city.
    val perLat = 111.2
    val perLon = perLat * cos(point.lat * PI / 180)
    val flat = line.map { (it.lon - point.lon) * perLon to (it.lat - point.lat) * perLat }
    if (flat.size == 1) return hypot(flat[0].first, flat[0].second)
    return flat.zipWithNext { (ax, ay), (bx, by) ->
        val dx = bx - ax
        val dy = by - ay
        val length = dx * dx + dy * dy
        val along = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
        hypot(ax + along * dx, ay + along * dy)
    }.min()
}

/** Leaves out points that are less than 100 m from the one before. */
internal fun thinned(line: List<Point>): List<Point> = line.fold(ArrayList()) { kept, point ->
    if (kept.isEmpty() || kmFrom(point, kept.takeLast(1)) >= 0.1) kept += point
    kept
}

private val CHANNEL = ReminderChannel("class", "Classes you can still cancel", "Before cancelling a class starts to cost money", Priority.NORMAL)
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** Two hours before cancelling costs money, but not at night: then the evening before. */
internal fun cancelReminderAt(cancelBy: LocalDateTime): LocalDateTime {
    val at = cancelBy.minusHours(2)
    return when {
        at.hour < 8 -> at.toLocalDate().minusDays(1).atTime(20, 0)
        at.hour >= 22 -> at.toLocalDate().atTime(20, 0)
        else -> at
    }
}

internal fun classReminders(classes: List<PlannedClass>, from: LocalDate, to: LocalDate, route: (LocalDate) -> String): List<Reminder> =
    classes.filter { !it.gone }.mapNotNull { planned ->
        val cancelBy = planned.cancelBy ?: return@mapNotNull null
        val at = cancelReminderAt(cancelBy)
        if (at.toLocalDate() !in from..to) return@mapNotNull null
        Reminder(
            id = "class-${planned.id}-$cancelBy",
            at = at,
            until = cancelBy,
            title = "Still going to ${planned.name}?",
            text = "${planned.studio}, ${dayText(planned.date, at.toLocalDate())} at ${planned.start.format(HOUR)}. " +
                "${if (planned.booked) "You" else "If you booked it, you"} can cancel for free until ${dayText(cancelBy.toLocalDate(), at.toLocalDate(), today = "")}${cancelBy.format(HOUR)}" +
                planned.fee?.let { ". After that it costs $it." }.orEmpty().ifEmpty { "." },
            channel = CHANNEL,
            route = route(planned.date),
        )
    }

private fun dayText(day: LocalDate, now: LocalDate, today: String = "today"): String = when (day) {
    now -> today
    now.plusDays(1) -> if (today.isEmpty()) "tomorrow " else "tomorrow"
    else -> day.format(DateTimeFormatter.ofPattern("EEEE")) + if (today.isEmpty()) " " else ""
}
