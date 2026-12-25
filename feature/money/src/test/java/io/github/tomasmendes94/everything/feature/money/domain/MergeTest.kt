package io.github.tomasmendes94.everything.feature.money.domain

import io.github.tomasmendes94.everything.feature.money.data.export
import io.github.tomasmendes94.everything.feature.money.data.readExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MergeTest {
    private val ledger = Ledger()
    private fun coffee(day: Int, id: String? = null, text: String = "COMPRA CAFE") = Line(day(day), -110, text, id)
    private fun file(from: Int, to: Int, vararg lines: Line) = statement(Source.FILE, day(from), day(to), *lines)
    private fun bank(from: Int, to: Int, vararg lines: Line) = statement(Source.BANK, day(from), day(to), *lines)

    @Test fun `the same file twice`() {
        listOf("caixa.csv", "caixa-debito-credito.csv", "trade-republic.csv").forEach { name ->
            val statement = readExport(export(name))
            assertEquals(statement.lines.size, ledger.add(statement).added)
            val before = ledger.stored
            val again = ledger.add(statement.copy(lines = statement.lines.reversed()))
            assertEquals(0, again.added)
            assertEquals(statement.lines.size, again.known)
            assertTrue("nothing to write", again.save.isEmpty() && again.delete.isEmpty())
            assertEquals(before, ledger.stored)
        }
    }

    @Test fun `the same file, read when T knows more kinds of shops`() {
        fun file(vararg hints: Category?) = statement(
            Source.FILE, day(1), day(9), *hints.mapIndexed { index, it -> Line(day(5), -100L - index, "LOJA $index", "$index", it) }.toTypedArray(), account = Account.TRADE_REPUBLIC,
        )
        ledger.add(file(Category.OTHER, Category.SHOPPING, Category.SHOPPING, null, Category.INVESTMENT, Category.OTHER))
        ledger.choose("LOJA 0", Category.TRAVEL)
        val better = file(Category.HEALTH, Category.OTHER, null, Category.HEALTH, Category.HEALTH, Category.INVESTMENT)
        val merged = ledger.add(better)
        assertEquals("known, not new", 0 to 6, merged.added to merged.known)
        assertEquals("not less than before, and nothing about investments", 2, merged.save.size)
        assertEquals(
            listOf(Category.HEALTH, Category.SHOPPING, Category.SHOPPING, Category.HEALTH, Category.INVESTMENT, Category.OTHER),
            ledger.movements.sortedByDescending { it.cents }.map { it.hint },
        )
        assertEquals("what you chose stays", Category.TRAVEL, ledger.movements.single { it.text == "LOJA 0" }.chosen)
        assertEquals("nothing to write", 0, ledger.add(better).run { save.size + delete.size })
    }

    @Test fun `a better hint for a line that was also joined is saved once`() {
        val line = Line(day(3), -5871, "Loja", "a", Category.OTHER)
        fun file(hint: Category) = statement(Source.FILE, day(1), day(9), line.copy(hint = hint), account = Account.TRADE_REPUBLIC)
        val bank = statement(Source.BANK, day(1), day(9), line.copy(text = "LOJA PT", bankId = "b", hint = null), account = Account.TRADE_REPUBLIC)
        val mixed = Ledger().apply { add(file(Category.OTHER)) }.stored + Ledger().apply { add(bank) }.stored
        val merged = Ledger().apply { stored = mixed }.add(file(Category.HEALTH))
        val saved = merged.save.single()
        assertEquals(Category.HEALTH, saved.movement.hint)
        assertEquals("LOJA PT", saved.bank?.text)
    }

    @Test fun `overlapping files, in any order`() {
        val lines = arrayOf(coffee(1), coffee(5), coffee(5), coffee(6), Line(day(6), -500, "X"), coffee(9))
        val early = file(1, 6, *lines.take(5).toTypedArray())
        val late = file(5, 9, *lines.drop(1).toTypedArray())
        val whole = Ledger().apply { add(file(1, 9, *lines)) }
        listOf(listOf(early, late, early), listOf(late, early, late)).forEach { order ->
            val one = Ledger()
            order.forEach(one::add)
            assertEquals(whole.stored, one.stored)
        }
    }

    @Test fun `a file from the middle of a day, and later the whole day`() {
        ledger.add(file(5, 5, coffee(5)))
        assertEquals(1, ledger.add(file(5, 5, coffee(5), coffee(5))).added)
        assertEquals(2, ledger.stored.size)
    }

    @Test fun `a line that is twice in a file with the same ID is one`() {
        assertEquals(1, ledger.add(file(5, 5, coffee(5, "a"), coffee(5, "a"))).added)
        assertEquals("two IDs are two", 1, ledger.add(file(5, 5, coffee(5, "a"), coffee(5, "b"))).added)
    }

    @Test fun `the bank first and then the file`() {
        ledger.add(bank(1, 9, coffee(5, "x", "Cafe Exemplo"), coffee(5, "y", "Cafe Exemplo"), Line(day(8), -5871, "Continente", "z")))
        ledger.choose("Continente", Category.HEALTH)
        val file = file(1, 9, coffee(5), coffee(5), Line(day(7), -5871, "COMPRA 1234 CONTINENTE"))
        val merged = ledger.add(file)
        assertEquals(0, merged.added)
        assertEquals(3, merged.known)
        assertEquals(3, ledger.stored.size)
        assertTrue(ledger.movements.all { it.source == Source.FILE })
        assertEquals("what you chose stays", Category.HEALTH, ledger.movements.single { it.cents == -5871L }.chosen)

        // And both again, also when the bank gives other IDs or none.
        assertEquals(0, ledger.add(bank(1, 9, coffee(5, "x", "Cafe Exemplo"), coffee(5, "y", "Cafe Exemplo"), Line(day(8), -5871, "Continente", "z"))).added)
        assertEquals(0, ledger.add(bank(1, 9, coffee(5, null, "Cafe Exemplo"), coffee(5, "other", "Cafe Exemplo"), Line(day(8), -5871, "Continente"))).added)
        assertEquals(0, ledger.add(file).added)
        assertEquals(3, ledger.stored.size)
    }

    @Test fun `the file first and then the bank`() {
        ledger.add(file(1, 10, coffee(5), coffee(9), coffee(10)))
        val bank = bank(1, 12, coffee(5, "a", "Cafe"), coffee(9, "b", "Cafe"), coffee(10, "c", "Cafe"), coffee(11, "d", "Cafe"), coffee(12, "e", "Cafe"))
        assertEquals("every day a coffee", 2, ledger.add(bank).added)
        assertEquals(0, ledger.add(bank).added)
        // The bank is asked again from a day in the middle: the coffee of the 9th is not in it, but was seen before.
        assertEquals(1, ledger.add(bank(10, 13, coffee(10, "c", "Cafe"), coffee(11, "d", "Cafe"), coffee(12, "e", "Cafe"), coffee(13, "f", "Cafe"))).added)
        assertEquals(6, ledger.stored.size)
        assertEquals(1, ledger.add(file(10, 14, coffee(10), coffee(11), coffee(12), coffee(13), coffee(14))).added)
        assertEquals(7, ledger.stored.size)
    }

    @Test fun `one source ends where the other begins`() {
        ledger.add(file(1, 10, coffee(10)))
        assertEquals(1, ledger.add(bank(11, 12, coffee(11, "a"))).added)
    }

    @Test fun `on two days, or not the same`() {
        ledger.add(bank(1, 20, coffee(5, "a"), Line(day(6), -300, "x"), Line(day(1), 5, "y")))
        assertEquals("three days", 0, ledger.add(file(1, 20, coffee(8))).added)
        assertEquals("used only once", 1, ledger.add(file(1, 20, coffee(8), coffee(7))).added)
        assertEquals("four days", 1, ledger.add(file(1, 20, Line(day(10), -300, "x"))).added)
        assertEquals("another account", 1, ledger.add(statement(Source.FILE, day(1), day(20), Line(day(6), -300, "x"), account = Account.TRADE_REPUBLIC)).added)
    }

    @Test fun `of two shops with the same amount each keeps what you chose`() {
        ledger.add(bank(1, 9, Line(day(5), -500, "Loja Um"), Line(day(5), -500, "Loja Dois")))
        ledger.choose("Loja Um", Category.HEALTH)
        ledger.add(file(1, 9, Line(day(5), -500, "COMPRA LOJA DOIS"), Line(day(5), -500, "COMPRA LOJA UM")))
        assertEquals("COMPRA LOJA UM", ledger.movements.single { it.chosen != null }.text)
    }

    @Test fun `the same text from both sources`() {
        ledger.add(bank(1, 9, coffee(5)))
        ledger.choose("COMPRA CAFE", Category.HEALTH)
        val merged = ledger.add(file(1, 9, coffee(5)))
        assertEquals(0, merged.added)
        assertEquals(emptyList<Movement>(), merged.delete)
        assertEquals(Category.HEALTH, ledger.movements.single().chosen)
        assertEquals(Source.FILE, ledger.movements.single().source)
        assertEquals(0, ledger.add(bank(1, 9, coffee(5))).added)
    }

    @Test fun `any mix of overlapping files and answers of the bank gives what really happened`() {
        repeat(500) { seed ->
            val random = Random(seed)
            // Few amounts and shops, so that many are equal.
            val real = List(25) { Triple(1 + random.nextInt(20), -100L * (1 + random.nextInt(2)), "CAFE ${"AB"[random.nextInt(2)]}") }.sortedBy { it.first }
            val covered = HashSet<Int>()
            val one = Ledger()
            repeat(8) {
                val from = 1 + random.nextInt(20)
                val to = from + random.nextInt(21 - from)
                covered += from..to
                val source = Source.entries[random.nextInt(2)]
                val ids = random.nextBoolean()
                val lines = real.withIndex().filter { it.value.first in from..to }.map { (index, it) ->
                    if (source == Source.FILE) Line(day(it.first), it.second, "COMPRA ${it.third}") else Line(day(it.first), it.second, it.third, "id$index".takeIf { ids })
                }
                one.add(statement(source, day(from), day(to), *lines.shuffled(random).toTypedArray()))
            }
            assertEquals(
                "seed $seed",
                real.filter { it.first in covered }.groupingBy { day(it.first) to it.second }.eachCount(),
                one.movements.groupingBy { it.date to it.cents }.eachCount(),
            )
        }
    }

    @Test fun `the gap with the bank`() {
        fun known(day: Int, cents: Long, dayCents: Long? = 0) = KnownBalance(Balance(Account.CAIXA, day(day), cents), dayCents)
        val movements = listOf(caixa(day(1), -100, "a"), caixa(day(3), -200, "b"), caixa(day(3), -50, "c"), caixa(day(5), 1000, "d"), trade(day(4), 7))
        assertNull(gapCents(known(1, 5000, -100), known(5, 5750, 1000), movements))
        assertEquals("30 went out that T has not seen", -30L, gapCents(known(1, 5000, -100), known(5, 5720, 1000), movements))
        assertNull("the balance was read after b and before c", gapCents(known(3, 5000, -200), known(5, 5950, 1000), movements))
        assertNull("an older file", gapCents(known(5, 5750, 1000), known(1, 5000, -100), movements))
        assertNull("twice on a day", gapCents(known(3, 5000, -200), known(3, 4950, -250), movements))
        assertNull("typed that day", gapCents(known(3, 5000, null), known(3, 4000, -250), movements))
        assertEquals(5950L, known(3, 5000, -200).on(day(5), movements))
        assertEquals(6000L, known(3, 5000, null).on(day(5), movements))
        assertEquals(4950L, known(3, 5000, -200).on(day(4), movements))
    }

    @Test fun `what two devices saved apart becomes one again`() {
        fun file() = statement(Source.FILE, day(1), day(9), Line(day(3), -5871, "COMPRA CONTINENTE"))
        fun bank() = statement(Source.BANK, day(1), day(9), Line(day(3), -5871, "CONTINENTE LOJA", "R1"))
        val fromFile = Ledger().apply { add(file()) }.stored
        val fromBank = Ledger().apply { add(bank()); choose("CONTINENTE LOJA", Category.LEISURE) }.stored
        val both = Ledger().apply { add(bank()); add(file()) }.stored
        listOf(fromFile + fromBank, both + fromBank).forEach { mixed ->
            listOf(file(), bank()).forEach { next ->
                val ledger = Ledger().apply { stored = mixed }
                assertEquals(0, ledger.add(next).added)
                assertEquals(Source.FILE to Category.LEISURE, ledger.movements.single().run { source to chosen })
                assertEquals("R1's line is not new later", 0, ledger.add(bank()).run { added + save.size + delete.size })
            }
        }
    }

    @Test fun `a reference that the bank uses again does not replace the older movement`() {
        val ledger = Ledger()
        ledger.add(statement(Source.BANK, day(1), day(2), Line(day(1), -50000, "TRF RENDA", "20260001")))
        ledger.add(statement(Source.BANK, day(10), day(20), Line(day(19), -1200, "COMPRA CAFE", "20260001")))
        assertEquals(-51200L, ledger.movements.sumOf { it.cents })
    }
}
