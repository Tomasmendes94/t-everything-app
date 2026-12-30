package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate
import java.time.YearMonth

// What more than one month says. Every month is made by monthView, so its figures are the ones of the Month tab.

/** All months from the first movement until now, oldest first. [movements] are all there are. */
internal fun history(
    today: LocalDate,
    movements: List<Movement>,
    budget: Budget,
    bills: List<Bill>,
    rule: (String) -> Category?,
    data: List<AccountData>,
): List<MonthView> {
    val first = movements.minOfOrNull { it.date } ?: return emptyList()
    val once = remembered(rule)
    return months(YearMonth.from(first), YearMonth.from(today)).map { monthView(it, today, movements, budget, bills, once, data) }
}

/** [movements] has to have those from [recentDays]. The accounts are left out: only the current month needs their balances. */
internal fun recent(
    month: YearMonth,
    today: LocalDate,
    movements: List<Movement>,
    budget: Budget,
    bills: List<Bill>,
    rule: (String) -> Category?,
): Recent {
    val first = movements.minOfOrNull { it.date } ?: return Recent(emptyList(), emptyMap())
    val once = remembered(rule)
    val from = maxOf(month.minusMonths(USUAL_MONTHS), YearMonth.from(first))
    val months = months(from, minOf(month.minusMonths(1), YearMonth.from(today))).map { monthView(it, today, movements, budget, bills, once, emptyList()) }
    return Recent(months, starts(movements))
}

internal fun recentDays(month: YearMonth): ClosedRange<LocalDate> =
    month.minusMonths(USUAL_MONTHS).atDay(1).minusDays(MONTH_BEFORE)..month.minusMonths(1).atEndOfMonth().plusDays(MONTH_AFTER)

/**
 * What a whole month costs per category: the median of the six [months] before [view] that are over. A month without
 * spending counts as 0. A month only counts when T has it from its first day, for every account that pays the category
 * ([starts]): otherwise the bills of an account that is new in T would look unusual. A category without enough months is not in it.
 */
internal fun usual(view: MonthView, months: List<MonthView>, starts: Map<Account, LocalDate>, today: LocalDate): Map<Category, Long> {
    val before = months.filter { it.month >= view.month.minusMonths(USUAL_MONTHS) && it.month < view.month && it.month < YearMonth.from(today) }
    val paidFrom = (before + view).flatMap { month -> month.entries.map { month.categoryOf(it) to it.movement.account } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    return Category.entries.filter { it.group in SPENDING }.mapNotNull { category ->
        // Nothing was ever paid from it: then any account will do.
        val since = paidFrom[category]?.maxOf { starts[it] ?: LocalDate.MAX } ?: starts.values.minOrNull() ?: return@mapNotNull null
        val known = before.filter { it.month.atDay(1) >= since }
        if (known.size < USUAL_AT_LEAST) null else category to median(known.map { it.spent(category) })
    }.toMap()
}

private fun median(values: List<Long>): Long {
    val sorted = values.sorted()
    return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
}

/** Payments with the same [merchantKey]: a shop, or a person. Refunds lower [cents]. */
data class Shop(
    val key: String,
    val name: String,
    /** What was spent there. Positive. */
    val cents: Long,
    /** How often money went out. */
    val payments: Int,
    /** Newest first. */
    val entries: List<Entry>,
) {
    val averageCents: Long? get() = if (payments > 0) cents / payments else null

    fun spentIn(month: YearMonth): Long = -entries.filter { YearMonth.from(it.movement.date) == month }.sumOf { it.movement.cents }
}

/** Where the money went, most of it first. Transfers between own accounts, investments and income are not in it. [entries] are newest first. */
internal fun shops(entries: List<Entry>): List<Shop> = byKey(entries.filter { it.category.group in SPENDING && !it.movement.isInvestment })
    .map { (key, them) -> Shop(key, them.first().merchant, -them.sumOf { it.movement.cents }, them.count { it.movement.cents < 0 }, them) }
    .sortedWith(compareByDescending<Shop> { it.cents }.thenBy { it.name })

/** Payments of one shop or person that T does not know. */
data class Unknown(val key: String, val name: String, /** Negative is money that went out. */ val cents: Long, /** Newest first. */ val entries: List<Entry>)

/** What T does not know, most money first. Without the ones that do not say who it was: one category for those would be wrong. */
internal fun unknown(entries: List<Entry>): List<Unknown> = byKey(entries.filter { it.unsure })
    .filterKeys(::saysWho)
    .map { (key, them) -> Unknown(key, them.first().merchant, them.sumOf { it.movement.cents }, them) }
    .sortedWith(compareByDescending<Unknown> { one -> one.entries.sumOf { kotlin.math.abs(it.movement.cents) } }.thenBy { it.name })

/** Spending, the categories with the most payments first. Not cash and [Category.OTHER]: those say nothing about a shop. */
internal fun mostUsed(entries: List<Entry>): List<Category> {
    val count = entries.filter { !it.unsure }.groupingBy { it.category }.eachCount()
    return Category.entries.filter { it.group in SPENDING && it != Category.CASH && it != Category.OTHER }.sortedByDescending { count[it] ?: 0 }
}

/** What to offer first for [shop]. [used] are the [mostUsed]. */
internal fun likely(shop: Unknown, used: List<Category>): List<Category> = when {
    shop.cents > 0 -> listOf(Category.INCOME, Category.TRANSFER) + used.take(2)
    // A person can also be you, at another bank.
    isTransfer(shop.entries.first().movement.text) -> used.take(3) + Category.TRANSFER
    else -> used.take(5)
}

private fun byKey(entries: List<Entry>) = entries.groupBy { merchantKey(it.movement.text) }.filterKeys { it.isNotEmpty() }

/** From when each account is in the figures. */
internal fun starts(movements: List<Movement>): Map<Account, LocalDate> = movements.groupBy { it.account }.mapValues { (_, them) -> them.minOf { it.date } }

private fun months(from: YearMonth, to: YearMonth) = generateSequence(from) { it.plusMonths(1) }.takeWhile { it <= to }.toList()

/** Looking up a rule is slow, and every month asks for the same shops. */
private fun remembered(rule: (String) -> Category?): (String) -> Category? {
    val known = HashMap<String, Category?>()
    return { key -> if (key in known) known[key] else rule(key).also { known[key] = it } }
}

internal const val USUAL_MONTHS = 6L
private const val USUAL_AT_LEAST = 3
