package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.Group
import io.github.tomasmendes94.everything.feature.money.domain.merchantKey
import java.util.UUID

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
        merchant.contains(search, ignoreCase = true) || movement.text.contains(search, ignoreCase = true) ||
            movement.account.title.contains(search, ignoreCase = true) || category.title.contains(search, ignoreCase = true)
        )

private val purchase = Regex("""\b(compra[s]?|card payment|purchase)\b""", RegexOption.IGNORE_CASE)

internal fun Entry.canRemember(): Boolean =
    merchant.isNotBlank() && movement.trade == null && movement.hint != Category.INVESTMENT && movement.hint != Category.RETURNS

internal fun Entry.forMerchant(): Boolean =
    canRemember() && movement.cents < 0 && category.group in listOf(Group.FLEXIBLE, Group.FIXED) &&
        category != Category.CASH && (movement.hint == Category.OTHER || !unsure || purchase.containsMatchIn(movement.text))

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
