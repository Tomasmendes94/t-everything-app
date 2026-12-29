package io.github.tomasmendes94.everything.wear

import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import io.github.tomasmendes94.everything.core.watch.mealTime
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** An entry, and which [QuickAdd.stage] of it is in the figures of the phone. */
data class Logged(val entry: QuickAdd, val counted: Int = 0) {
    val waiting: Boolean get() = counted < entry.stage
}

/** What the watch knows: the last figures of the phone, and what you added here. Oldest entry first. */
data class Diary(val day: WatchDay? = null, val log: List<Logged> = emptyList()) {
    val buttons: List<Int> get() = day?.buttons ?: listOf(50, 100, 250)

    /** The phone's figure and what it does not count yet. The figures of yesterday do not count today. */
    fun eaten(today: LocalDate): Int {
        val known = day?.takeIf { it.date == today }?.eaten ?: 0
        return known + log.filter { it.entry.at.toLocalDate() == today }.sumOf {
            when {
                !it.waiting -> 0
                !it.entry.undone -> it.entry.kcal
                // Undone before the phone ever counted it: nothing to take off.
                else -> if (it.counted == QuickAdd.ADDED) -it.entry.kcal else 0
            }
        }
    }

    /** The saved meals: first those for this [hour] of the day, and of these the last used. */
    fun meals(hour: Int): List<WatchMeal> = day?.meals.orEmpty().sortedByDescending { it.time == mealTime(hour) }

    /** What Undo takes back: the last one, as long as it was only just added. */
    fun undoable(now: LocalDateTime): QuickAdd? =
        log.lastOrNull { !it.entry.undone && it.entry.at <= now && it.entry.at > now.minusMinutes(UNDO_MINUTES) }?.entry

    fun waiting(): List<QuickAdd> = log.filter { it.waiting }.map { it.entry }

    fun add(entry: QuickAdd) = copy(log = log + Logged(entry))

    fun undo(id: String) = copy(log = log.map { if (it.entry.id == id) it.copy(entry = it.entry.copy(undone = true)) else it })

    /** New figures from the phone. Forgets what they count and is no longer of use here. */
    fun received(news: WatchDay): Diary = Diary(
        news,
        log.map { it.copy(counted = maxOf(it.counted, news.handled[it.entry.id] ?: 0)) }
            .filter { it.waiting || it.entry.at.toLocalDate() >= news.date.minusDays(1) },
    )

    fun toJson(): String = JSONObject()
        .put("day", day?.toBytes()?.decodeToString())
        .put("log", JSONArray(log.map { it.entry.toJson().put("counted", it.counted) }))
        .toString()

    companion object {
        const val UNDO_MINUTES = 10L

        fun from(json: String): Diary = JSONObject(json).run {
            val log = getJSONArray("log")
            Diary(
                optString("day").ifEmpty { null }?.let { WatchDay.from(it.toByteArray()) },
                List(log.length()) { log.getJSONObject(it) }.map { Logged(QuickAdd.from(it), it.getInt("counted")) },
            )
        }
    }
}
