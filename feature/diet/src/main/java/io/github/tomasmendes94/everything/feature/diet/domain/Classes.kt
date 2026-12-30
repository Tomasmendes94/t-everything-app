package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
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
    /** Null when the site does not say. */
    val spots: Int?,
)

/** Opens the class in the app of Urban Sports Club, or on the site when that is not installed. */
internal fun classLink(id: String) = "https://urbansportsclub.com/en/activities?class=$id"

internal data class NearbyClass(val sport: SportClass, val km: Double) {
    val further: Boolean get() = km > NEAR_KM
}

/** Further than this from your way is only just worth it, and further than [FAR_KM] is not. */
internal const val NEAR_KM = 3.0
internal const val FAR_KM = 4.0

/** On a working day, classes from the first hour are shown, and those from the second come first. */
internal val EARLIEST: LocalTime = LocalTime.of(16, 0)
internal val AFTER_WORK: LocalTime = LocalTime.of(17, 0)

internal val LocalDate.isWeekend: Boolean get() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

/**
 * The classes on [date] that you can go to with [membership] and that are not too far from your way, or from home in the
 * weekend. A class whose place is not in [places] is left out.
 */
internal fun reachable(classes: List<SportClass>, date: LocalDate, membership: Membership, commute: Commute, places: Map<String, Point>): List<NearbyClass> {
    val way = if (date.isWeekend) commute.line.take(1) else commute.line
    return classes.filter { membership.plan in it.plans && (date.isWeekend || it.start >= EARLIEST) }
        .mapNotNull { sport -> places[sport.placeId]?.let { NearbyClass(sport, kmFrom(it, way)) } }
        .filter { it.km <= FAR_KM }
        // The site can have the same class twice.
        .groupBy { listOf(it.sport.placeId, it.sport.name, it.sport.start) }.map { (_, same) -> same.maxBy { it.sport.spots ?: 0 } }
        .sortedWith(compareBy({ it.sport.start }, { it.km }))
}

/**
 * For Today: the first [most] classes of the first day in [days] on which there still are any, or null. Not of a day in
 * [planned], for which you chose already. On a working day only those after work, and never one that is full.
 */
internal fun nextClasses(days: List<Pair<LocalDate, List<NearbyClass>>>, planned: Set<LocalDate>, now: LocalDateTime, most: Int): Pair<LocalDate, List<NearbyClass>>? =
    days.filter { (day, _) -> day !in planned }.map { (day, classes) ->
        day to classes.filter { day.atTime(it.sport.start) > now && it.sport.spots != 0 && (day.isWeekend || it.sport.start >= AFTER_WORK) }.take(most)
    }.firstOrNull { (_, classes) -> classes.isNotEmpty() }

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
                "If you booked it, you can cancel for free until ${dayText(cancelBy.toLocalDate(), at.toLocalDate(), today = "")}${cancelBy.format(HOUR)}" +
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
