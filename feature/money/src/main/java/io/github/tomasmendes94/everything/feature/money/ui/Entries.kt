package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.Group
import io.github.tomasmendes94.everything.feature.money.domain.SPENDING
import io.github.tomasmendes94.everything.feature.money.domain.Suggestion
import io.github.tomasmendes94.everything.feature.money.domain.isInvestment
import io.github.tomasmendes94.everything.feature.money.domain.merchantKey
import java.util.UUID
import kotlin.math.abs

/** An amount as you type it: "6.000", "45,67" or "-45.67". Without [cents] it finds every amount with those euros. */
internal class AmountSearch private constructor(private val out: Boolean?, private val euros: Long, private val cents: Long?) {
    fun finds(amount: Long): Boolean =
        abs(amount) / 100 == euros && (cents == null || abs(amount) % 100 == cents) && (out == null || amount != 0L && out == amount < 0)

    companion object {
        /** A dot before exactly three digits separates thousands. Any other dot, and a comma, comes before the cents. */
        private val AMOUNT = Regex("""([+\-−])?\s*(\d+(?:\.\d{3})*)(?:[.,](\d{0,2}))?\s*€?""")

        /** Null when [search] is not an amount. */
        fun read(search: String): AmountSearch? {
            val (sign, euros, cents) = AMOUNT.matchEntire(search.trim())?.destructured ?: return null
            return AmountSearch(
                out = if (sign.isEmpty()) null else sign != "+",
                euros = euros.replace(".", "").toLongOrNull() ?: return null,
                cents = cents.takeIf { it.isNotEmpty() }?.padEnd(2, '0')?.toLong(),
            )
        }
    }
}

internal class Choice(val entry: Entry, val category: Category, val always: Boolean) {
    private val key = merchantKey(entry.movement.text)

    fun preview(other: Entry): Entry {
        val same = entry.movement.id == other.movement.id
        val covered = always && key.isNotEmpty() && other.movement.chosen == null &&
            other.category != Category.TRANSFER && other.canRemember() &&
            merchantKey(other.movement.text) == key
        return if (same || covered) other.copy(category = category, unsure = false) else other
    }
}

internal fun Entry.matches(search: String, filter: Category?): Boolean =
    (filter == null || category == filter) && (
        AmountSearch.read(search)?.finds(movement.cents) == true ||
        merchant.contains(search, ignoreCase = true) || movement.text.contains(search, ignoreCase = true) ||
            movement.account.title.contains(search, ignoreCase = true) || category.title.contains(search, ignoreCase = true)
        )

private val purchase = Regex("""\b(compra[s]?|card payment|purchase)\b""", RegexOption.IGNORE_CASE)

/** There is a page with everything that was spent there. */
internal fun Entry.hasShop(): Boolean = category.group in SPENDING && !movement.isInvestment && merchantKey(movement.text).isNotEmpty()

internal fun Entry.canRemember(): Boolean =
    merchant.isNotBlank() && movement.trade == null && movement.hint != Category.INVESTMENT && movement.hint != Category.RETURNS

internal fun Entry.forMerchant(): Boolean =
    canRemember() && movement.cents < 0 && category.group in listOf(Group.FLEXIBLE, Group.FIXED) &&
        category != Category.CASH && (movement.hint == Category.OTHER || !unsure || purchase.containsMatchIn(movement.text))

/** With an ID that is the same on both devices, so that confirming it on both gives one bill. */
internal fun Suggestion.toBill() = latest.toBill().copy(id = id, every = every)

internal fun Entry.toBill() = Bill(
    id = UUID.randomUUID().toString(),
    name = merchant.ifBlank { movement.text },
    cents = -movement.cents,
    account = movement.account,
    anchor = movement.date,
    every = Every.MONTH,
    category = category.takeIf { it.group == Group.FIXED || it == Category.INVESTMENT } ?: Category.BILLS,
    merchantKey = merchantKey(movement.text).ifBlank { null },
)
