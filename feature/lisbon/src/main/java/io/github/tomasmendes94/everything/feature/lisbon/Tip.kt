package io.github.tomasmendes94.everything.feature.lisbon

import androidx.annotation.DrawableRes
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.ui.TIcons
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

// What is synced, and how it is written in Firestore. backend/lisbon writes it, on Mondays:
//   modules/lisbon/events/<id>    a tip. T only adds "opinion" and "opinionAt", which the next run learns from.
//   modules/lisbon/jobs/events    how the last run went
//   modules/lisbon/specials/<id>  a tab of its own for a special event, for as long as it lasts

/** What sort of event it is. [Tip.kind] comes from the same list in backend/lisbon/check.mjs. */
enum class Kind(val key: String, val label: String, @DrawableRes val icon: Int) {
    MARKET("market", "Mercado", R.drawable.ic_storefront),
    MUSIC("music", "Música", R.drawable.ic_music_note),
    NIGHTLIFE("nightlife", "Noite", R.drawable.ic_nightlife),
    TECH("tech", "Tecnologia", TIcons.Computer),
    FOOD("food", "Comida", TIcons.Meal),
    OUTDOORS("outdoors", "Ar livre", R.drawable.ic_forest),
    ART("art", "Arte", R.drawable.ic_palette),
    STAGE("stage", "Palco", R.drawable.ic_theater_comedy),
    FILM("film", "Cinema", R.drawable.ic_movie),
    TALK("talk", "Conversa", TIcons.Bubble),
    WORKSHOP("workshop", "Workshop", R.drawable.ic_construction),
    FESTIVAL("festival", "Festival", R.drawable.ic_celebration),
    SPORT("sport", "Desporto", TIcons.Run),
    OTHER("other", "Outro", TIcons.Place),
}

/** Where it is. [isNear] when only the town is known: then this is the middle of it. */
data class Spot(val lat: Double, val lng: Double, val isNear: Boolean)

enum class Opinion(val key: String) { INTERESTED("interested"), NO("no") }

data class Tip(
    val id: String,
    val title: String,
    val kind: Kind,
    /** The picture that the page shows of itself. */
    val image: String?,
    val link: String,
    /** The days on which you can go, first one first. Never empty. */
    val days: List<LocalDate>,
    val time: LocalTime?,
    val place: String?,
    val area: String?,
    val spot: Spot?,
    val price: String?,
    val summary: String,
    /** Only if there is something to do for it, such as booking. */
    val howToGetIn: String?,
    /** A big show, for which tickets go when the sale opens. */
    val big: Boolean,
    val saleDay: LocalDate?,
    val opinion: Opinion?,
    /** The [Special] that it belongs to. */
    val special: String? = null,
) {
    /** The first day from [today] on, or null when it is over. */
    fun next(today: LocalDate): LocalDate? = days.firstOrNull { it >= today }

    /** The day to show it under. After midnight, a special night that still goes on is under the day on which it began. */
    fun day(today: LocalDate): LocalDate = next(today) ?: days.last()

    companion object {
        /** Null when it is not complete. */
        fun from(id: String, fields: Fields): Tip? {
            return Tip(
                id = id,
                title = fields.text("title") ?: return null,
                kind = Kind.entries.firstOrNull { it.key == fields["kind"] } ?: Kind.OTHER,
                image = fields.text("image")?.takeIf { it.startsWith("https://") },
                link = fields.text("url")?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return null,
                days = (fields["days"] as? List<*>).orEmpty().mapNotNull { day(it) }.sorted().ifEmpty { return null },
                time = fields.text("time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
                place = fields.text("place"),
                area = fields.text("area"),
                spot = spot(fields),
                price = fields.text("price"),
                summary = fields.text("summary").orEmpty(),
                howToGetIn = fields.text("howToGetIn"),
                big = fields["big"] == true,
                saleDay = day(fields["saleDay"]),
                opinion = Opinion.entries.firstOrNull { it.key == fields["opinion"] },
                special = fields.text("special"),
            )
        }

        private fun Fields.text(name: String) = (this[name] as? String)?.trim()?.takeIf { it.isNotEmpty() }

        private fun spot(fields: Fields): Spot? {
            val lat = (fields["lat"] as? Number)?.toDouble() ?: return null
            val lng = (fields["lng"] as? Number)?.toDouble() ?: return null
            return Spot(lat, lng, isNear = fields["near"] == true)
        }

        private fun day(value: Any?) = (value as? String)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
}

/** A special event with a tab of its own, such as New Year's Eve. [until] is when the tab goes away, and its tips with it. */
data class Special(val id: String, val title: String, val until: Instant) {
    companion object {
        /** Null when it is not complete. */
        fun from(id: String, fields: Fields): Special? {
            val title = (fields["title"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return Special(id, title, Instant.ofEpochMilli((fields["until"] as? Number)?.toLong() ?: return null))
        }
    }
}

/** How the last run went. */
data class LastRun(val succeeded: Instant?, val failed: Boolean) {
    companion object {
        fun from(fields: Fields?): LastRun = LastRun(
            succeeded = (fields?.get("succeededAt") as? Number)?.toLong()?.let(Instant::ofEpochMilli),
            // A run counts as failed from its start, until it ends well.
            failed = fields?.get("running") != true && ((fields?.get("failures") as? Number)?.toInt() ?: 0) > 0,
        )
    }
}

internal class Tips(
    /** By the day on which you can go first. */
    val thisWeek: Map<LocalDate, List<Tip>>,
    val later: List<Tip>,
    val saved: List<Tip>,
    /** Those that are not over, the first to end first. Their tips are nowhere else, unless you marked them. */
    val specials: Map<Special, List<Tip>>,
)

/** What goes where. A tip for later moves to the week itself when its time has come. */
internal fun Collection<Tip>.sorted(today: LocalDate, specials: List<Special> = emptyList()): Tips {
    val sunday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val on = specials.mapTo(HashSet()) { it.id }
    val coming = filter { it.opinion != Opinion.NO && if (it.special == null) it.next(today) != null else it.special in on }.map { it.day(today) to it }
        .sortedWith(compareBy({ it.first }, { it.second.time ?: LocalTime.MAX }, { it.second.title }))
    val (week, later) = coming.filter { it.second.special == null }.partition { it.first <= sunday }
    return Tips(
        // For a big show it is too late by then, unless you marked it: you may have the tickets.
        thisWeek = week.filter { !it.second.big || it.second.opinion == Opinion.INTERESTED }.groupBy({ it.first }, { it.second }),
        later = later.map { it.second },
        saved = coming.map { it.second }.filter { it.opinion == Opinion.INTERESTED },
        specials = specials.sortedBy { it.until }.associateWith { special -> coming.map { it.second }.filter { it.special == special.id } },
    )
}
