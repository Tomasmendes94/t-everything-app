package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Holding
import io.github.tomasmendes94.everything.feature.money.domain.Price
import java.math.BigDecimal
import java.math.RoundingMode.HALF_UP
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

internal fun LocalDate.short() = format(shortDate)
internal fun LocalDate.full() = format(fullDate)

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
