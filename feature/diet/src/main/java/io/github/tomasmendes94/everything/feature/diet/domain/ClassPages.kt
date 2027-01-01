package io.github.tomasmendes94.everything.feature.diet.domain

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

// Reads the English pages of urbansportsclub.com. They are made for people, so they can change at any time.

/** What only the page of one class says. */
internal data class ClassDetails(
    val address: String?,
    /** How often you can go, such as "4 / month", for those that can. */
    val limits: Map<Membership, String>,
    val cancelBy: LocalDateTime?,
    /** What cancelling costs after that, such as "5 Euros". */
    val fee: String?,
    /** How many places are free now. Null when the site does not say. */
    val spots: Int? = null,
)

/** The page is not what T expects. */
internal class UnreadablePage : Exception("The timetable of Urban Sports Club has changed")

/** The classes in a part of the timetable. Throws [UnreadablePage] when there are some, but T can read none. */
internal fun classesFrom(html: String): List<SportClass> {
    val cards = html.split("data-appointment-id=\"").drop(1)
    val classes = cards.mapNotNull(::classFrom)
    if (cards.isNotEmpty() && classes.isEmpty()) throw UnreadablePage()
    return classes
}

private fun classFrom(card: String): SportClass? {
    val times = TIME.findAll(card.part(TIMES) ?: return null).map { LocalTime.parse(it.value) }.toList()
    if (times.size != 2) return null
    val studio = card.part(STUDIO) ?: return null
    return SportClass(
        id = card.substringBefore('"'),
        placeId = card.part(PLACE) ?: return null,
        name = card.part(NAME)?.text() ?: return null,
        kind = card.part(KIND)?.text()?.substringBefore(',') ?: return null,
        studio = studio.text(),
        start = times[0],
        end = times[1],
        // The card has "spots_left" too, but that is how many places the class has in all.
        plans = PLAN.findAll(card).mapTo(HashSet()) { it.groupValues[1].toInt() },
    )
}

internal fun detailsFrom(html: String): ClassDetails {
    // The memberships with a letter are those through an employer.
    val limits = html.substringAfter("id=\"panel-corporate-class\"", "").substringBefore("</table>")
    return ClassDetails(
        address = html.part(ADDRESS)?.text()?.ifEmpty { null },
        limits = LIMIT.findAll(limits).mapNotNull { row ->
            val (inactive, name, limit) = row.destructured
            Membership.entries.firstOrNull { it.name == name && inactive.isEmpty() }?.let { it to limit.text() }
        }.toMap(),
        cancelBy = html.part(CANCEL_BY)?.let {
            try {
                LocalDateTime.parse(it, CANCEL_FORMAT)
            } catch (_: DateTimeParseException) {
                null
            }
        },
        fee = html.part(FEE),
        spots = html.part(SPOTS)?.toIntOrNull(),
    )
}

private fun String.part(pattern: Regex): String? = pattern.find(this)?.groupValues?.get(1)

/** What a reader sees of some HTML. */
private fun String.text(): String = replace(TAG, " ")
    .replace(CODE) { it.groupValues[1].toIntOrNull()?.takeIf(Character::isValidCodePoint)?.let { code -> String(Character.toChars(code)) } ?: " " }
    .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    .replace(SPACE, " ").trim()

private val TAG = Regex("<[^>]*>")
private val CODE = Regex("&#(\\d+);")
private val SPACE = Regex("\\s+")
private val TIME = Regex("\\d\\d:\\d\\d")
private val PLACE = Regex("data-address-id=\"(\\d+)\"")
private val TIMES = Regex("class-snippet__class-time\">([^<]*)<")
private val PLAN = Regex("class-snippet__class-plan\"\\s+data-type=\"(\\d+)\"")
private val NAME = Regex("class=\"smm-class-link title\"[^>]*>([^<]*)</a>")
private val KIND = Regex("class=\"smm-class-link title\"[^>]*>[^<]*</a>\\s*<p>([^<]*)</p>")
private val STUDIO = Regex("class=\"smm-studio-link[^>]*href=\"/[^\"]*\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
private val SPOTS = Regex("free-spots current\">\\s*(\\d+)\\s*<")
private val ADDRESS = Regex("data-full-address=\"([^\"]*)\"")
private val LIMIT = Regex("<tr class=\"([^\"]*)\">\\s*<td>\\s*(\\w+)\\s*</td>\\s*<td>([^<]*)</td>")
private val CANCEL_BY = Regex("cancel your booking by (\\d\\d/\\d\\d/\\d{4}, \\d\\d:\\d\\d)")
private val CANCEL_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm")
private val FEE = Regex("cancellation fee of ([\\d.,]+ \\w+)")
