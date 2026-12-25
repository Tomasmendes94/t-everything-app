package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.abs
import kotlin.math.roundToInt

// Finds the bills that you did not tell T about. A wrong one is worse than a missed one, so when in doubt it says nothing.

/** Payments to one shop or person that come back at a regular distance, and that no bill covers. */
data class Suggestion(
    /** The [merchantKey] of the payments. */
    val key: String,
    val every: Every,
    /** Newest first. */
    val entries: List<Entry>,
    /** The amount is mostly the same. False for energy, for instance. */
    val steady: Boolean,
    val change: PriceChange?,
) {
    val latest: Entry get() = entries.first()
    val cents: Long get() = latest.paid

    /** The same on every device that has the same payments. */
    val id: String get() = shortHash("$key|$every|$cents|${latest.movement.date}")
}

/** You said that this is not a bill. */
data class Dismissed(/** [shortHash] of the [merchantKey]. */ val shop: String, val every: Every, val cents: Long, val date: LocalDate)

/** What is paid now is not what was paid before. */
data class PriceChange(
    /** Null when T only knows that the bill has another amount. */
    val from: Long?,
    val to: Long,
    /** The first payment of [to]. */
    val since: LocalDate,
) {
    val up: Boolean get() = from != null && to > from
}

data class ComingBack(
    /** Monthly ones first. */
    val suggestions: List<Suggestion>,
    /** By the ID of the bill, when it does not have the new amount yet. */
    val changes: Map<String, PriceChange>,
) {
    val monthly: List<Suggestion> get() = suggestions.filter { it.every == Every.MONTH }
}

/**
 * What is monthly follows only from the last months, also when [entries] go further back. So the Month tab, which does not
 * read more than those, finds the same monthly ones as the screen that reads everything. [until] is the last day T has data for.
 */
internal fun comingBack(entries: List<Entry>, bills: List<Bill>, dismissed: List<Dismissed>, until: Map<Account, LocalDate>, today: LocalDate): ComingBack {
    val since = YearMonth.from(today).minusMonths(USUAL_MONTHS).atDay(1)
    val monthly = look(entries.filter { it.movement.date >= since }, listOf(Every.MONTH), bills, dismissed, until)
    val others = look(entries, listOf(Every.QUARTER, Every.YEAR), bills, dismissed, until)
    return ComingBack(monthly.suggestions + others.suggestions, monthly.changes + others.changes)
}

private fun look(entries: List<Entry>, rhythms: List<Every>, bills: List<Bill>, dismissed: List<Dismissed>, until: Map<Account, LocalDate>): ComingBack {
    val sorted = entries.sortedWith(compareByDescending<Entry> { it.movement.date }.thenBy { it.movement.id })
    if (sorted.isEmpty()) return ComingBack(emptyList(), emptyMap())
    val regular = rhythms.flatMap { regular(sorted, it) }
    val due = bills.flatMap { occurrences(it, sorted.last().movement.date.minusDays(LATE_DAYS), sorted.first().movement.date.plusDays(EARLY_DAYS)) }
    val payer = payments(due, sorted).entries.associate { (due, movement) -> movement.id to due.bill }
    val covered = regular.associateWith { one ->
        bills.filter { it.covers(one, payer) }.maxByOrNull { bill -> one.entries.count { payer[it.movement.id] == bill } }
    }

    val known = sorted.groupBy { it.movement.account }.mapValues { (account, them) -> maxOf(them.first().movement.date, until[account] ?: LocalDate.MIN) }
    val hidden = hidden(regular, dismissed)
    val suggestions = regular.filter { one ->
        val last = one.latest.movement
        val stopped = last.date.plusMonths(one.every.months).plusDays(LATE_DAYS) < known.getValue(last.account)
        covered[one] == null && one !in hidden && !stopped
    }
    val changes = bills.filter { it.every in rhythms && it.category.group != Group.OWN }.mapNotNull { bill ->
        // A bill without a shop, such as a typed "Rent", is only paid by its own amount. The payments around those show the new one.
        val paid = listOf(sorted.filter { payer[it.movement.id] == bill }) + covered.filterValues { it == bill }.keys.map { it.entries }
        paid.filter { it.isNotEmpty() }.maxWithOrNull(compareBy({ it.first().movement.date }, { it.size }))
            ?.let { priceChange(it, bill.every, bill.cents)?.takeIf { change -> change.isSure(it, sorted) } }?.let { bill.id to it }
    }.toMap()
    return ComingBack(suggestions.sortedWith(compareBy<Suggestion> { it.every }.thenBy { it.latest.merchant.lowercase() }.thenBy { it.cents }), changes)
}

