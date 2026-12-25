package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Account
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
import io.github.tomasmendes94.everything.feature.money.domain.Trade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SyncedTest {
    private val day = LocalDate.of(2026, 8, 5)

    @Test fun `what is saved is read back the same`() {
        val movement = Movement("a", Account.CAIXA, day, -110, "CAFE", Source.FILE)
        val trade = Trade("IE00TEST0010", "World", "0.2232140000".toBigDecimal())
        listOf(
            Stored(movement),
            Stored(movement.copy(chosen = Category.TRAVEL), SeenAs("b", day.minusDays(1), "Cafe")),
            Stored(movement.copy(account = Account.TRADE_REPUBLIC, hint = Category.INVESTMENT, trade = trade)),
        ).forEach { assertEquals(it, storedFrom("a", it.fields())) }

        val bill = Bill("r", "Rent", 60000, Account.CAIXA, day, Every.MONTH, merchantKey = "X")
        assertEquals(bill, billFrom("r", bill.fields()))
        val settings = MoneySettings.from(mapOf(BUDGET to Budget(70000, 5000).fields(), RULES to mapOf("x" to "HEALTH", "y" to "GONE")))
        assertEquals(MoneySettings(Budget(70000, 5000), mapOf("x" to Category.HEALTH)), settings)
        assertEquals(MoneySettings(Budget(), emptyMap()), MoneySettings.from(emptyMap()))
        val no = Dismissed(ruleId("SPOTIFY"), Every.MONTH, 999, day)
        val other = no.copy(cents = 499)
        val saved = MoneySettings.from(mapOf(DISMISSED to mapOf(no.id to no.fields(), other.id to other.fields(), "z" to mapOf("shop" to "x"))))
        assertEquals("two of one shop, and one that is not complete", listOf(no, other), saved.dismissed)
        assertEquals("dismissed on both devices", no.id, no.copy(date = day.plusMonths(1)).id)
        assertNotEquals("another one of the same amount", no.id, no.copy(date = day.plusDays(9)).id)
        val balance = KnownBalance(Balance(Account.CAIXA, day, 100), -5)
        assertEquals(balance, accountDataFrom("CAIXA", balance.fields())?.balance)
        assertNull(accountDataFrom("CAIXA", mapOf(UNTIL to "2026-08-05"))?.balance)
    }

    @Test fun `the rest of a deleted movement is nothing`() = assertNull(storedFrom("a", mapOf(CHOSEN to "HEALTH")))

    @Test fun `investments apart`() {
        val movement = Movement("a", Account.TRADE_REPUBLIC, day, 5, "x", Source.FILE)
        assertEquals(MOVEMENTS, movement.collection)
        assertEquals(MOVEMENTS, movement.copy(chosen = Category.INVESTMENT).collection)
        assertEquals(INVESTMENTS, movement.copy(hint = Category.RETURNS).collection)
    }
}
