package io.github.tomasmendes94.everything.feature.money.domain

import java.time.LocalDate
import java.time.YearMonth

/** What the tests make up. T without the cloud. */
internal class Ledger {
    var stored = emptyMap<String, Stored>()
    var data = emptyMap<Account, AccountData>()
    val movements get() = stored.values.map { it.movement }

    fun add(statement: Statement): Merged {
        val merged = merge(statement, stored.values.toList())
        stored = stored - merged.delete.map { it.id }.toSet() + merged.save.associateBy { it.movement.id }
        data = data + (statement.account to AccountData(statement.account, statement.to, statement.knownBalance()))
        return merged
    }

    fun choose(text: String, category: Category) {
        stored = stored.mapValues { (_, one) -> if (one.movement.text == text) one.copy(movement = one.movement.copy(chosen = category)) else one }
    }

    fun month(today: LocalDate, budget: Budget = Budget(), bills: List<Bill> = emptyList(), month: YearMonth = YearMonth.from(today)) =
        monthView(month, today, movements, budget, bills, { null }, data.values.toList())
}

internal fun day(day: Int, month: Int = 8): LocalDate = LocalDate.of(2026, month, day)

internal fun statement(source: Source, from: LocalDate, to: LocalDate, vararg lines: Line, account: Account = Account.CAIXA, balance: Long? = null) =
    Statement(account, source, from, to, lines.toList(), balance?.let { Balance(account, to, it) })

private var made = 0

internal fun caixa(date: LocalDate, cents: Long, text: String) =
    Movement("c${made++}", Account.CAIXA, date, cents, text, Source.FILE)

internal fun trade(date: LocalDate, cents: Long, text: String = "", hint: Category? = null, trade: Trade? = null) =
    Movement("t${made++}", Account.TRADE_REPUBLIC, date, cents, text, Source.FILE, hint, trade = trade)
