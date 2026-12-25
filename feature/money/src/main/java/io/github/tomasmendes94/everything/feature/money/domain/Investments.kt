package io.github.tomasmendes94.everything.feature.money.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.pow

/** What the Investments tab needs of the movements. The prices come later, and apart. */
data class Investments(
    val portfolio: Portfolio,
    /** Every month since the first purchase, oldest first. The last one is as of today. */
    val months: List<Owned>,
    /** Every month since the first interest or dividend, oldest first. */
    val returns: List<Returns>,
    /** What went into securities, negative, and what came out of them, dividends included. Oldest first. */
    val flows: List<CashFlow>,
    /** Per unit, in the biggest trade of a security before this month, split like today's prices. To check past prices with. */
    val paid: Map<String, Price>,
)

/** What you had at the end of [month]. The units are split like today's, because past prices are too. */
data class Owned(val month: YearMonth, val holdings: List<Holding>)

/** Received in [month], after tax. A correction can make it negative. */
data class Returns(val month: YearMonth, val dividendCents: Long, val interestCents: Long, /** T cannot tell which. */ val otherCents: Long)

data class CashFlow(val date: LocalDate, val cents: Long)

/** One share became [factor] shares on [date]. */
data class Split(val isin: String, val date: LocalDate, val factor: BigDecimal)

/** In euro cents per share, at the end of each month that has a price. */
typealias MonthPrices = Map<YearMonth, BigDecimal>

/** From everything that was ever read. */
internal fun investments(movements: List<Movement>, today: LocalDate): Investments {
    val portfolio = portfolio(movements, today)
    val past = movements.filter { it.date <= today }.sortedBy { it.date }
    val now = YearMonth.from(today)
    fun splitSince(isin: String, date: LocalDate) =
        portfolio.splits.filter { it.isin == isin && it.date > date }.fold(BigDecimal.ONE) { all, split -> all * split.factor }

    val months = past.firstOrNull { it.trade != null }?.let { first ->
        monthsUntil(YearMonth.from(first.date), now).map { month ->
            if (month == now) return@map Owned(month, portfolio.holdings)
            val end = month.atEndOfMonth()
            Owned(month, portfolio(past, end).holdings.map { it.copy(shares = it.shares * splitSince(it.isin, end)) })
        }
    }.orEmpty()

    val names = past.mapNotNullTo(HashSet()) { movement -> movement.trade?.name?.trim()?.lowercase()?.ifEmpty { null } }
    val received = past.filter { it.isReturn }
    val perMonth = received.groupBy { YearMonth.from(it.date) }
    return Investments(
        portfolio = portfolio,
        months = months,
        returns = received.firstOrNull()?.let { first ->
            monthsUntil(YearMonth.from(first.date), now).map { month ->
                val cents = perMonth[month].orEmpty().groupBy { it.kind(names) }.mapValues { (_, some) -> some.sumOf { it.cents } }
                Returns(month, cents[Kind.DIVIDEND] ?: 0, cents[Kind.INTEREST] ?: 0, cents[Kind.OTHER] ?: 0)
            }
        }.orEmpty(),
        flows = past.filter { it.hint == Category.INVESTMENT || it.trade != null || it.isReturn && it.kind(names) == Kind.DIVIDEND }
            .filter { it.cents != 0L }.map { CashFlow(it.date, it.cents) },
        paid = past.filter { YearMonth.from(it.date) < now && it.cents != 0L && it.trade != null && it.trade.shares.signum() != 0 }
            .groupBy { checkNotNull(it.trade).isin }.mapValues { (isin, trades) ->
                val biggest = trades.maxBy { kotlin.math.abs(it.cents) }
                val shares = checkNotNull(biggest.trade).shares
                // What you buy on the day of a split is split too, see [portfolio].
                val units = shares * splitSince(isin, if (shares.signum() > 0) biggest.date.minusDays(1) else biggest.date)
                Price(isin, biggest.cents.toBigDecimal().divide(units, 4, RoundingMode.HALF_UP).abs(), biggest.date)
            },
    )
}

private fun monthsUntil(first: YearMonth, last: YearMonth) = generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.toList()

private enum class Kind { DIVIDEND, INTEREST, OTHER }

/** Trade Republic writes the name of the security with a dividend. A security can have the word interest in its name. */
private fun Movement.kind(securities: Set<String>): Kind {
    val text = text.trim().lowercase()
    return when {
        text in securities -> Kind.DIVIDEND
        text.startsWith("interest") || "juros" in text.split(' ') -> Kind.INTEREST
        "dividend" in text || text == "distribution" -> Kind.DIVIDEND
        else -> Kind.OTHER
    }
}

/** For every security of a past month, the last day that its old prices have to include. After a split all of them change. */
internal fun Investments.pricesUntil(): Map<String, LocalDate> {
    val until = HashMap<String, LocalDate>()
    months.dropLast(1).forEach { (month, holdings) -> holdings.forEach { until[it.isin] = month.atEndOfMonth() } }
    portfolio.splits.forEach { split -> until.computeIfPresent(split.isin) { _, end -> maxOf(end, split.date) } }
    return until
}

/** The prices of [month] that can be used for [Owned.holdings]. */
internal fun Investments.pricesOf(month: YearMonth, all: Map<String, MonthPrices>): Map<String, Price> =
    all.filterKeys { it !in paid || fits(paid.getValue(it), all.getValue(it)) }
        .mapNotNull { (isin, months) -> months[month]?.let { Price(isin, it, month.atEndOfMonth()) } }.associateBy { it.isin }

/**
 * Whether you traded at about the price of that month. If not, there was a split that T does not know, such as one after
 * you sold everything: the old prices are then of other units than you had, and the value would be many times off.
 */
private fun fits(paid: Price, months: MonthPrices): Boolean {
    val month = YearMonth.from(paid.date)
    return listOfNotNull(months[month.minusMonths(1)], months[month]).any { paid.cents < it * SPLIT && it < paid.cents * SPLIT }
}

/** The smallest usual split gives 3 shares for 2. */
private val SPLIT = BigDecimal("1.45")

/**
 * The return per year at which [flows] would have grown to [valueCents] today: 0.07 is 7%. It counts when the money went
 * in and came out. Null when no such figure exists.
 */
internal fun returnPerYear(flows: List<CashFlow>, valueCents: Long, today: LocalDate): Double? {
    val all = flows + CashFlow(today, valueCents)
    val first = all.minOf { it.date }
    /** What is left over when money grows by [growth] a year. As seen from the first day, so that nothing gets too large. */
    fun left(growth: Double) = all.sumOf { it.cents * growth.pow(-DAYS.between(first, it.date) / 365.0) }

    val gain = left(1.0)
    if (gain == 0.0) return if (all.all { it.cents == 0L }) null else 0.0
    // Away from 0%, up for a gain and down for a loss, to the first growth where nothing is left over. Then ever closer to it.
    val step = if (gain > 0) 1.05 else 1 / 1.05
    var near = 1.0
    var far = step
    while (left(far) * gain > 0) {
        near = far
        far *= step
        if (far !in 1e-4..1e4) return null
    }
    repeat(60) {
        val middle = (near + far) / 2
        if (left(middle) * gain > 0) near = middle else far = middle
    }
    return (near + far) / 2 - 1
}
