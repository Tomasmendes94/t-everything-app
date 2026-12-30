package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.Holding
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.PriceChange
import io.github.tomasmendes94.everything.feature.money.domain.Suggestion
import java.math.BigDecimal
import java.math.RoundingMode.HALF_UP
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

internal fun LocalDate.short() = format(shortDate)
internal fun LocalDate.full() = format(fullDate)

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

internal fun YearMonth.title(): String = format(monthTitle)

internal fun payments(count: Int) = if (count == 1) "1 payment" else "$count payments"

internal fun usualText(usual: Long, running: Boolean) =
    if (usual <= 0) "Usually nothing" else "Usually ${usual.euros()}" + if (running) " in a whole month" else ""

/** How much more or less [spent] is than what a whole month usually costs. A month that is not over says nothing about spending less. */
internal fun fromUsual(spent: Long, usual: Long, running: Boolean): String? =
    (spent - usual).takeIf { usual > 0 && (it > 0 || it < 0 && !running) }?.signed()

/** Why T thinks that it is a bill. */
internal fun Suggestion.why(): String {
    val rhythm = when (every) {
        Every.MONTH -> "about a month apart"
        Every.QUARTER -> "about 3 months apart"
        Every.YEAR -> "about a year apart"
    }
    return "${payments(entries.size)} $rhythm, " + when {
        entries.all { it.movement.cents == latest.movement.cents } -> "always the same amount"
        steady -> "mostly the same amount"
        else -> "with other amounts"
    }
}

internal fun Suggestion.lastPaid(today: LocalDate) = "Last paid " + entries.take(3).joinToString(", ") { it.movement.date.near(today) }

internal fun PriceChange.wentUp(today: LocalDate) = "Went up from ${(from ?: 0).euros()} to ${to.euros()} on ${since.near(today)}"

/** The date itself is next to it. */
internal fun Due.whenDue(today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        state == DueState.OVERDUE -> "Overdue"
        // T has no data from after that day.
        days < 0 -> "Not seen yet"
        days == 0L -> "Due today"
        days == 1L -> "Due tomorrow"
        else -> "Due in $days days"
    }
}

internal fun comeBackText(count: Int) = if (count == 1) "1 payment comes back every month" else "$count payments come back every month"

/** For the first column of a list: the year goes under it when it is not this one. */
internal fun LocalDate.column(today: LocalDate) = if (year == today.year) short() else "${short()}\n$year"

/** With the year when it is not this one. */
private fun LocalDate.near(today: LocalDate) = if (year == today.year) short() else full()

/** From when the accounts are in the figures. */
internal fun startsText(starts: Map<Account, LocalDate>): String =
    starts.entries.sortedBy { it.value }.joinToString(" · ") { (account, date) -> "${account.title} from ${date.full()}" }

/** An account that begins later than the others makes the months before it look cheaper than they were. */
internal fun missingText(starts: Map<Account, LocalDate>): String? {
    val first = YearMonth.from(starts.values.minOrNull() ?: return null)
    val late = starts.entries.sortedBy { it.value }.filter { YearMonth.from(it.value) > first }
    if (late.isEmpty()) return null
    return "What you paid from ${late.joinToString(" and ") { it.key.title }} before then is missing, so those months look cheaper than they were. Transfers to and from it can count as spending or income there."
}

internal fun Long.amountInput(): String = BigDecimal.valueOf(this, 2).toPlainString().replace('.', ',')

private val amount = Regex("""[+\-−]?(?:\d+(?:[.,]\d{0,2})?|[.,]\d{1,2})""")

internal fun cents(input: String): Long? {
    val value = input.trim()
    if (!amount.matches(value)) return null
    // Reject overflow instead of silently turning a large positive balance into a debt.
    return try {
        value.replace('−', '-').replace(',', '.').toBigDecimal().movePointRight(2).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}

internal fun Long.euros(): String {
    val digits = BigDecimal.valueOf(this, 2).abs().toPlainString()
    val units = digits.substringBefore('.').reversed().chunked(3).joinToString(".").reversed()
    return (if (this < 0) "−" else "") + units + "," + digits.substringAfter('.') + "\u00a0€"
}

/** With a plus when money came in. */
internal fun Long.signed() = (if (this > 0) "+" else "") + euros()

internal fun percent(part: Long, total: Long): String? {
    if (total <= 0) return null
    val value = part.toBigDecimal().movePointRight(2).divide(total.toBigDecimal(), 1, HALF_UP)
    return value.toPlainString().replace('.', ',').replace('-', '−') + "%"
}

internal fun signedPercent(part: Long, total: Long) = percent(part, total)?.let { if (part > 0) "+$it" else it }

internal data class Position(val holding: Holding, val price: Price?) {
    val value = price?.let { (it.cents * holding.shares).setScale(0, HALF_UP).longValueExact() } ?: holding.costCents
}

internal class Valuation(holdings: List<Holding>, prices: Map<String, Price>) {
    val positions = holdings.map { Position(it, prices[it.isin]) }.sortedByDescending { it.value }
    val total = positions.sumOf { it.value }
    val cost = holdings.sumOf { it.costCents }
    val gain = total - cost
    val missing = positions.count { it.price == null }

    // Different exchanges can have different closing days.
    val dates: String? = positions.mapNotNull { it.price?.date }.sorted().let {
        when {
            it.isEmpty() -> null
            it.first() == it.last() -> it.first().full()
            else -> "${it.first().full()} – ${it.last().full()}"
        }
    }
}
