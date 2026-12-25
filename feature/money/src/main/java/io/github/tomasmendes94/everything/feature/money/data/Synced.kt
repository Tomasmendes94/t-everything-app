package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.AccountData
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Budget
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Dismissed
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.KnownBalance
import io.github.tomasmendes94.everything.feature.money.domain.Movement
import io.github.tomasmendes94.everything.feature.money.domain.SeenAs
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Stored
import io.github.tomasmendes94.everything.feature.money.domain.Suggestion
import io.github.tomasmendes94.everything.feature.money.domain.Trade
import io.github.tomasmendes94.everything.feature.money.domain.isInvestment
import io.github.tomasmendes94.everything.feature.money.domain.shortHash
import java.time.LocalDate
import java.time.format.DateTimeParseException

// What is synced, and how it is written in Firestore:
//   modules/money                    the settings: "budget", "rules" with a category per merchant, and "dismissed" with what is not a bill
//   modules/money/movements/<id>     a line of an account
//   modules/money/investments/<id>   the same, for what touches investments: the portfolio needs all of those, a month only its own
//   modules/money/bills/<id>         what has to be paid again and again
//   modules/money/balances/<account> the last known balance, and until when T has data

internal const val MOVEMENTS = "movements"
internal const val INVESTMENTS = "investments"

internal val Movement.collection get() = if (isInvestment) INVESTMENTS else MOVEMENTS

/** Without what is not known, so that saving never removes what another device added. */
internal fun Stored.fields(): Fields = mapOf(
    "date" to movement.date.toString(),
    "account" to movement.account.name,
    "cents" to movement.cents,
    "text" to movement.text,
    "source" to movement.source.name,
    "hint" to movement.hint?.name,
    CHOSEN to movement.chosen?.name,
    "trade" to movement.trade?.let { mapOf("isin" to it.isin, "name" to it.name, "shares" to it.shares.toPlainString()) },
    "bank" to bank?.let { mapOf("id" to it.id, "date" to it.date.toString(), "text" to it.text) },
).filterValues { it != null }

internal const val CHOSEN = "chosen"

/** Null for what is not complete, such as the rest of one that the other device deleted. */
internal fun storedFrom(id: String, fields: Fields): Stored? {
    return Stored(
        Movement(
            id = id,
            account = fields["account"].entry<Account>() ?: return null,
            date = fields["date"].date() ?: return null,
            cents = fields["cents"].cents() ?: return null,
            text = fields["text"] as? String ?: return null,
            source = fields["source"].entry<Source>() ?: return null,
            hint = fields["hint"].entry<Category>(),
            chosen = fields[CHOSEN].entry<Category>(),
            trade = (fields["trade"] as? Map<*, *>)?.let { trade ->
                Trade(trade["isin"] as? String ?: return null, trade["name"] as? String ?: "", (trade["shares"] as? String)?.toBigDecimalOrNull() ?: return null)
            },
        ),
        (fields["bank"] as? Map<*, *>)?.let { bank ->
            SeenAs(bank["id"] as? String ?: return@let null, bank["date"].date() ?: return@let null, bank["text"] as? String ?: "")
        },
    )
}

internal fun Bill.fields(): Fields = mapOf(
    "name" to name,
    "cents" to cents,
    "account" to account.name,
    "anchor" to anchor.toString(),
    "every" to every.name,
    "category" to category.name,
    "merchantKey" to merchantKey,
)

internal fun billFrom(id: String, fields: Fields): Bill? {
    return Bill(
        id = id,
        name = fields["name"] as? String ?: return null,
        cents = fields["cents"].cents() ?: return null,
        account = fields["account"].entry<Account>() ?: return null,
        anchor = fields["anchor"].date() ?: return null,
        every = fields["every"].entry<Every>() ?: return null,
        category = fields["category"].entry<Category>() ?: Category.BILLS,
        merchantKey = fields["merchantKey"] as? String,
    )
}

internal fun KnownBalance.fields(): Fields = mapOf("date" to balance.date.toString(), "cents" to balance.cents, "dayCents" to dayCents)

internal const val UNTIL = "until"

internal fun accountDataFrom(id: String, fields: Fields): AccountData? {
    val account = id.entry<Account>() ?: return null
    val date = fields["date"].date()
    val cents = fields["cents"].cents()
    val balance = if (date != null && cents != null) KnownBalance(Balance(account, date, cents), fields["dayCents"].cents()) else null
    return AccountData(account, fields[UNTIL].date(), balance)
}

internal const val BUDGET = "budget"
internal const val RULES = "rules"

internal fun Budget.fields(): Fields = mapOf("limit" to limitCents, "keep" to keepCents)

internal const val DISMISSED = "dismissed"

internal fun Suggestion.dismissed() = Dismissed(ruleId(key), every, cents, latest.movement.date)

/** One field for each, so that two devices do not overwrite each other. The same one from both is one, two of one amount at a shop are two. */
internal val Dismissed.id: String get() = shortHash("$shop|$every|$cents|${date.dayOfMonth}")

internal fun Dismissed.fields(): Fields = mapOf("shop" to shop, "every" to every.name, "cents" to cents, "date" to date.toString())

private fun dismissedFrom(fields: Map<*, *>): Dismissed? {
    return Dismissed(
        shop = fields["shop"] as? String ?: return null,
        every = fields["every"].entry<Every>() ?: return null,
        cents = fields["cents"].cents() ?: return null,
        date = fields["date"].date() ?: return null,
    )
}

internal data class MoneySettings(val budget: Budget, /** By [ruleId]. */ val rules: Map<String, Category>, val dismissed: List<Dismissed> = emptyList()) {
    companion object {
        fun from(fields: Fields): MoneySettings {
            val budget = fields[BUDGET] as? Map<*, *>
            return MoneySettings(
                Budget(budget?.get("limit").cents(), budget?.get("keep").cents() ?: 0),
                (fields[RULES] as? Map<*, *>).orEmpty().entries.mapNotNull { (id, category) ->
                    (id as? String)?.let { name -> category.entry<Category>()?.let { name to it } }
                }.toMap(),
                (fields[DISMISSED] as? Map<*, *>).orEmpty().values.mapNotNull { (it as? Map<*, *>)?.let(::dismissedFrom) },
            )
        }
    }
}

/** A merchant can have a name that Firestore does not take for a field. */
internal fun ruleId(merchantKey: String) = shortHash(merchantKey)

/** Firestore returns every whole number as a Long. */
private fun Any?.cents(): Long? = (this as? Number)?.toLong()

private inline fun <reified T : Enum<T>> Any?.entry(): T? = enumValues<T>().firstOrNull { it.name == this }

private fun Any?.date(): LocalDate? = try {
    (this as? String)?.let(LocalDate::parse)
} catch (_: DateTimeParseException) {
    null
}
