package io.github.tomasmendes94.everything.feature.codes

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeDeskTest {
    private var now = 1_000_000L
    private val asked = mutableListOf<PaymentQuestion>()
    private val sent = mutableListOf<CodeAnswer>()

    /** The questions that still have somebody waiting. */
    private val open = mutableSetOf("a", "b")
    private val desk = CodeDesk({ now }, { asked += it }) { answer -> (answer.id in open).also { if (it) sent += answer } }

    private suspend fun arrives(text: String, at: Long = now) = desk.arrived(CodeMessage.from("INFO", text, at)!!)
    private val given get() = sent.map { it.id to it.code }

    @Test
    fun `a code that came before the question is given once`() = runTest {
        arrives("Your Shop code: 1111")
        now += 10_000
        desk.ask("a", "Shop")
        desk.ask("b", "Shop")
        assertEquals(listOf(CodeAnswer("a", "1111", "INFO", named = true, ageSeconds = 10)), sent)
    }

    @Test
    fun `a code that comes after the question is given at once`() = runTest {
        desk.ask("a", "Shop")
        now += 5_000
        arrives("Your code: 1111")
        assertEquals(listOf(CodeAnswer("a", "1111", "INFO", named = false, ageSeconds = 0)), sent)
    }

    @Test
    fun `an old code does not end the question`() = runTest {
        arrives("Your Shop code: 1111")
        now += 100_000
        desk.ask("a", "Shop")
        arrives("Your Shop code: 2222")
        assertEquals(listOf("a" to "1111", "a" to "2222"), given)
    }

    @Test
    fun `of several codes, the new one of the service comes first`() = runTest {
        arrives("Your Shop code: 1111", at = now - 200_000)
        arrives("Your Shop code: 2222")
        arrives("Your Other code: 3333")
        desk.ask("a", "Shop")
        assertEquals(listOf("a" to "2222"), given)
    }

    @Test
    fun `two agents each get the code of their own service`() = runTest {
        desk.ask("a", "Shop")
        desk.ask("b", "Bakery")
        arrives("Your Shop code: 1111")
        arrives("Your Bakery code: 2222")
        assertEquals(listOf("a" to "1111", "b" to "2222"), given)
    }

    @Test
    fun `when an agent has gone, its code goes to the one that still waits, or stays`() = runTest {
        desk.ask("a", "Shop")
        desk.ask("b", "Shop")
        open -= "b"
        arrives("Your Shop code: 1111")
        assertEquals(listOf("a" to "1111"), given)
        open -= "a"
        arrives("Your Shop code: 2222")
        assertEquals(1, sent.size)
        open += "c"
        desk.ask("c", "Shop")
        assertEquals("c" to "2222", given.last())
    }

    @Test
    fun `the same code twice is one code, and a payment stays here`() = runTest {
        desk.ask("a", "Shop")
        arrives("Your Shop code: 1111")
        arrives("Shop: Your Shop code: 1111")
        arrives("Code 2222 to pay in Shop")
        assertEquals(listOf("a" to "1111", "a" to null), given)
    }

    @Test
    fun `a code for a payment is given to the agent that asked, once you approve`() = runTest {
        desk.ask("a", "Shop", "Claude")
        desk.ask("b", "Shop", "Other")
        arrives("Code 2222 to pay in Shop", at = now)
        assertEquals(listOf("b" to null), given)
        assertEquals("Code 2222 to pay in Shop", asked.single().message.text)
        assertEquals(Given.SENT, desk.approve(asked.single()))
        assertEquals("b" to "2222", given.last())
        assertEquals(true, sent.last().approved)
        assertEquals(Given.TOO_LATE, desk.approve(asked.single()))
        assertEquals(2, sent.size)
    }

    @Test
    fun `approved after the agent stopped waiting, it gets the code when it asks again, and another agent does not`() = runTest {
        desk.ask("a", "Shop", "Claude")
        arrives("Code 2222 to pay in Shop")
        now += 30_000
        assertEquals(Given.LATER, desk.approve(asked.single()))
        open += listOf("c", "d")
        desk.ask("c", "Shop", "Other")
        assertEquals("c" to null, given.last())
        desk.ask("d", "Shop", "Claude")
        assertEquals("d" to "2222", given.last())
    }

    @Test
    fun `a refused code is never given, and an old one cannot be approved`() = runTest {
        desk.ask("a", "Shop", "Claude")
        arrives("Code 2222 to pay in Shop")
        desk.refuse(asked.single())
        assertEquals(Given.TOO_LATE, desk.approve(asked.single()))
        desk.ask("b", "Shop", "Claude")
        assertEquals(listOf<Pair<String, String?>>("a" to null), given)
        arrives("Code 3333 to pay in Shop")
        now += CodeDesk.KEPT_MILLIS + 1
        assertEquals(Given.TOO_LATE, desk.approve(asked.last()))
    }

    @Test
    fun `nothing is kept for long, or after it is switched off`() = runTest {
        arrives("Your Shop code: 1111")
        now += CodeDesk.KEPT_MILLIS + 1
        arrives("Your Shop code: 2222", at = now - CodeDesk.KEPT_MILLIS - 1)
        desk.ask("a", "Shop")
        now += 26_000
        arrives("Your Shop code: 3333")
        desk.clear()
        desk.ask("b", "Shop")
        assertEquals(emptyList<CodeAnswer>(), sent)
    }
}
