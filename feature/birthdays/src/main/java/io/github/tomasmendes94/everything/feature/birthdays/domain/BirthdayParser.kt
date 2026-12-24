package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.util.Locale

/**
 * Parses the free-text START_DATE of a contact "birthday" event. Android doesn't enforce a format;
 * different sync sources write different ones.
 */
object BirthdayParser {
    private val NO_YEAR = Regex("""^--(\d{2})-?(\d{2})$""")                 // --MM-DD, --MMDD
    private val ISO = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})(?:[T ].*)?$""")  // YYYY-MM-DD[THH:mm…]
    private val COMPACT = Regex("""^(\d{4})(\d{2})(\d{2})$""")               // YYYYMMDD
    private val DAY_FIRST = Regex("""^(\d{1,2})[./](\d{1,2})[./](\d{4})$""") // DD/MM/YYYY, DD.MM.YYYY

    fun parse(raw: String?): BirthdayDate? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        NO_YEAR.matchEntire(s)?.let { return BirthdayDate.orNull(it.int(1), it.int(2), null) }
        ISO.matchEntire(s)?.let { return of(it.int(1), it.int(2), it.int(3)) }
        COMPACT.matchEntire(s)?.let { return of(it.int(1), it.int(2), it.int(3)) }
        DAY_FIRST.matchEntire(s)?.let { return of(it.int(3), it.int(2), it.int(1)) }
        return null
    }

    /**
     * Some sources (iOS, Exchange) store year-less birthdays with a placeholder year such as 1604
     * or 1900; treat anything that old as unknown.
     */
    fun plausibleYear(year: Int?): Int? = year?.takeIf { it in 1901..2100 }

    /** How Google writes a birthday: 1990-05-04, or --05-04 without the year. */
    fun format(birthday: BirthdayDate): String =
        (birthday.year?.let { "%04d".format(Locale.ROOT, it) } ?: "-") + "-%02d-%02d".format(Locale.ROOT, birthday.month, birthday.day)

    private fun of(year: Int, month: Int, day: Int) = BirthdayDate.orNull(month, day, plausibleYear(year))

    private fun MatchResult.int(group: Int) = groupValues[group].toInt()
}
