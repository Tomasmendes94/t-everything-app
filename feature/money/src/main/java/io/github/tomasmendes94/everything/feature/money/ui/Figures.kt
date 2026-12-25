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
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

internal fun LocalDate.short() = format(shortDate)
internal fun LocalDate.full() = format(fullDate)

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

internal fun YearMonth.title(): String = format(monthTitle)

internal fun payments(count: Int) = if (count == 1) "1 payment" else "$count payments"

/** How [spent] compares with what a whole month usually costs. A month that is not over says nothing about spending less. */
internal fun usualText(spent: Long, usual: Long, running: Boolean): String {
    if (usual <= 0) return "Usually nothing"
    val whole = "Usually ${usual.euros()}" + if (running) " in a whole month" else ""
    return when {
        spent > usual -> "$whole · ${if (running) "already " else ""}${(spent - usual).euros()} more"
        spent < usual && !running -> "$whole · ${(usual - spent).euros()} less"
        else -> whole
    }
}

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

internal fun Due.whenDue(today: LocalDate) = (if (state == DueState.OVERDUE) "Overdue since " else "Next due ") + date.near(today)

internal fun comeBackText(count: Int) = if (count == 1) "1 payment comes back every month" else "$count payments come back every month"

/** With the year when it is not this one. */
private fun LocalDate.near(today: LocalDate) = if (year == today.year) short() else full()

/** From when the accounts are in the figures. One that begins later makes the months before it look cheaper than they were. */
internal fun startsText(starts: Map<Account, LocalDate>): String {
    val sorted = starts.entries.sortedBy { it.value }
    val late = sorted.filter { YearMonth.from(it.value) > YearMonth.from(sorted.first().value) }
    return sorted.joinToString(", ", postfix = ".") { (account, date) -> "${account.title} from ${date.full()}" } +
        if (late.isEmpty()) "" else " What you paid from ${late.joinToString(" and ") { it.key.title }} before then is missing, so those months look cheaper than they were. Transfers to and from it can count as spending or income there."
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

internal fun Long.euros(whole: Boolean = false): String {
    val rounded = BigDecimal.valueOf(this, 2).setScale(if (whole) 0 else 2, HALF_UP)
    val digits = rounded.abs().toPlainString()
    val units = digits.substringBefore('.').reversed().chunked(3).joinToString(".").reversed()
    val fraction = if (whole) "" else "," + digits.substringAfter('.')
    return (if (rounded.signum() < 0) "−" else "") + units + fraction + "\u00a0€"
}

internal fun percent(part: Long, total: Long): String? {
    if (total <= 0) return null
    val value = part.toBigDecimal().movePointRight(2).divide(total.toBigDecimal(), 1, HALF_UP)
    return value.toPlainString().replace('.', ',').replace('-', '−') + "%"
}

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
