package io.github.tomasmendes94.everything.feature.money.domain

import io.github.tomasmendes94.everything.core.watch.WatchBill
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import io.github.tomasmendes94.everything.feature.money.data.export
import io.github.tomasmendes94.everything.feature.money.data.readExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthTest {
    private fun bill(name: String, cents: Long, anchor: LocalDate, account: Account = Account.CAIXA, category: Category = Category.BILLS, key: String? = null) =
        Bill(name, name, cents, account, anchor, Every.MONTH, category, key)

    private fun month(
        today: LocalDate, vararg movements: Movement, limit: Long? = 70000, keep: Long = 0, bills: List<Bill> = emptyList(),
        balances: Map<Account, Long?> = emptyMap(), month: YearMonth = YearMonth.from(today), until: LocalDate = today, balanceOf: LocalDate = today,
    ) = monthView(
        month, today, movements.toList(), Budget(limit, keep), bills, { null },
        balances.map { (account, cents) -> AccountData(account, until, cents?.let { KnownBalance(Balance(account, balanceOf, it), null) }) },
    )

    private fun states(view: MonthView) = view.dues.map { it.date to it.state }

    @Test fun `a transfer and an investment are not spending`() {
        val ledger = Ledger()
        ledger.add(statement(Source.FILE, day(1), day(9), Line(day(5), -50000, "TRF P/ CLIENTE FICTICIO")))
        ledger.add(
            statement(
                Source.FILE, day(1), day(9),
                Line(day(5), 50000, "Incoming transfer from CLIENTE FICTICIO", "a"),
                Line(day(6), -15000, "World ETF", "b", Category.INVESTMENT, Trade("IE00TEST0010", "World ETF", "1.5".toBigDecimal())),
                Line(day(7), -1200, "Tasca", "c", Category.EATING_OUT),
                account = Account.TRADE_REPUBLIC,
            ),
        )
        val view = ledger.month(day(9))
        assertEquals(1200L, view.spentCents)
        assertEquals(listOf(Category.EATING_OUT to 1200L), view.byCategory)
        assertEquals(15000L, view.investedCents)
        assertEquals(0L, view.incomeCents)
        assertEquals(0L, view.fixedCents)
        assertEquals("newest first", listOf(day(7), day(6), day(5), day(5)), view.entries.map { it.movement.date })
    }

    @Test fun `the watch gets what is left and the bills, and no balance`() {
        val view = month(
            day(9), caixa(day(5), -1200, "TASCA"), bills = listOf(bill("Water", 2736, day(12)), bill("Rent", 65000, day(7))),
            balances = mapOf(Account.CAIXA to 123456L), until = day(8),
        )
        assertEquals(
            WatchMoney(
                YearMonth.of(2026, 8), view.leftCents, view.leftByCash, 70000, day(8), old = false,
                bills = listOf(WatchBill("Rent", 65000, day(7), overdue = true), WatchBill("Water", 2736, day(12), overdue = false)),
            ),
            view.forWatch(),
        )
        assertFalse("123456" in view.forWatch().toBytes().decodeToString())
    }

    @Test fun `both files, read once and twice`() {
        val ledger = Ledger()
        fun import() = listOf("caixa.csv", "trade-republic.csv").forEach { ledger.add(readExport(export(it))) }
        import()
        val view = ledger.month(day(12), Budget(70000))
        // 58.71 and two coffees of 1.10 at Caixa, a lunch of 12.00 and something new of 2.50 at Trade Republic.
        assertEquals(5871L + 220 + 1200 + 250, view.spentCents)
        assertEquals("water", 2736L, view.fixedCents)
        assertEquals("salary, dividend after tax", 123456L + 216, view.incomeCents)
        assertEquals(15000L, view.investedCents)
        assertEquals(164629L, view.accounts.single { it.account == Account.CAIXA }.balanceCents)
        import()
        assertEquals(view, ledger.month(day(12), Budget(70000)))
    }

    @Test fun `a refund lowers spending`() {
        val view = month(day(20), caixa(day(5), -5000, "COMPRA WORTEN"), caixa(day(9), 2000, "DEVOLUCAO WORTEN"))
        assertEquals(3000L, view.spentCents)
        assertEquals(0L, view.incomeCents)
        assertEquals(67000L, view.leftCents)
        val next = month(day(2, 9), caixa(day(30), -5000, "COMPRA LOJA").copy(chosen = Category.HEALTH), caixa(day(2, 9), 2000, "LOJA"))
        assertEquals("bought in the month before", -2000L, next.spentCents)
    }

    /** "Worked check" in the research: 1,000 € booked with 50 € on hold, 300 € of bills, a savings plan of 150 €, 100 € kept apart. */
    @Test fun `the lowest of the limit and the accounts`() {
        val bills = listOf(
            bill("Rent", 30000, day(28)),
            bill("Plan", 15000, day(23), Account.TRADE_REPUBLIC, Category.INVESTMENT),
        )
        fun view(balance: Long, vararg movements: Movement) = month(
            day(20), caixa(day(5), -20000, "COMPRA LOJA"), *movements, bills = bills, keep = 10000,
            balances = mapOf(Account.CAIXA to balance - 20000, Account.TRADE_REPUBLIC to 20000),
        )
        // T gets no holds, so the 50 € only counts once it is booked: both figures go down by it then.
        val hold = caixa(day(19), -5000, "COMPRA LOJA")
        val before = view(95000, hold)
        assertEquals(40000L, before.leftCents)
        assertTrue(before.leftByCash)
        val plan = trade(day(20), -14999, "World ETF", Category.INVESTMENT, Trade("IE00TEST0010", "World ETF", "1".toBigDecimal()))
        val after = view(80000, hold, plan)
        assertEquals("the plan was carried out", 40000L, after.leftCents)
        assertEquals(25000L, after.spentCents)

        val rich = month(day(20), caixa(day(5), -25000, "COMPRA LOJA"), bills = bills, balances = mapOf(Account.CAIXA to 900000))
        assertEquals(45000L, rich.leftCents)
        assertFalse(rich.leftByCash)
    }

    @Test fun `a bill from before the balance and after the last movement is in the balance already`() {
        fun left(due: Int, until: Int) = month(
            day(20), bills = listOf(bill("Film", 1000, day(due), Account.TRADE_REPUBLIC)), until = day(until), balances = mapOf(Account.TRADE_REPUBLIC to 9000),
        ).leftCents
        assertEquals("T cannot see it", 9000L, left(due = 15, until = 12))
        assertEquals("T sees that it was not paid", 8000L, left(due = 15, until = 18))
        assertEquals("today it can still come", 8000L, left(due = 20, until = 12))
        assertEquals("still to come", 8000L, left(due = 25, until = 12))
    }

    @Test fun `only the limit counts when the accounts are not known`() {
        val poor = mapOf<Account, Long?>(Account.CAIXA to 1000)
        assertEquals(1000L, month(day(20), balances = poor).leftCents)
        assertEquals("old", 70000L, month(day(20), balances = poor, until = day(9), balanceOf = day(9)).leftCents)
        assertEquals("only the movements are old", 1000L, month(day(20), balances = poor, until = day(9)).leftCents)
        assertTrue(month(day(20), balances = poor, until = day(9)).accounts.single().stale)
        assertFalse(month(day(20), balances = poor, until = day(10)).accounts.single().stale)
        assertEquals("one is missing", 70000L, month(day(20), balances = poor + (Account.TRADE_REPUBLIC to null)).leftCents)
        assertEquals("a month that is over", 70000L, month(day(20), balances = poor, month = YearMonth.of(2026, 7)).leftCents)
        assertNull(month(day(20), balances = poor, limit = null).leftCents)
        assertEquals(-5000L, month(day(20), caixa(day(5), -75000, "COMPRA LOJA")).leftCents)
    }

    @Test fun `an account that cannot pay its bills`() {
        val bills = listOf(bill("Rent", 60000, day(28)))
        val view = month(day(20), bills = bills, balances = mapOf(Account.CAIXA to 50000, Account.TRADE_REPUBLIC to 90000))
        assertEquals(listOf(-10000L, null), view.accounts.map { it.shortCents })
    }

    @Test fun `a paid bill does not reserve, and is fixed also when T does not know what it is`() {
        val rent = listOf(bill("Rent", 60000, day(1)))
        val payment = caixa(day(3), -60000, "TRF P/ SENHORIO")
        val view = month(day(20), payment, bills = rent, balances = mapOf(Account.CAIXA to 10000))
        assertEquals(listOf(day(1) to DueState.PAID), states(view))
        assertEquals(payment, view.dues.single().paidBy)
        assertEquals(0L, view.spentCents)
        assertEquals(60000L, view.fixedCents)
        assertEquals(10000L, view.leftCents)
        assertEquals(Category.BILLS to false, view.entries.single().run { category to unsure })
    }

    @Test fun `amounts vary, and other purchases at the same shop are no bill`() {
        val bills = listOf(bill("Energy", 6000, day(10), key = "EDP COMERCIAL"), bill("Prime", 499, day(10), key = "AMAZON"))
        val view = month(day(20), caixa(day(12), -8350, "DD EDP COMERCIAL 77"), caixa(day(12), -4500, "COMPRA AMAZON"), bills = bills)
        assertEquals(listOf(DueState.PAID, DueState.DUE), view.dues.map { it.state })
        assertEquals(8350L, view.fixedCents)
        assertEquals(4500L, view.spentCents)
        assertEquals("groceries of the same amount", DueState.DUE, month(day(20), caixa(day(12), -6000, "COMPRA CONTINENTE"), bills = listOf(bill("Gym", 6000, day(10)))).dues.single().state)
    }

    @Test fun `a payment pays one bill`() {
        val bills = listOf(bill("One", 1000, day(5)), bill("Two", 1000, day(6)))
        val one = month(day(20), caixa(day(6), -1000, "DD QUALQUER"), bills = bills)
        assertEquals(listOf(day(5) to DueState.DUE, day(6) to DueState.PAID), states(one))
        val both = month(day(20), caixa(day(6), -1000, "DD QUALQUER"), caixa(day(6), -1000, "DD OUTRA"), bills = bills)
        assertEquals(2, both.dues.mapNotNull { it.paidBy?.id }.toSet().size)
    }

    @Test fun `around the end of a month`() {
        val bills = listOf(bill("Rent", 60000, day(31, 7)))
        val late = caixa(day(2, 9), -60000, "TRF P/ SENHORIO")
        val august = month(day(20, 9), late, bills = bills, month = YearMonth.of(2026, 8))
        assertEquals(listOf(day(31) to DueState.PAID), states(august))
        assertEquals("it left in September", 0L, august.fixedCents)
        val september = month(day(5, 9), late, bills = bills)
        assertEquals(listOf(day(30, 9) to DueState.DUE), states(september))
        assertEquals(60000L, september.fixedCents)

        val waiting = month(day(2, 9), bills = bills, balances = mapOf(Account.CAIXA to 100000))
        assertEquals("both still have to be paid", listOf(day(31) to DueState.OVERDUE, day(30, 9) to DueState.DUE), states(waiting))
        assertEquals(-20000L, waiting.leftCents)

        val early = month(day(1, 9), caixa(day(29), -60000, "TRF P/ SENHORIO"), bills = listOf(bill("Rent", 60000, day(1))))
        assertEquals(listOf(day(1, 9) to DueState.PAID), states(early))
    }

    @Test fun `late only when T has data after it`() {
        val bills = listOf(bill("Rent", 60000, day(5)))
        assertEquals(DueState.OVERDUE, month(day(9), bills = bills, balances = mapOf(Account.CAIXA to 1)).dues.single().state)
        assertEquals(DueState.DUE, month(day(9), bills = bills, balances = mapOf(Account.CAIXA to 1), until = day(5)).dues.single().state)
    }

    @Test fun `a month before the bill was made`() {
        val bills = listOf(bill("Rent", 60000, day(5)))
        val july = YearMonth.of(2026, 7)
        assertEquals(emptyList<Due>(), month(day(9), bills = bills, month = july).dues)
        assertEquals(listOf(DueState.PAID), month(day(9), caixa(day(5, 7), -60000, "TRF P/ SENHORIO"), bills = bills, month = july).dues.map { it.state })
    }

    @Test fun `every month, every 3 months and every year`() {
        val last = LocalDate.of(2026, 1, 31)
        fun dates(every: Every, from: LocalDate, to: LocalDate) = occurrences(bill("x", 1, last).copy(every = every), from, to).map { it.date.toString() }
        assertEquals(listOf("2026-02-28", "2026-03-31", "2026-04-30"), dates(Every.MONTH, day(1, 2), day(30, 4)))
        assertEquals(listOf("2025-10-31", "2026-01-31", "2026-04-30"), dates(Every.QUARTER, LocalDate.of(2025, 10, 1), day(30, 6)))
        assertEquals(listOf("2025-01-31", "2026-01-31"), dates(Every.YEAR, LocalDate.of(2024, 2, 1), day(30, 6)))
    }

    @Test fun `a savings plan paid out of a transfer is not invested twice`() {
        val plan = listOf(bill("Trade Republic", 15000, day(5), category = Category.INVESTMENT))
        val view = month(
            day(9), caixa(day(5), -15000, "TRF TRADE REPUBLIC"), trade(day(5), 15000, "Incoming"), bills = plan,
        )
        assertEquals(DueState.PAID, view.dues.single().state)
        assertEquals(0L, view.investedCents + view.spentCents + view.fixedCents + view.incomeCents)
    }

    @Test fun `another purchase with the name of a bill in it`() {
        val nos = listOf(bill("NOS", 3999, day(10)))
        assertEquals(DueState.PAID, month(day(20), caixa(day(9), -4120, "DD NOS COMUNICACOES"), bills = nos).dues.single().state)
        val cinema = caixa(day(8), -2500, "COMPRA CINEMAS NOS").copy(chosen = Category.LEISURE)
        month(day(9), cinema, bills = nos).run {
            assertEquals(DueState.DUE, dues.single().state)
            assertEquals(2500L, spentCents)
        }
        val prime = listOf(bill("Prime", 499, day(10), key = "AMAZON"))
        val cable = caixa(day(8), -699, "COMPRA AMAZON")
        assertEquals(DueState.PAID, month(day(9), cable, bills = prime).dues.single().state)
        assertEquals(DueState.DUE, month(day(9), cable.copy(chosen = Category.SHOPPING), bills = prime).dues.single().state)
        val made = cable.copy(cents = -499, chosen = Category.SHOPPING)
        assertEquals("the payment that the bill was made from", DueState.PAID, month(day(9), made, bills = prime).dues.single().state)
    }

    @Test fun `due soon, also after the end of the month`() {
        val bills = listOf(
            bill("Rent", 60000, day(1)), bill("Gym", 3000, day(28)), bill("Late", 1000, day(15)), bill("Water", 2000, day(12)),
            bill("Phone", 1500, day(8)), bill("Far", 900, day(10)),
        )
        val paid = listOf(
            caixa(day(1), -60000, "TRF P/ SENHORIO"), caixa(day(12), -2000, "DD AGUA"), caixa(day(8), -1500, "DD PHONE"), caixa(day(10), -900, "DD FAR"),
        )
        val view = month(day(25), *paid.toTypedArray(), bills = bills, balances = mapOf(Account.CAIXA to 100000))
        assertEquals(
            listOf("Late" to day(15), "Gym" to day(28), "Rent" to day(1, 9), "Phone" to day(8, 9)),
            view.soon.map { it.bill.name to it.date },
        )
        assertEquals("the list of this month", bills.size, view.dues.size)
        assertEquals("only what this month still has to pay counts", 70000L.coerceAtMost(100000L - 4000), view.leftCents)
        assertEquals(emptyList<Due>(), month(day(25), bills = bills, month = YearMonth.of(2026, 7)).soon)

        // Paid before the month begins: once, for September.
        val early = month(day(30), *paid.toTypedArray(), caixa(day(29), -60000, "TRF P/ SENHORIO"), bills = bills.take(1))
        assertEquals(emptyList<Due>(), early.soon)
        assertEquals(listOf(day(1) to DueState.PAID), states(early))
        assertEquals(day(1, 10), nextDue(bills[0], early, day(30)).date)

        val september = month(day(2, 9), bills = listOf(bill("Rent", 60000, day(31))), balances = mapOf(Account.CAIXA to 1))
        assertEquals("overdue since August, once", listOf(day(31) to DueState.OVERDUE), september.soon.map { it.date to it.state })
    }

    @Test fun `what is due next`() {
        val yearly = bill("Car", 20000, day(3, 5)).copy(every = Every.YEAR)
        val monthly = bill("Gym", 3000, day(28))
        val new = bill("New", 100, day(15, 11))
        val view = month(day(5), bills = listOf(yearly, monthly, new))
        assertEquals(listOf(LocalDate.of(2027, 5, 3), day(28), day(15, 11)), listOf(yearly, monthly, new).map { nextDue(it, view, day(5)).date })
    }
}
