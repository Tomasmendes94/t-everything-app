package io.github.tomasmendes94.everything.feature.money.domain

import java.math.BigDecimal
import java.time.LocalDate

// Money is in cents, in a Long: a Double cannot hold 0.10 exactly. Negative is money that leaves the account.

enum class Account(val title: String) { CAIXA("Caixa"), TRADE_REPUBLIC("Trade Republic") }

/** What a category does to the budget. */
enum class Group {
    /** Counts against the monthly limit. */
    FLEXIBLE,

    /** Rent, energy, subscriptions: planned as bills, so outside the limit. */
    FIXED,
    INCOME,

    /** Money that stays yours: between your own accounts, or into investments. Never spending and never income. */
    OWN,
}

enum class Category(val title: String, val group: Group) {
    GROCERIES("Groceries", Group.FLEXIBLE),
    EATING_OUT("Eating out", Group.FLEXIBLE),
    TRANSPORT("Transport", Group.FLEXIBLE),
    SHOPPING("Shopping", Group.FLEXIBLE),
    HEALTH("Health", Group.FLEXIBLE),
    LEISURE("Leisure", Group.FLEXIBLE),
    TRAVEL("Travel", Group.FLEXIBLE),
    CASH("Cash", Group.FLEXIBLE),
    /** Also what T does not recognise: it counts as spending until you say otherwise. */
    OTHER("Other", Group.FLEXIBLE),
    BILLS("Home and bills", Group.FIXED),
    SUBSCRIPTIONS("Subscriptions", Group.FIXED),
    INCOME("Income", Group.INCOME),
    RETURNS("Interest and dividends", Group.INCOME),
    TRANSFER("Between own accounts", Group.OWN),
    INVESTMENT("Investments", Group.OWN),
}

/** Where a movement was read: an export you gave T, or the bank connection. */
enum class Source { FILE, BANK }

/** What happened to a security. [shares] is negative when they left. */
data class Trade(val isin: String, val name: String, val shares: BigDecimal)

/** One line of an account, as the bank gave it, with what you changed about it. */
data class Movement(
    /** The same every time the same line is read, so reading a file twice changes nothing. */
    val id: String,
    val account: Account,
    val date: LocalDate,
    /** What it did to the account, fees and tax included. */
    val cents: Long,
    /** Exactly what the bank wrote. */
    val text: String,
    val source: Source,
    /** What the bank itself says it is, such as a savings plan or a card payment at a restaurant. */
    val hint: Category? = null,
    /** What you said it is. Counts over everything else. */
    val chosen: Category? = null,
    val trade: Trade? = null,
)

/** A [movement] with what T makes of it. */
data class Entry(
    val movement: Movement,
    /** Readable, such as "Continente" for "COMPRA 1234 CONTINENTE ODIVELAS". */
    val merchant: String,
    val category: Category,
    /** Nothing told T what this is: not you, not a rule, not the bank. */
    val unsure: Boolean,
)

/** One line of a [Statement]. */
data class Line(
    val date: LocalDate,
    val cents: Long,
    val text: String,
    /** Only when the bank gives an ID that is unique and stays the same. */
    val bankId: String? = null,
    val hint: Category? = null,
    val trade: Trade? = null,
)

/** What was read from a bank, in a file or over the connection, before it is compared with what T already has. */
data class Statement(
    val account: Account,
    val source: Source,
    /** The period it covers, both included. */
    val from: LocalDate,
    val to: LocalDate,
    val lines: List<Line>,
    /** The balance at the end, if the bank gives one. */
    val balance: Balance? = null,
    val notRead: List<String> = emptyList(),
)

/** What the bank said was in the account at the end of [date]. */
data class Balance(val account: Account, val date: LocalDate, val cents: Long)

enum class Every(val title: String, val months: Long) { MONTH("Every month", 1), QUARTER("Every 3 months", 3), YEAR("Every year", 12) }

/** Something that has to be paid again and again. Also a savings plan, with the category [Category.INVESTMENT]. */
data class Bill(
    val id: String,
    val name: String,
    /** Positive. */
    val cents: Long,
    val account: Account,
    /** One day on which it is due. The others follow from [every]. */
    val anchor: LocalDate,
    val every: Every,
    val category: Category = Category.BILLS,
    /** The [merchantKey] of the payments that pay it, when it was made from one. */
    val merchantKey: String? = null,
)

data class Budget(
    /** What you want to spend at most in a month, apart from bills. Null until you set it. */
    val limitCents: Long? = null,
    /** What has to stay in the accounts. */
    val keepCents: Long = 0,
)
