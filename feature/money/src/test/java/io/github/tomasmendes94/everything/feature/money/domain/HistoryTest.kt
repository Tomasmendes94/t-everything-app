package io.github.tomasmendes94.everything.feature.money.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class HistoryTest {
    private val today = day(20)
    private val august = YearMonth.of(2026, 8)

    private fun history(vararg movements: Movement, bills: List<Bill> = emptyList(), rule: (String) -> Category? = { null }) =
        history(today, movements.toList(), Budget(70000), bills, rule, emptyList())

    /** One purchase at a supermarket on the 5th of each month, the last one in July. */
    private fun groceries(vararg cents: Long) = cents.reversed().mapIndexed { index, it -> caixa(day(5, 7).minusMonths(index.toLong()), -it, "COMPRA CONTINENTE") }

    private fun usualOf(movements: List<Movement>, month: YearMonth = august) = 
        recent(month, today, movements, Budget(), emptyList()) { null }.let { usual(monthView(month, today, movements, Budget(), emptyList(), { null }, emptyList()), it.months, it.starts, today) }

    @Test fun `every month from the first movement until now, also the empty ones`() {
        assertEquals(emptyList<MonthView>(), history())
        val months = history(caixa(day(30, 5), -1000, "COMPRA LIDL"), caixa(day(2), -500, "COMPRA LIDL"))
        assertEquals((5..8).map { YearMonth.of(2026, it) }, months.map { it.month })
        assertEquals(listOf(1000L, 0L, 0L, 500L), months.map { it.allSpentCents })
    }

    @Test fun `the figures of a month are the ones of the Month tab`() {
        val rent = Bill("r", "Rent", 60000, Account.CAIXA, day(31, 5), Every.MONTH)
        val movements = listOf(
            caixa(day(2, 7), -60000, "TRF P/ SENHORIO"), caixa(day(30, 7), -5000, "COMPRA WORTEN"), caixa(day(3), 2000, "DEVOLUCAO WORTEN"),
            caixa(day(31, 7), -30000, "TRF P/ EU"), trade(day(2), 30000, "Incoming transfer"),
        )
        val rule = { key: String -> Category.HEALTH.takeIf { key == "WORTEN" } }
        val all = history(*movements.toTypedArray(), bills = listOf(rent), rule = rule)
        all.forEach { assertEquals(monthView(it.month, today, movements, Budget(70000), listOf(rent), rule, emptyList()), it) }
        assertEquals("the same without the rest of the history", all.dropLast(1), recent(august, today, movements, Budget(70000), listOf(rent), rule).months)
        assertEquals(listOf(5000L, -2000L), all.map { it.spent(Category.HEALTH) })
    }

    @Test fun `bills by category add up to all bills`() {
        val gym = Bill("g", "Gym", 3000, Account.CAIXA, day(3), Every.MONTH, merchantKey = "GINASIO EXEMPLO")
        val month = history(
            caixa(day(3), -3000, "DD GINASIO EXEMPLO").copy(chosen = Category.HEALTH), caixa(day(4), -1099, "NETFLIX.COM"), caixa(day(5), -2000, "COMPRA FARMACIA"),
            bills = listOf(gym),
        ).single()
        assertEquals(listOf(Category.BILLS to 3000L, Category.SUBSCRIPTIONS to 1099L), month.fixedByCategory)
        assertEquals(4099L, month.fixedCents)
        assertEquals("what pays a bill is not in both", 2000L, month.spent(Category.HEALTH))
        assertEquals(6099L, month.allSpentCents)
        assertEquals(listOf(Category.BILLS, Category.SUBSCRIPTIONS, Category.HEALTH), month.entries.sortedBy { it.movement.date }.map(month::categoryOf))
    }

    @Test fun `usual is the median of six months`() {
        // Seven months, so the first of these six is complete.
        val movements = groceries(99900, 10000, 90000, 20000, 0, 30000, 40000).filter { it.cents != 0L }
        assertEquals("0, 100, 200, 300, 400, 900", 25000L, usualOf(movements)[Category.GROCERIES])
        assertEquals("nothing is usual there", 0L, usualOf(movements)[Category.TRAVEL])
        assertFalse("income is not spending", Category.INCOME in usualOf(movements))
    }

    @Test fun `usual needs three months that T has from their first day`() {
        assertEquals("April is not complete", 30000L, usualOf(groceries(10000, 20000, 30000, 40000))[Category.GROCERIES])
        assertEquals("only June and July", emptyMap<Category, Long>(), usualOf(groceries(10000, 20000, 30000)))
        val first = caixa(day(1, 5), -100, "COMPRA CAFE")
        assertEquals("May from its first day", 20000L, usualOf(groceries(10000, 20000, 30000) + first)[Category.GROCERIES])
        assertEquals(emptyMap<Category, Long>(), usualOf(emptyList()))
        assertEquals("this month is not over", 25000L, usualOf(groceries(5000, 20000, 25000, 30000) + caixa(day(5), -100, "COMPRA LIDL"), august.plusMonths(1))[Category.GROCERIES])
    }

    @Test fun `usual needs the months of every account that pays it`() {
        val card = groceries(1000, 1000, 1000, 1000).map { it.copy(id = "card " + it.id, account = Account.TRADE_REPUBLIC, hint = Category.GROCERIES) }
        val other = listOf(caixa(day(20, 7), -9000, "PRESTACAO"), caixa(day(3), -9000, "PRESTACAO"))
        assertEquals("the new account does not pay these", 1000L, usualOf(card + other)[Category.GROCERIES])
        assertFalse("bills of the new account", Category.BILLS in usualOf(card + other))
        assertFalse("now it does", Category.GROCERIES in usualOf(card + other + caixa(day(4), -500, "COMPRA LIDL")))
    }

    @Test fun `it reads far enough back to know that the first month is complete`() {
        val days = recentDays(august)
        assertEquals(LocalDate.of(2025, 12, 23)..LocalDate.of(2026, 8, 25), days)
        val movements = groceries(1, 1, 1, 1, 1, 1, 1, 1).filter { it.date in days }
        assertEquals((2..7).map { YearMonth.of(2026, it) }, recent(august, today, movements, Budget(), emptyList()) { null }.months.map { it.month })
    }

    @Test fun `a shop over the months`() {
        val entries = history(
            caixa(day(5, 6), -4000, "COMPRA 12 WORTEN ODIVELAS"), caixa(day(7, 7), -2001, "COMPRA WORTEN"), caixa(day(9, 7), 1000, "DEVOLUCAO WORTEN"),
            caixa(day(5), -100, "COMPRA LIDL"), caixa(day(6), 100000, "TFI SALARIO WORTEN"), caixa(day(7), -700, "TRF TRADE REPUBLIC"),
            trade(day(8), -9900, "Worten", Category.INVESTMENT, Trade("IE00TEST0010", "Worten", "1".toBigDecimal())),
        ).asReversed().flatMap { it.entries }
        val shops = shops(entries)
        assertEquals("not income, a transfer or a share", listOf("WORTEN", "LIDL"), shops.map { it.key })
        shops.first().run {
            assertEquals("Worten", name)
            assertEquals("the refund lowers it", 5001L, cents)
            assertEquals(2, payments)
            assertEquals(2500L, averageCents)
            assertEquals(listOf(day(9, 7), day(7, 7), day(5, 6)), this.entries.map { it.movement.date })
            assertEquals(listOf(4000L, 1001L, 0L), listOf(6, 7, 8).map { spentIn(YearMonth.of(2026, it)) })
        }
        val refund = shops(history(caixa(day(9), 1000, "DEVOLUCAO WORTEN")).single().entries).single()
        assertNull("only a refund", refund.averageCents)
    }

    @Test fun `what T does not know, by shop and most money first`() {
        val movements = arrayOf(
            caixa(day(1, 6), -3000, "COMPRA LOJA UM"), caixa(day(1, 7), -3000, "COMPRA LOJA UM"), caixa(day(2), -5000, "COMPRA LOJA DOIS"),
            caixa(day(3), 7000, "TRF DE ANA EXEMPLO"), caixa(day(4), -9000, "COMPRA LIDL"), caixa(day(5), 80000, "TRANSFERENCIA"),
        )
        fun unknownWith(rule: (String) -> Category?) = unknown(history(*movements, rule = rule).asReversed().flatMap { it.entries })
        val unknown = unknownWith { null }
        assertEquals("nobody is called Transferencia", listOf("ANA EXEMPLO", "LOJA UM", "LOJA DOIS"), unknown.map { it.key })
        assertEquals(listOf(7000L, -6000L, -5000L), unknown.map { it.cents })
        assertEquals(2, unknown[1].entries.size)
        assertEquals("one rule for both payments", listOf("ANA EXEMPLO", "LOJA DOIS"), unknownWith { if (it == "LOJA UM") Category.SHOPPING else null }.map { it.key })
        assertTrue(saysWho("912XXX345"))
    }

    @Test fun `the categories to choose from first are the ones you use most`() {
        val entries = history(
            caixa(day(1), -100, "COMPRA FARMACIA"), caixa(day(2), -100, "COMPRA FARMACIA"), caixa(day(3), -100, "NETFLIX.COM"), caixa(day(4), -100, "COMPRA LOJA UM"),
            caixa(day(5), 5000, "TRF DE ANA EXEMPLO"), caixa(day(6), -200, "TRF P/ RUI EXEMPLO"),
        ).single().entries
        val used = mostUsed(entries)
        assertEquals(listOf(Category.HEALTH, Category.SUBSCRIPTIONS, Category.GROCERIES, Category.EATING_OUT, Category.TRANSPORT), used.take(5))
        assertTrue(Category.OTHER !in used && Category.CASH !in used)
        val offered = unknown(entries).associate { it.key to likely(it, used) }
        assertEquals(used.take(5), offered["LOJA UM"])
        assertEquals("money that came in", listOf(Category.INCOME, Category.TRANSFER), offered["ANA EXEMPLO"]?.take(2))
        assertEquals("a person can be you", Category.TRANSFER, offered["RUI EXEMPLO"]?.last())
    }

    @Test fun `from when each account is in the figures`() =
        assertEquals(
            mapOf(Account.TRADE_REPUBLIC to day(3, 2), Account.CAIXA to day(1)),
            starts(listOf(caixa(day(5), -1, "a"), caixa(day(1), -1, "a"), trade(day(3, 2), 5))),
        )
}