/** One new amount can also be something else that you bought at the shop, while the bill still has to come. */
private fun PriceChange.isSure(paid: List<Entry>, all: List<Entry>): Boolean {
    if (paid.count { same(it.paid, to) } > 1) return true
    val key = merchantKey(paid.first().movement.text)
    val there = all.filter { it.movement.cents < 0 && it.movement.date >= paid.last().movement.date && merchantKey(it.movement.text) == key }
    return withoutDoubles(there).size <= paid.size
}

private val Entry.paid get() = -movement.cents

/** Apart from a few cents, or the exchange rate. */
private fun same(one: Long, other: Long): Boolean = abs(one - other).let { it <= FEW_CENTS || it * 100 <= maxOf(one, other) * 3 }

/** As far apart as two payments of one bill can be. */
private fun near(one: Long, other: Long) = one <= other * 2 && other <= one * 2

/** All that comes back [every] so often, also what stopped. [entries] are newest first. */
private fun regular(entries: List<Entry>, every: Every): List<Suggestion> {
    // Money to somebody who is you on another line stays yours.
    val own = entries.filter { it.category == Category.TRANSFER }.mapTo(HashSet()) { merchantKey(it.movement.text) }
    return entries.filter { it.movement.cents < 0 && it.category.group in SPENDING && it.category != Category.CASH && !it.movement.isInvestment }
        .groupBy { merchantKey(it.movement.text) }
        .filterKeys { it.isNotEmpty() && it !in own && saysWho(it) }
        .flatMap { (key, them) -> chains(withoutDoubles(them), every).map { Suggestion(key, every, it, it.isSteady(), priceChange(it, every, null)) } }
}

/** One of the payments that were charged twice. */
private fun withoutDoubles(payments: List<Entry>): List<Entry> {
    val left = ArrayList<Entry>()
    payments.forEach { one -> if (left.none { it.paid == one.paid && DAYS.between(one.movement.date, it.movement.date) <= DOUBLE_DAYS }) left += one }
    return left
}

/** There can be more than one at a shop, such as two subscriptions in an app store. */
private fun chains(payments: List<Entry>, every: Every): List<List<Entry>> {
    val free = payments.toMutableList()
    return payments.mapNotNull { start ->
        if (start !in free) return@mapNotNull null
        val chain = chain(start, free, every)
        // When the older payments do not fit, the ones of the same amount can still be enough.
        listOf(chain, chain.takeWhile { same(it.paid, start.paid) }).firstOrNull { it.comesBack(payments, every) }?.also { free -= it.toSet() }
    }
}

/** From [start] back in time, one payment for each time. */
private fun chain(start: Entry, free: List<Entry>, every: Every): List<Entry> {
    val margin = start.margin(every)
    fun at(times: Long, amount: (Long) -> Boolean): List<Entry> {
        val date = start.movement.date.minusMonths(times * every.months)
        return free.filter { abs(DAYS.between(date, it.movement.date)) <= margin && amount(it.paid) }
    }
    val chain = arrayListOf(start)
    var times = 0L
    var missed = 0
    while (true) {
        times++
        val before = chain.last().paid
        val found = at(times) { same(it, before) }.minByOrNull { abs(it.paid - before) }
            // Another price, but only when the old one ended there: otherwise it is another subscription.
            ?: at(times) { near(it, before) }.filter { old -> at(times - 1) { same(it, old.paid) }.isEmpty() }.minByOrNull { abs(it.paid - before) }
        if (found != null) {
            chain += found
            missed = 0
        } else if (every != Every.MONTH || ++missed > 1) {
            return chain
        }
    }
}

/** Days before or after the expected one: weekends, holidays and the length of months. */
private fun Entry.margin(every: Every): Long = if (!isLikelyBill) 3 else when (every) {
    Every.MONTH -> 5
    Every.QUARTER -> 8
    Every.YEAR -> 10
}

/** T already knows it as something that is paid again and again, or it was collected by direct debit. */
private val Entry.isLikelyBill: Boolean get() = category.group == Group.FIXED || isDirectDebit(movement.text)

private fun List<Entry>.changes() = zipWithNext().count { (new, old) -> !same(new.paid, old.paid) }

private fun List<Entry>.isSteady() = changes() * 3 <= size

/** Enough to say that this is no chance. [all] are the payments of the shop. */
private fun List<Entry>.comesBack(all: List<Entry>, every: Every): Boolean {
    val others = all.filter { it.movement.date >= last().movement.date && it !in this }
    val quiet = others.size <= size / 4
    val times = (DAYS.between(last().movement.date, first().movement.date) / (every.months * DAYS_IN_MONTH)).roundToInt() + 1
    return when {
        times - size > size / 3 -> false // too many were skipped
        // The same amount in between: you just buy there often.
        others.count { other -> any { same(it.paid, other.paid) } } > size / 4 -> false
        // One new amount can also be something else that you bought there.
        size > 1 && others.isNotEmpty() && !same(this[0].paid, this[1].paid) -> false
        first().isLikelyBill -> when {
            !isSteady() -> size >= 3 && quiet
            every == Every.YEAR -> size >= 2
            else -> size >= 3
        }
        // Nothing but the payments says that it is a bill, so the amounts have to be exactly the same.
        else -> isSteady() && equals() >= (if (every == Every.YEAR) 3 else 4) + (if (quiet) 0 else 2)
    }
}

