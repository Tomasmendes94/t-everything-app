package io.github.tomasmendes94.everything.feature.money.bank

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Line
import io.github.tomasmendes94.everything.feature.money.domain.Source
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

// Everything here is made up.
class BankDataTest {
    private fun day(text: String) = LocalDate.parse(text)

    private val now = Instant.parse("2027-03-10T12:00:00Z")
    private val today = day("2027-03-10")
    private val saved = Saved("s-1", day("2027-06-01"), listOf(BankAccount("a1", "Current")))

    @Test
    fun whatIsSavedCanBeReadAgain() {
        val full = saved.copy(lastSync = now, lastTry = now, problem = "No connection.")
        assertEquals(full, Saved.read(full.fields()))
        assertEquals(saved, Saved.read(saved.fields()))
        assertNull(Saved.read(null))
        assertNull(Saved.read(emptyMap<String, Any>()))
    }

    @Test
    fun theStateSaysWhenPermissionIsNeededAgain() {
        assertEquals(BankState.NotConnected, bankState(null, today))
        val problem = saved.copy(problem = "No connection.")
        assertEquals(BankState.Connected(day("2027-06-01"), null, "No connection."), bankState(problem, day("2027-06-01")))
        assertEquals(BankState.Connected(day("2027-06-01"), null, PERMISSION_AGAIN), bankState(problem, day("2027-06-02")))
    }

    @Test
    fun itFetchesByItselfAtMostEveryEightHours() {
        assertTrue(saved.due(now, today))
        assertFalse(saved.copy(lastTry = now.minusSeconds(8 * 3600 - 1)).due(now, today))
        assertTrue(saved.copy(lastTry = now.minusSeconds(8 * 3600)).due(now, today))
        assertFalse(saved.due(now, day("2027-06-02")))
    }

    @Test
    fun itFetchesEverythingUntilSomethingArrivedAndThenFromTenDaysBefore() {
        assertNull(saved.copy(lastTry = now).from())
        // Half past midnight in Lisbon in summer is the next day there.
        assertEquals(day("2027-06-01"), saved.copy(lastSync = Instant.parse("2027-06-10T23:30:00Z")).from())
    }

    @Test
    fun readsTheAnswers() {
        val session = session(JSONObject("""{"session":"s-1","until":"2027-06-01","accounts":[{"uid":"a1","name":"Current"}]}"""))
        assertEquals(saved, session)
        val answer = fetched(
            JSONObject(
                """{"movements":[{"date":"2027-03-01","cents":-110,"text":"CAFE","id":"R1"},{"date":"2027-03-02","cents":185000,"text":""}],
                "balance":{"date":"2027-03-09","cents":12345},"to":"2027-03-10"}""",
            ),
        )
        assertEquals(
            Fetched(
                listOf(Line(day("2027-03-01"), -110, "CAFE", "R1"), Line(day("2027-03-02"), 185_000, "")),
                Balance(Account.CAIXA, day("2027-03-09"), 12_345),
                today,
            ),
            answer,
        )
        assertNull(fetched(JSONObject("""{"movements":[],"balance":null,"to":"2027-03-10"}""")).balance)
    }

    @Test
    fun twoAccountsAreOneStatement() {
        val coffee = Line(day("2027-02-01"), -110, "CAFE", "R1")
        val one = Fetched(listOf(coffee, coffee.copy(bankId = "R2")), Balance(Account.CAIXA, day("2027-03-09"), 100), today)
        val two = Fetched(listOf(coffee), Balance(Account.CAIXA, today, -30), today)
        val statement = statement(listOf(one, two), day("2027-03-01"))
        assertEquals(Account.CAIXA, statement.account)
        assertEquals(Source.BANK, statement.source)
        assertEquals(day("2027-02-01"), statement.from)
        assertEquals(today, statement.to)
        assertEquals(listOf(null, "R2", null), statement.lines.map { it.bankId })
        assertEquals(Balance(Account.CAIXA, today, 70), statement.balance)
        assertNull(statement(listOf(one, two.copy(balance = null)), null).balance)
    }

    @Test
    fun aBankCanGiveOnlyTheBalance() {
        val one = balance(Account.TRADE_REPUBLIC, JSONObject("""{"balance":{"date":"2027-03-10","cents":81240}}"""))
        assertEquals(Balance(Account.TRADE_REPUBLIC, today, 81_240), one)
        assertNull(balance(Account.TRADE_REPUBLIC, JSONObject("""{"balance":null}""")))
        assertEquals(Balance(Account.TRADE_REPUBLIC, today, 81_340), total(listOf(one!!, Balance(Account.TRADE_REPUBLIC, day("2027-03-09"), 100))))
    }

    @Test
    fun anEmptyFetchStillCoversWhatWasAskedFor() {
        val none = Fetched(emptyList(), null, today)
        assertEquals(day("2027-03-01"), statement(listOf(none), day("2027-03-01")).from)
        assertEquals(today, statement(listOf(none), null).from)
    }

    @Test
    fun saysHowManyWereAdded() {
        assertEquals("Connected. 1 movement added.", connected(1))
        assertEquals("Connected. 214 movements added.", connected(214))
        assertEquals("Connected. T has the balance now.", connected(null))
    }

    @Test
    fun balancesOfDifferentDaysAreBroughtToTheLastOne() {
        val one = Fetched(listOf(Line(day("2027-03-09"), -500, "a"), Line(today, -10_000, "b")), Balance(Account.CAIXA, day("2027-03-09"), 100_000), today)
        val two = Fetched(emptyList(), Balance(Account.CAIXA, today, 25_000), today)
        assertEquals(Balance(Account.CAIXA, today, 115_000), statement(listOf(one, two), null).balance)
    }
}
