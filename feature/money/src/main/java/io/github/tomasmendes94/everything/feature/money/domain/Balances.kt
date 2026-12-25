package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate

/** What T knows about an account besides its movements. */
internal data class AccountData(
    val account: Account,
    /** The last day that a statement covered. Null when only a balance was typed. */
    val until: LocalDate?,
    val balance: KnownBalance?,
)

/**
 * A balance is often read in the middle of a day. [dayCents] is what the movements of that day in the same statement
 * add up to, so that later ones of that day still count. Null for a balance at the end of the day.
 */
internal data class KnownBalance(val balance: Balance, val dayCents: Long?)

internal fun Statement.knownBalance(): KnownBalance? = balance?.let { balance ->
    KnownBalance(balance, lines.filter { it.date == balance.date }.sumOf { it.cents })
}

/** The balance on [today]: the known one and every movement of the account since. */
internal fun KnownBalance.on(today: LocalDate, movements: List<Movement>): Long =
    balance.cents + movements.filter { it.account == balance.account && it.date <= today }.sumOf { it.cents } - included(movements)

/** The sum of all [movements] that the balance includes. Only useful to compare. */
private fun KnownBalance.included(movements: List<Movement>): Long {
    val own = movements.filter { it.account == balance.account }
    return own.filter { it.date < balance.date }.sumOf { it.cents } + (dayCents ?: own.filter { it.date == balance.date }.sumOf { it.cents })
}

/**
 * How much more [new] is than [old] and the movements between them say. It can also be the older one of the two.
 * [movements] has to have everything between them. Null when they agree, or on one day at unknown times.
 */
internal fun gapCents(old: KnownBalance, new: KnownBalance, movements: List<Movement>): Long? {
    if (old.balance.date == new.balance.date && (old.dayCents == null || new.dayCents == null)) return null
    return (new.balance.cents - old.balance.cents - (new.included(movements) - old.included(movements))).takeIf { it != 0L }
}
