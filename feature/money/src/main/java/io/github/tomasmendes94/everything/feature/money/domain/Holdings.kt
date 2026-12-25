package io.github.tomasmendes94.everything.feature.money.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/** From everything that was ever read. */
internal fun portfolio(movements: List<Movement>, today: LocalDate): Portfolio {
    val past = movements.filter { it.date <= today }
    val lots = LinkedHashMap<String, MutableList<Lot>>()
    val names = HashMap<String, String>()
    /** Paid for shares that come in a line of their own. */
    val prepaid = HashMap<String, BigDecimal>()
    var incomplete = false
    var cameFree = false
    val splits = ArrayList<Split>()

    fun of(isin: String) = lots.getOrPut(isin) { ArrayList() }
    fun leave(isin: String, shares: BigDecimal) {
        if (!of(isin).takeFirst(shares)) incomplete = true
    }

    /** The same money, over another number of shares. */
    fun split(isin: String, date: LocalDate, after: BigDecimal, before: BigDecimal) {
        val have = of(isin)
        val scaled = have.scaled(after, before)
        have.clear()
        have += scaled
        splits += Split(isin, date, after.divide(before, MathContext.DECIMAL64))
    }

    past.filter { it.trade != null }.sortedBy { it.date }.groupBy { it.date }.forEach { (date, day) ->
        val trades = day.map { it.cents.toBigDecimal() to checkNotNull(it.trade) }
        trades.forEach { (_, trade) -> if (trade.name.isNotBlank()) names[trade.isin] = trade.name }
        // A file does not say what came first on a day. Buying first never sells what is not there yet.
        val (free, paid) = trades.partition { (cents, _) -> cents.signum() == 0 }
        paid.forEach { (cents, trade) ->
            if (trade.shares.signum() > 0) of(trade.isin) += Lot(trade.shares, -cents)
            if (trade.shares.signum() == 0) prepaid.merge(trade.isin, -cents, BigDecimal::add)
        }
        val changes = free.groupBy({ it.second.isin }, { it.second.shares }).mapValues { (_, shares) -> shares.sumOf { it } }
        val gone = changes.filterValues { it.signum() < 0 }.keys
        val come = changes.filterValues { it.signum() > 0 }.keys
        if (gone.size == 1 && come.size == 1 && of(come.single()).isEmpty()) {
            // The security got another ISIN: what it cost stays.
            val old = of(gone.single())
            val before = old.sumOf { it.shares }
            if (before.isSame(-changes.getValue(gone.single()))) {
                of(come.single()) += old.scaled(changes.getValue(come.single()), before)
                old.clear()
            } else {
                incomplete = true
                old.clear()
                of(come.single()) += Lot(changes.getValue(come.single()), BigDecimal.ZERO)
            }
        } else {
            come.forEach { isin ->
                val shares = changes.getValue(isin)
                val have = of(isin)
                val cost = prepaid.remove(isin)
                val before = have.sumOf { it.shares }
                if (cost != null || before.signum() == 0) {
                    have += Lot(shares, cost ?: BigDecimal.ZERO)
                    if (cost == null) cameFree = true
                } else {
                    split(isin, date, before + shares, before)
                }
            }
            gone.forEach { isin ->
                val shares = -changes.getValue(isin)
                val before = of(isin).sumOf { it.shares }
                if (shares < before - DUST) split(isin, date, before - shares, before) else leave(isin, shares)
            }
        }
        paid.filter { (_, trade) -> trade.shares.signum() < 0 }.forEach { (_, trade) -> leave(trade.isin, -trade.shares) }
    }

    return Portfolio(
        holdings = lots.filterValues { it.isNotEmpty() }.map { (isin, own) ->
            Holding(
                isin, names[isin] ?: isin, own.sumOf { it.shares }.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it },
                own.sumOf { it.cost }.setScale(0, RoundingMode.HALF_UP).toLong(),
            )
        }.sortedByDescending { it.costCents },
        returnsThisYearCents = past.filter { it.date.year == today.year && it.isReturn }.sumOf { it.cents },
        incomplete = incomplete,
        free = cameFree,
        splits = splits,
    )
}

/** Interest or a dividend. */
internal val Movement.isReturn get() = (chosen ?: hint) == Category.RETURNS

/** Shares that were bought together, and what is left of what they cost, in cents. */
private class Lot(val shares: BigDecimal, val cost: BigDecimal)

/** Removes the oldest [shares]. False when there were not that many. */
private fun MutableList<Lot>.takeFirst(shares: BigDecimal): Boolean {
    var left = shares
    while (left > DUST) {
        val lot = removeFirstOrNull() ?: return false
        val rest = lot.shares - left
        if (rest > DUST) add(0, Lot(rest, lot.cost * rest.divide(lot.shares, MathContext.DECIMAL64)))
        left -= lot.shares
    }
    return true
}

private fun List<Lot>.scaled(to: BigDecimal, from: BigDecimal) =
    map { Lot((it.shares * to).divide(from, MathContext.DECIMAL64), it.cost) }

private fun BigDecimal.isSame(other: BigDecimal) = (this - other).abs() <= DUST

/** Banks round fractions of a share. */
private val DUST = BigDecimal("0.000001")
