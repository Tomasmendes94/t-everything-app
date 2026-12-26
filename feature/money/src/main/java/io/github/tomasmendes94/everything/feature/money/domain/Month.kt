package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * [movements] has to have those from [MONTH_BEFORE] days before [month] until [MONTH_AFTER] days after it, because payments
 * and transfers do not keep to the end of a month, and everything since the known balances. [rule] gets a [merchantKey].
 */
internal fun monthView(
    month: YearMonth,
    today: LocalDate,
    movements: List<Movement>,
    budget: Budget,
    bills: List<Bill>,
    rule: (String) -> Category?,
    data: List<AccountData>,
): MonthView {
    val first = month.atDay(1)
    val last = month.atEndOfMonth()
    val current = month == YearMonth.from(today)
    val all = entries(movements.filter { it.date in first.minusDays(MONTH_BEFORE)..last.plusDays(MONTH_AFTER) }, rule)

    val due = bills.flatMap { occurrences(it, month.minusMonths(1).atDay(1), month.plusMonths(1).atEndOfMonth()) }
    val payments = payments(due, all)
    val paidBill = payments.entries.associate { (due, movement) -> movement.id to due.bill }
    val entries = all.filter { it.movement.date in first..last }
        .map { entry -> paidBill[entry.movement.id]?.takeIf { entry.movement.chosen == null && it.category.group != Group.OWN }?.let { entry.copy(category = it.category, unsure = false) } ?: entry }
        .sortedWith(compareByDescending<Entry> { it.movement.date }.thenBy { it.movement.id })
    fun group(entry: Entry) = entry.category.group.let { if (it == Group.FLEXIBLE && entry.movement.id in paidBill) Group.FIXED else it }
    fun sum(group: Group) = entries.filter { group(it) == group }.sumOf { it.movement.cents }

    val until = data.associate { it.account to it.until }
    val everyDue = due.map { one ->
        val paidBy = payments[one]
        // While T has no data after the due date, it cannot know that a bill was not paid.
        val late = one.date < today && until[one.bill.account]?.isAfter(one.date) == true
        Due(one.bill, one.date, if (paidBy != null) DueState.PAID else if (late) DueState.OVERDUE else DueState.DUE, paidBy)
    }.filter { it.paidBy != null || it.date >= it.bill.anchor } // from before the bill was in T
        .filter { it.date >= first || current && it.paidBy == null && it.date.plusDays(LATE_DAYS) >= today }
        .sortedBy { it.date }
    val dues = everyDue.filter { it.date <= last }
    val unpaid = if (current) dues.filter { it.paidBy == null } else emptyList()

    // The balance can be newer than the movements. What was due in between T cannot see, but the balance is from after it.
    val toPay = unpaid.filterNot { due ->
        val one = data.firstOrNull { it.account == due.bill.account }
        one?.balance != null && due.date < one.balance.balance.date && (one.until == null || one.until <= due.date)
    }
    val accounts = data.mapNotNull { one ->
        val balance = one.balance?.on(today, movements)
        val known = one.until ?: one.balance?.balance?.date ?: return@mapNotNull null
        AccountState(
            account = one.account,
            balanceCents = balance,
            until = known,
            stale = known.plusDays(STALE_DAYS) < today,
            shortCents = balance?.minus(toPay.filter { it.bill.account == one.account }.sumOf { it.bill.cents })?.takeIf { it < 0 },
        )
    }

    val spent = -sum(Group.FLEXIBLE)
    val left = budget.limitCents?.minus(spent)
    val cash = accounts.takeIf { current && it.isNotEmpty() && it.none { account -> account.balanceCents == null } && data.none { one -> one.balanceIsOld(today) } }?.let { known ->
        // What goes to your other account is still there to spend.
        known.sumOf { it.balanceCents ?: 0 } - toPay.filter { it.bill.category != Category.TRANSFER }.sumOf { it.bill.cents } - budget.keepCents
    }
    val byCash = left != null && cash != null && cash < left
    return MonthView(
        month = month,
        spentCents = spent,
        limitCents = budget.limitCents,
        leftCents = if (byCash) cash else left,
        leftByCash = byCash,
        byCategory = entries.filter { group(it) == Group.FLEXIBLE }.groupBy { it.category }
            .map { (category, them) -> category to -them.sumOf { it.movement.cents } }.filter { it.second != 0L }.sortedByDescending { it.second },
        fixedCents = -sum(Group.FIXED),
        // Something else that pays a bill, such as a payment you called Health, is a bill here.
        fixedByCategory = entries.filter { group(it) == Group.FIXED }.groupBy { if (it.category.group == Group.FIXED) it.category else Category.BILLS }
            .map { (category, them) -> category to -them.sumOf { it.movement.cents } }.filter { it.second != 0L }.sortedByDescending { it.second },
        incomeCents = sum(Group.INCOME),
        investedCents = -entries.filter { it.category == Category.INVESTMENT }.sumOf { it.movement.cents },
        dues = dues,
        accounts = accounts,
        entries = entries,
        soon = if (current) everyDue.filter { it.paidBy == null && it.date <= today.plusDays(SOON_DAYS) }.sortedBy { it.state != DueState.OVERDUE } else emptyList(),
        paying = entries.mapNotNullTo(HashSet()) { entry -> entry.movement.id.takeIf { it in paidBill } },
    )
}

/** Old is a balance with nothing after it, no movements and no newer balance, for [STALE_DAYS]. */
private fun AccountData.balanceIsOld(today: LocalDate): Boolean =
    listOfNotNull(until, balance?.balance?.date).maxOrNull()?.let { it.plusDays(STALE_DAYS) < today } == true

/** Enough for a bill of the month before that was paid early, and to find what a refund belongs to. */
internal const val MONTH_BEFORE = 40L

/** Enough for a bill of the last day that was paid late. */
internal const val MONTH_AFTER = LATE_DAYS + 5
