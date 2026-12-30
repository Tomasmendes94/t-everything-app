package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Investments
import io.github.tomasmendes94.everything.feature.money.domain.MonthPrices
import io.github.tomasmendes94.everything.feature.money.domain.pricesOf
import io.github.tomasmendes94.everything.feature.money.domain.returnPerYear
import java.time.LocalDate
import kotlin.math.roundToLong

/** What the holdings cost and were worth at the end of each month. [now] is the figure above it, so the last month is equal to it. */
internal class PastValue(data: Investments, now: Valuation, prices: Map<String, MonthPrices>) {
    val months = data.months.map { it.month }
    private val valuations = data.months.dropLast(1).map { Valuation(it.holdings, data.pricesOf(it.month, prices)) } + now
    val cost: List<Long> = valuations.map { it.cost }

    /** Null when one of the holdings has no price: a part of the value would look like a loss. */
    val value: List<Long?> = valuations.map { if (it.missing == 0) it.total else null }

    private val without = valuations.dropLast(1).flatMap { month -> month.positions.filter { it.price == null } }.map { it.holding }.distinctBy { it.isin }

    /** Why some months have no value. */
    val why: String? = when {
        without.isEmpty() -> if (now.missing > 0) "This month has no value: a holding has no price." else null
        without.any { it.isin !in prices } -> "Some months have no value yet: T has not got all the old prices."
        else -> {
            val names = without.map { it.name.ifBlank { it.isin } }
            val some = names.take(2).joinToString(" and ") + if (names.size > 2) " and ${names.size - 2} more" else ""
            "Months with a dash have no value: there is no usable old price for $some."
        }
    }
}

/** The return per year, such as "7,1%", with all that you gained or lost, or why there is none. */
internal class YearlyReturn(data: Investments, value: Valuation, today: LocalDate) {
    private val since = data.flows.firstOrNull()?.date
    val why: String? = when {
        data.portfolio.incomplete -> "Not known while purchases are missing."
        data.portfolio.free -> "Not known: some units came in without a price."
        since == null -> "Not known: there are no purchases."
        today < since.plusYears(1) -> "From ${since.plusYears(1).full()}, a year after your first purchase."
        value.missing > 0 -> "Not known while a holding has no price."
        else -> null
    }
    /** Also on what you sold, which the gain on the holdings of now does not have. */
    val gain: String? = if (why == null && since != null) "In total ${(data.flows.sumOf { it.cents } + value.total).euros()} since ${since.full()}" else null
    val figure: String? = if (why == null) returnPerYear(data.flows, value.total, today)?.let { percent((it * 1_000_000).roundToLong(), 1_000_000) } else null
}

/** What a holding is of the total, for the bar: the largest ones, and the rest together. */
internal class Spread(value: Valuation) {
    val largest = value.positions.take(LARGEST).filter { it.value > 0 }
    val rest = value.positions.drop(largest.size)
    val restCents = rest.sumOf { it.value }

    private companion object { const val LARGEST = 5 }
}
