package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.abs

/** A payment may come this many days before or after the due date. Together less than a month, so that it never fits two of them. */
internal const val EARLY_DAYS = 7L
internal const val LATE_DAYS = 20L

internal data class Occurrence(val bill: Bill, val date: LocalDate)

/** Counted from the anchor every time: after 31 January and 28 February comes 31 March. */
internal fun occurrences(bill: Bill, from: LocalDate, to: LocalDate): List<Occurrence> {
    val first = ChronoUnit.MONTHS.between(YearMonth.from(bill.anchor), YearMonth.from(from)) / bill.every.months - 1
    val dates = generateSequence(first) { it + 1 }.map { bill.anchor.plusMonths(it * bill.every.months) }
    return dates.dropWhile { it < from }.takeWhile { it <= to }.map { Occurrence(bill, it) }.toList()
}

/** Which movement pays what. The most certain pairs first; a movement pays one thing, and everything is paid once. */
internal fun payments(occurrences: List<Occurrence>, entries: List<Entry>): Map<Occurrence, Movement> {
    class Candidate(val due: Occurrence, val movement: Movement, val certainty: Int) {
        val difference = abs(-movement.cents - due.bill.cents)
        val days = abs(DAYS.between(due.date, movement.date))
    }
    val result = LinkedHashMap<Occurrence, Movement>()
    val used = HashSet<String>()
    occurrences.flatMap { one ->
        entries.filter { it.movement.date in one.date.minusDays(EARLY_DAYS)..one.date.plusDays(LATE_DAYS) }
            .mapNotNull { entry -> certainty(one.bill, entry)?.let { Candidate(one, entry.movement, it) } }
    }.sortedWith(compareBy({ it.certainty }, { it.difference }, { it.days }, { it.due.date }, { it.movement.id })).forEach {
        if (it.due !in result && used.add(it.movement.id)) result[it.due] = it.movement
    }
    return result
}

/** 0 is the best. Null when [entry] does not pay [bill]. */
private fun certainty(bill: Bill, entry: Entry): Int? {
    val paid = -entry.movement.cents
    val own = bill.category.group == Group.OWN
    if (paid <= 0 || entry.movement.account != bill.account || own != (entry.category.group == Group.OWN)) return null
    // Energy is not the same every month, but a big purchase at Amazon is not the subscription.
    val near = paid * 2 >= bill.cents && paid <= bill.cents * 2
    val key = merchantKey(entry.movement.text)
    val name = merchantKey(bill.name)
    // What you chose yourself counts: it is the way to say that this is not the bill. Not for the same shop and
    // amount, or a bill made from a payment you called Health would never be paid.
    val chosen = entry.movement.chosen
    val same = key.isNotEmpty() && key == bill.merchantKey && paid == bill.cents
    if (!same && chosen != null && chosen.group == Group.FLEXIBLE && chosen != bill.category) return null
    // A ticket of "Cinemas NOS" is not the bill of "NOS".
    val fits = entry.unsure || entry.category == bill.category || entry.category.group == Group.FIXED || paid == bill.cents
    return when {
        near && key.isNotEmpty() && key == bill.merchantKey -> 0
        near && key.isNotEmpty() && key == name && bill.merchantKey == null -> 1
        near && fits && key.isNotEmpty() && name.isNotEmpty() && (" $name " in " $key " || " $key " in " $name ") -> 1
        // A typed bill such as "Rent" does not have the name of who gets it.
        bill.merchantKey != null -> null
        // A savings plan buys for a few cents more or less.
        bill.category == Category.INVESTMENT -> 2.takeIf { entry.category == Category.INVESTMENT && abs(paid - bill.cents) * 100 <= bill.cents }
        else -> 2.takeIf { paid == bill.cents && (entry.unsure || entry.category == bill.category || entry.category.group == Group.FIXED) }
    }
}

/** When [bill] has to be paid next, or should have been. [view] is the current month. */
internal fun nextDue(bill: Bill, view: MonthView, today: LocalDate): Due {
    (view.dues + view.soon).filter { it.bill.id == bill.id && it.paidBy == null }.minByOrNull { it.date }?.let { return it }
    // What is due before that day and is not in the view was paid early.
    val from = maxOf(bill.anchor, today.plusDays(SOON_DAYS + 1))
    return Due(bill, occurrences(bill, from, from.plusMonths(bill.every.months + 1)).first().date, DueState.DUE, paidBy = null)
}
