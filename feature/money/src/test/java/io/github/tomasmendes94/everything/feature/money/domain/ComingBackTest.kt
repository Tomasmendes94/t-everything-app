package io.github.tomasmendes94.everything.feature.money.domain

import io.github.tomasmendes94.everything.feature.money.data.dismissed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ComingBackTest {
    private val today = day(20)

    /** The last one on [last], and the others so many months before it. [cents] are oldest first; 0 is a skipped one. */
    private fun every(months: Long, last: LocalDate, text: String, vararg cents: Long) = cents.reversed().withIndex()
        .filter { it.value != 0L }.map { (index, amount) -> caixa(last.minusMonths(index * months), -amount, text) }

    private fun monthly(last: LocalDate, text: String, vararg cents: Long) = every(1, last, text, *cents)

    private fun find(
        movements: List<Movement>, bills: List<Bill> = emptyList(), dismissed: List<Dismissed> = emptyList(), now: LocalDate = today,
        until: Map<Account, LocalDate> = emptyMap(), rule: (String) -> Category? = { null },
    ): ComingBack {
        val months = history(now, movements, Budget(), bills, rule, emptyList())
        val all = comingBack(months.flatMap { it.entries }, bills, dismissed, until, now)
        val window = movements.filter { it.date in recentDays(java.time.YearMonth.from(now)) || java.time.YearMonth.from(it.date) == java.time.YearMonth.from(now) }
        val recent = recent(java.time.YearMonth.from(now), now, window, Budget(), bills, rule).months + months.takeLast(1)
        val tile = comingBack(recent.flatMap { it.entries }, bills, dismissed, until, now)
        assertEquals("the Month tab says the same as the screen", all.monthly, tile.monthly)
        return all
    }

    private fun found(movements: List<Movement>, rule: (String) -> Category? = { null }) = find(movements, rule = rule).suggestions.map { Triple(it.latest.merchant, it.every, it.cents) }

    private fun bill(name: String, cents: Long, anchor: LocalDate, key: String? = null, every: Every = Every.MONTH, category: Category = Category.BILLS) =
        Bill(name, name, cents, Account.CAIXA, anchor, every, category, key)

    @Test fun `a subscription`() {
        val one = find(monthly(day(5), "SPOTIFY.COM", 1099, 1099, 1099)).suggestions.single()
        assertEquals("SPOTIFY", one.key)
        assertEquals(Every.MONTH, one.every)
        assertEquals(1099L, one.cents)
        assertEquals(listOf(day(5), day(5, 7), day(5, 6)), one.entries.map { it.movement.date })
        assertTrue(one.steady)
        assertNull(one.change)
        assertEquals("two is chance", 0, found(monthly(day(5), "SPOTIFY.COM", 1099, 1099)).size)
    }

    @Test fun `what only the payments say needs more of them`() {
        assertEquals(0, found(monthly(day(5), "LOJA EXEMPLO", 2500, 2500, 2500)).size)
        assertEquals(1, found(monthly(day(5), "LOJA EXEMPLO", 2500, 2500, 2500, 2500)).size)
        assertEquals("not the same amount", 0, found(monthly(day(5), "LOJA EXEMPLO", 2500, 2510, 2500, 2490, 2500)).size)
        assertEquals("a direct debit says it", 1, found(monthly(day(5), "DD LOJA EXEMPLO", 2500, 2500, 2500)).size)
        assertEquals("your rule says it", 1, found(monthly(day(5), "LOJA EXEMPLO", 2500, 2500, 2500)) { Category.SUBSCRIPTIONS }.size)
        assertEquals("nobody is called Transferencia", 0, found(monthly(day(5), "TRANSFERENCIA", 2500, 2500, 2500, 2500, 2500)).size)
    }

    @Test fun `weekends and the length of months`() {
        val dates = listOf(LocalDate.of(2026, 1, 31), day(2, 3), day(31, 3), day(30, 4), day(1, 6), day(30, 6), day(31, 7))
        assertEquals(dates.size, find(dates.map { caixa(it, -1500, "DD GINASIO EXEMPLO") }, now = day(5)).suggestions.single().entries.size + 1) // January is too long ago
        assertEquals("every 5 weeks", 0, found((0..5L).map { caixa(day(15).minusDays(it * 35), -5000, "PRIO") }).size)
        assertEquals("every week", 0, found((0..25L).map { caixa(day(15).minusDays(it * 7), -999, "SPOTIFY.COM") }).size)
    }

    @Test fun `a skipped month`() {
        assertEquals(3, find(monthly(day(5), "SPOTIFY.COM", 999, 0, 999, 999)).suggestions.single().entries.size)
        assertEquals("too many", 0, found(monthly(day(5), "SPOTIFY.COM", 999, 0, 999, 0, 999)).size)
    }

    @Test fun `energy is another amount every time`() {
        val one = find(monthly(day(12), "DD EDP COMERCIAL 77", 6120, 4890, 7035, 5210)).suggestions.single()
        assertFalse(one.steady)
        assertEquals(5210L, one.cents)
        assertNull(one.change)
        assertEquals("restaurant", 0, found(monthly(day(12), "RESTAURANTE EXEMPLO", 1120, 1890, 1035, 1510, 1290, 1600)).size)
    }

    @Test fun `a shop where you buy often`() {
        val coffees = (0..150L).map { caixa(day(19).minusDays(it), -80, "PASTELARIA EXEMPLO") }
        assertEquals(0, found(coffees).size)
        val groceries = (0..60L).map { caixa(day(19).minusDays(it * 3), -(1500 + it * 37 % 4000), "MINIPRECO") }
        assertEquals(0, found(groceries).size)
        val online = (0..20L).map { caixa(day(19).minusDays(it * 9), -(1000 + it * 731 % 9000), "WOOK") }
        assertEquals("four can be chance there", 0, found(online + monthly(day(5), "WOOK", 649, 649, 649, 649)).size)
        assertEquals(listOf(649L), found(online + monthly(day(5), "WOOK", 649, 649, 649, 649, 649, 649)).map { it.third })
    }

    @Test fun `two subscriptions in one app store, and what you bought there once`() {
        val store = "APPLE.COM/BILL"
        val both = monthly(day(4), store, 299, 299, 299, 299) + monthly(day(6), store, 799, 799, 799, 799)
        assertEquals(listOf(299L, 799L), found(both).map { it.third })
        // The one of 7.99 still has to come this month.
        val once = both.filter { it.date != day(6) } + caixa(day(5), -599, store)
        assertEquals(listOf(299L, 799L), found(once).map { it.third })
        assertTrue("no price rise either", find(once).suggestions.all { it.change == null })
    }

    @Test fun `one that was charged twice`() {
        val twice = monthly(day(5), "SPOTIFY.COM", 999, 999, 999) + caixa(day(6, 7), -999, "SPOTIFY.COM")
        assertEquals(3, find(twice).suggestions.single().entries.size)
    }

    @Test fun `one that stopped`() {
        val old = monthly(day(5, 6), "SPOTIFY.COM", 999, 999, 999, 999)
        assertEquals("T has nothing after it", 1, find(old).suggestions.size)
        assertEquals(0, find(old + caixa(day(19), -100, "COMPRA ALDI")).suggestions.size)
        assertEquals("the bank had nothing new", 0, find(old, until = mapOf(Account.CAIXA to day(19))).suggestions.size)
        assertEquals("the other account says nothing", 1, find(old + trade(day(19), -100, "ALDI")).suggestions.size)
    }

    @Test fun `only what you spend`() {
        val transfer = monthly(day(5), "TRF TRADE REPUBLIC", 5000, 5000, 5000, 5000, 5000)
        val plan = (0..5L).map { trade(day(5).minusMonths(it), -5000, "World ETF", Category.INVESTMENT, Trade("IE00TEST0010", "World ETF", "1".toBigDecimal())) }
        val cash = monthly(day(5), "LEVANTAMENTO", 5000, 5000, 5000, 5000, 5000)
        val salary = (0..5L).map { caixa(day(5).minusMonths(it), 90000, "TFI SALARIO EXEMPLO") }
        val refunds = (0..5L).map { caixa(day(5).minusMonths(it), 999, "DEVOLUCAO SPOTIFY.COM") }
        listOf(transfer, plan, cash, salary, refunds).forEach { assertEquals(it.first().text, 0, found(it).size) }
        val me = monthly(day(5), "TRF P/ ANA EXEMPLO", 5000, 5000, 5000, 5000, 5000)
        assertEquals("somebody", 1, found(me).size)
        assertEquals("one of them turned out to be yours", 0, found(me.map { if (it.date == day(5)) it.copy(chosen = Category.TRANSFER) else it }).size)
    }

    @Test fun `every 3 months and every year`() {
        assertEquals(listOf(Triple("Epal", Every.QUARTER, 3120L)), found(every(3, day(9), "DD EPAL 12", 2890, 3350, 3010, 3120)))
        assertEquals("a subscription of a year", listOf(Every.YEAR), found(every(12, day(9, 5), "DROPBOX", 11999, 11999)).map { it.second })
        assertEquals("two are chance when nothing says what it is", 0, found(every(12, day(9, 5), "LOJA EXEMPLO", 11999, 11999)).size)
        assertEquals(1, found(every(12, day(9, 5), "LOJA EXEMPLO", 11999, 11999, 11999)).size)
        assertEquals("a monthly one is not also yearly", listOf(Every.MONTH), found(monthly(day(5), "SPOTIFY.COM", *LongArray(26) { 999 })).map { it.second })
        assertEquals("nor when it stopped", 0, found(monthly(day(5, 3), "SPOTIFY.COM", *LongArray(26) { 999 }) + caixa(day(19), -100, "COMPRA ALDI")).size)
    }

    @Test fun `a bill covers it`() {
        val music = monthly(day(5), "SPOTIFY.COM", 1099, 1099, 1099, 1099)
        assertEquals(0, find(music, listOf(bill("Music", 1099, day(5), "SPOTIFY"))).suggestions.size)
        assertEquals("typed", 0, find(music, listOf(bill("Spotify", 1099, day(1)))).suggestions.size)
        val landlord = monthly(day(3), "TRF P/ SENHORIO EXEMPLO", 60000, 60000, 60000, 60000, 60000)
        assertEquals("under another name", 0, find(landlord, listOf(bill("Rent", 60000, day(1)))).suggestions.size)
        assertEquals("another account", 0, find(music, listOf(bill("Music", 1099, day(5), "SPOTIFY").copy(account = Account.TRADE_REPUBLIC))).suggestions.size)
        assertEquals("every other amount", 0, find(monthly(day(12), "DD EDP COMERCIAL", 6120, 4890, 7035), listOf(bill("Energy", 6000, day(10), "EDP COMERCIAL"))).suggestions.size)
        assertEquals("another bill", 1, find(music, listOf(bill("Gym", 3000, day(5)))).suggestions.size)
        val store = monthly(day(4), "APPLE.COM/BILL", 499, 499, 499, 499) + monthly(day(6), "APPLE.COM/BILL", 799, 799, 799, 799)
        assertEquals("only one of the two", listOf(799L), find(store, listOf(bill("Cloud", 499, day(4), "APPLE COM BILL"))).suggestions.map { it.cents })
    }

    @Test fun `dismissed stays dismissed`() {
        val music = monthly(day(5), "SPOTIFY.COM", 999, 999, 999, 999)
        val no = find(music).suggestions.single().dismissed()
        assertFalse("no name in the cloud", "SPOTIFY" in no.toString())
        fun left(movements: List<Movement>, now: LocalDate = today) = find(movements, dismissed = listOf(no), now = now).suggestions.map { it.cents }
        assertEquals(emptyList<Long>(), left(music))
        assertEquals("older ones were imported", emptyList<Long>(), left(music + monthly(day(5, 4), "SPOTIFY.COM", 899, 899, 899)))
        val rise = music + monthly(day(5, 10), "SPOTIFY.COM", 1199, 1199)
        assertEquals("another price", emptyList<Long>(), left(rise, day(20, 10)))
        val long = music + monthly(LocalDate.of(2027, 8, 6), "SPOTIFY.COM", *LongArray(12) { 1199 })
        assertEquals("since long ago", emptyList<Long>(), left(long, LocalDate.of(2027, 8, 20)))
        assertEquals("another shop", 1, find(monthly(day(5), "DROPBOX", 999, 999, 999), dismissed = listOf(no)).suggestions.size)
    }

    @Test fun `dismissing one does not hide the other`() {
        val store = "APPLE.COM/BILL"
        val both = monthly(day(4), store, 499, 499, 499, 499) + monthly(day(4), store, 799, 799, 799, 799)
        val no = find(both).suggestions.first { it.cents == 499L }.dismissed()
        assertEquals(listOf(799L), find(both, dismissed = listOf(no)).suggestions.map { it.cents })
        val yes = bill("Cloud", 499, day(4), "APPLE COM BILL")
        assertEquals("also when the dismissed one is a bill now", listOf(799L), find(both, listOf(yes), listOf(no)).suggestions.map { it.cents })
        assertEquals(0, find(both, dismissed = listOf(no, no.copy(cents = 799))).suggestions.size)
    }

    @Test fun `a price rise`() {
        val rise = monthly(day(5), "SPOTIFY.COM", 999, 999, 999, 1199, 1199)
        val change = PriceChange(999, 1199, day(5, 7))
        assertEquals(change, find(rise).suggestions.single().change)
        fun changes(cents: Long, movements: List<Movement> = rise) = find(movements, listOf(bill("Music", cents, day(5, 6), "SPOTIFY"))).changes
        assertEquals(mapOf("Music" to change), changes(999))
        assertTrue(changes(999).getValue("Music").up)
        assertEquals("the bill has the new amount", emptyMap<String, PriceChange>(), changes(1199))
        assertEquals("this month for the first time", PriceChange(999, 1199, day(5)), changes(999, monthly(day(5), "SPOTIFY.COM", 999, 999, 1199))["Music"])
        assertFalse("lower", changes(999, monthly(day(5), "SPOTIFY.COM", 999, 999, 899)).getValue("Music").up)
        assertEquals("the bill was never right", PriceChange(null, 1199, day(5, 6)), changes(999, monthly(day(5), "SPOTIFY.COM", 1199, 1199, 1199))["Music"])
    }

    @Test fun `a rent that goes up a little, and was typed`() {
        val rent = monthly(day(3), "TRF P/ SENHORIO EXEMPLO", 60000, 60000, 60000, 60000, 61350)
        val back = find(rent, listOf(bill("Rent", 60000, day(1))))
        assertEquals(mapOf("Rent" to PriceChange(60000, 61350, day(3))), back.changes)
        assertEquals(0, back.suggestions.size)
        assertEquals(emptyMap<String, PriceChange>(), find(rent, listOf(bill("Rent", 61350, day(1)))).changes)
    }

    @Test fun `no price rise`() {
        fun changes(key: String, text: String, cents: Long, vararg paid: Long) = find(monthly(day(5), text, *paid), listOf(bill("x", cents, day(5), key))).changes.size
        assertEquals("exchange rate", 0, changes("SPOTIFY", "SPOTIFY.COM", 918, 918, 923, 918, 935))
        assertEquals("a few cents", 0, changes("SPOTIFY", "SPOTIFY.COM", 100, 100, 100, 100, 104))
        assertEquals("energy", 0, changes("EDP COMERCIAL", "DD EDP COMERCIAL", 6120, 6120, 4890, 7035, 8900))
        assertEquals("energy, a new bill", 0, changes("EDP COMERCIAL", "DD EDP COMERCIAL", 6090, 6090, 8500))
        val other = monthly(day(5, 7), "WOOK", 649, 649, 649) + caixa(day(6), -899, "WOOK") + caixa(day(9, 7), -3000, "WOOK")
        assertEquals("something else from the shop", 0, find(other, listOf(bill("Books", 649, day(5), "WOOK"))).changes.size)
    }

    @Test fun `a yearly bill that went up`() {
        val insurance = every(12, day(3), "DD SEGURADORA EXEMPLO", 20000, 23000)
        val bill = bill("Car", 20000, day(3).minusYears(1), "SEGURADORA EXEMPLO", Every.YEAR)
        assertEquals(mapOf("Car" to PriceChange(20000, 23000, day(3))), find(insurance, listOf(bill)).changes)
        assertEquals("the Month tab does not have the older payment", mapOf("Car" to PriceChange(20000, 23000, day(3))), find(insurance.take(1), listOf(bill)).changes)
    }

    @Test fun `one ID for the same suggestion`() {
        fun id(vararg cents: Long) = find(monthly(day(5), "SPOTIFY.COM", *cents)).suggestions.single().id
        assertEquals("made on another device, with less history", id(999, 999, 999), id(999, 999, 999, 999))
        assertNotEquals(id(999, 999, 999), id(998, 998, 998))
    }
}