/** How many have the same amount as the one before or after. */
private fun List<Entry>.equals() = indices.count { this[it].paid == getOrNull(it - 1)?.paid || this[it].paid == getOrNull(it + 1)?.paid }

/** [payer]: the bill that each movement pays. */
private fun Bill.covers(one: Suggestion, payer: Map<String, Bill>): Boolean {
    // Also when you gave the bill another account or another rhythm.
    if (merchantKey == one.key && one.entries.any { same(it.paid, cents) }) return true
    val paid = one.entries.filter { payer[it.movement.id]?.id == id }
    // Another subscription at the same shop can pay this bill in a month without its own payment, but with another amount.
    return paid.count { same(it.paid, cents) } >= 2 || paid.any { it === one.latest && same(it.paid, cents) } || one.entries.take(3).count { it in paid } >= 2
}

/** What you dismissed. Each hides one, so that the other subscription at that shop stays. */
private fun hidden(found: List<Suggestion>, dismissed: List<Dismissed>): Set<Suggestion> {
    val left = dismissed.toMutableList()
    val hidden = HashSet<Suggestion>()
    dismissed.flatMap { no -> found.filter { it.every == no.every && shortHash(it.key) == no.shop }.mapNotNull { one -> no.fits(one)?.let { Triple(no, one, it) } } }
        .sortedWith(compareBy({ it.third }, { abs(it.first.cents - it.second.cents) }))
        .forEach { (no, one, _) -> if (no in left && one !in hidden) { left -= no; hidden += one } }
    return hidden
}

/** 0 is the best, null when it is something else. */
private fun Dismissed.fits(one: Suggestion): Int? = when {
    same(one.cents, cents) -> 0
    one.entries.any { same(it.paid, cents) } -> 1
    // The price changed so long ago that the old one is not among the payments any more.
    near(one.cents, cents) && sameDay(one) -> 2
    else -> null
}

private fun Dismissed.sameDay(one: Suggestion): Boolean {
    val latest = one.latest.movement.date
    val times = ChronoUnit.MONTHS.between(YearMonth.from(date), YearMonth.from(latest)) / every.months
    return (times - 1..times + 1).any { abs(DAYS.between(date.plusMonths(it * every.months), latest)) <= one.latest.margin(every) }
}

/**
 * [paid] are the payments of one bill, newest first. Null when nothing changed, when it is another amount every time, or when
 * the bill has the new amount already. [bill] is the amount of the bill, if there is one.
 */
internal fun priceChange(paid: List<Entry>, every: Every, bill: Long?): PriceChange? {
    val amounts = paid.map { it.paid }
    val now = amounts.first()
    val some = amounts.take(12) + listOfNotNull(bill)
    if (every != Every.YEAR && some.zipWithNext().count { (new, old) -> !same(new, old) } * 3 > some.size) return null

    // A rent goes up by 2%, but so does an exchange rate. The first was exactly the same before.
    val small = amounts.indexOfFirst { abs(it - now) > FEW_CENTS }.takeIf { it > 0 && amounts.drop(it).run { size >= 3 && take(3).distinct().size == 1 } }
    val large = amounts.indexOfFirst { !same(it, now) }.takeIf { index ->
        if (index < 0) return@takeIf false
        val before = amounts.drop(index).takeWhile { same(it, amounts[index]) }
        // Two payments that differ are not enough: energy does that too. A subscription does not.
        every == Every.YEAR || paid.first().category == Category.SUBSCRIPTIONS || before.count { it == before.first() } >= 2 || before.size >= 3 ||
            amounts.take(index).run { size >= 3 && distinct().size == 1 }
    }
    val index = small ?: large
    if (index == null) {
        // Every payment was the same, only the bill says something else.
        val other = bill != null && amounts.all { it == now } && !same(bill, now)
        return if (other && (amounts.size >= 3 || every == Every.YEAR)) PriceChange(bill.takeIf { every == Every.YEAR }, now, paid.last().movement.date) else null
    }
    val from = amounts[index]
    if (bill != null && abs(bill - from) >= abs(bill - now)) return null
    return PriceChange(from, now, paid[index - 1].movement.date)
}

private const val FEW_CENTS = 5L
private const val DOUBLE_DAYS = 3L
private const val DAYS_IN_MONTH = 30.44
