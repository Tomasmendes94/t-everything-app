package io.github.tomasmendes94.everything.feature.money.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

// What the domain works out for the screens. Nothing here is stored: it follows from the movements, rules and bills.

enum class DueState { PAID, DUE, OVERDUE }

/** One time that a [bill] is due. */
data class Due(val bill: Bill, val date: LocalDate, val state: DueState, val paidBy: Movement?)

/** How up to date an account is. */
data class AccountState(
    val account: Account,
    /** The last known balance plus the movements after it. Null while no balance is known. */
    val balanceCents: Long?,
    /** The last day T has data for. */
    val until: LocalDate,
    /** Older than [STALE_DAYS]: what you spent since is not in the figures. */
    val stale: Boolean,
    /** Balance minus the bills that this account still has to pay this month, when that is below zero. */
    val shortCents: Long?,
)

data class MonthView(
    val month: YearMonth,
    /** Flexible spending, refunds taken off. Positive. */
    val spentCents: Long,
    val limitCents: Long?,
    /**
     * What you can still spend this month: the lowest of what is left of the limit and what is left in the accounts after
     * the unpaid bills and what you keep. Only the limit counts when a balance is missing or old, and for a month that is
     * over. Null without a limit. Negative when you are over it.
     */
    val leftCents: Long?,
    /** The accounts, not the limit, decide [leftCents]. */
    val leftByCash: Boolean,
    val byCategory: List<Pair<Category, Long>>,
    val fixedCents: Long,
    /** What [fixedCents] is made of. */
    val fixedByCategory: List<Pair<Category, Long>>,
    val incomeCents: Long,
    val investedCents: Long,
    val dues: List<Due>,
    val accounts: List<AccountState>,
    val entries: List<Entry>,
    /** Not paid yet and due in the next [SOON_DAYS], also after the end of the month. The overdue ones first. Only for the current month. */
    val soon: List<Due>,
    /** The IDs of the [entries] that pay a bill. */
    val paying: Set<String> = emptySet(),
) {
    /** Where [entry] is counted. Something else that pays a bill, such as a payment you called Health, is a bill here. */
    fun categoryOf(entry: Entry): Category = if (entry.category.group == Group.FLEXIBLE && entry.movement.id in paying) Category.BILLS else entry.category

    /** Flexible spending and bills together. Positive. */
    val allSpentCents: Long get() = spentCents + fixedCents

    fun spent(category: Category): Long = (byCategory + fixedByCategory).filter { it.first == category }.sumOf { it.second }
}

/** The months before one, to compare it with. */
data class Recent(
    /** At most six, oldest first. */
    val months: List<MonthView>,
    /** From when each account is in them. */
    val starts: Map<Account, LocalDate>,
)

data class Holding(
    val isin: String,
    val name: String,
    val shares: BigDecimal,
    /** What the shares you still have cost, fees included, first in first out. */
    val costCents: Long,
)

data class Portfolio(
    val holdings: List<Holding>,
    /** Interest and dividends received this year, after tax. */
    val returnsThisYearCents: Long,
    /** More shares were sold than T saw bought: older movements are missing, so the figures are not right. */
    val incomplete: Boolean,
    /** Units came in without a price and without a purchase, so what they really cost is not known. */
    val free: Boolean = false,
    val splits: List<Split> = emptyList(),
)

/** A price in euro cents per share, possibly a fraction of a cent. */
data class Price(val isin: String, val cents: BigDecimal, val date: LocalDate)

const val STALE_DAYS = 10L
const val SOON_DAYS = 14L
