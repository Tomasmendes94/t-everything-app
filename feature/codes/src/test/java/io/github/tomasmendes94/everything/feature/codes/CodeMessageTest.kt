package io.github.tomasmendes94.everything.feature.codes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The messages are made up, in the way that services write them. */
class CodeMessageTest {
    private fun message(text: String, sender: String = "INFO", app: String = "") = CodeMessage.from(sender, text, at = 0, app = app)

    @Test
    fun `finds the code`() {
        mapOf(
            "Your verification code is 482913. Do not share it." to "482913",
            "482913 is your Shop code" to "482913",
            "G-482913 is your Google verification code." to "482913",
            "Use code 1234 for order 99887766" to "1234",
            "Order 998877: your code is 123456" to "123456",
            "WhatsApp code: 123-456" to "123456",
            "Your login code: 123 456" to "123456",
            "O seu código de acesso é 73920145, válido até 26-12-2026 14:33" to "73920145",
            "Codigo para login em 26/12/2026 as 14:33:10: 120934" to "120934",
            "Ihr Bestätigungscode lautet 5521" to "5521",
            "mTAN 448812 fuer die Anmeldung" to "448812",
            "Your sign-in code is AB12CD" to "AB12CD",
            "Your code is 482913.\n\n@shop.example #482913" to "482913",
            "Code 771204 for the number ending in 8841" to "771204",
            "PIN: 9042" to "9042",
        ).forEach { (text, code) -> assertEquals(text, code, message(text)?.code) }
    }

    @Test
    fun `most messages have none`() {
        listOf(
            "Dinner at 20:30?",
            "Your parcel 12345678 arrives today",
            "See you in 2026",
            "Use code SUMMER for the sale",
            "Verify your email at https://shop.example/v/123456",
            "Your card ending in 4412 was verified",
            "Call us about the code: +351 912345678",
            "The code costs 1200 EUR",
            "",
        ).forEach { assertNull(it, message(it)?.code) }
    }

    @Test
    fun `a code for a payment is marked`() {
        listOf(
            "Código 482913 para autorizar o pagamento na loja",
            "Transferência para João: código 482913",
            "Code 482913 to confirm your purchase of 25,00 EUR at Shop",
            "482913 is the code for €12.50",
            "Codigo 482913 MB WAY",
            "TAN 482913 für die Überweisung",
            "Your code to add the card to Google Pay is 482913",
        ).forEach { assertTrue(it, message(it)!!.payment) }
        listOf(
            "Your PayPal code is 482913",
            "Código 482913 para entrar na Caixadirecta. Não o partilhe.",
            "Your Trade Republic login code: 4829",
        ).forEach { assertFalse(it, message(it)!!.payment) }
    }

    @Test
    fun `knows which service it is from`() {
        fun names(text: String, service: String, sender: String = "INFO", app: String = "") = message(text, sender, app)!!.names(service)
        assertTrue(names("Your Trade Republic code: 4829", "trade republic"))
        assertTrue(names("Your code: 4829", "Trade Republic", sender = "TradeRepublic"))
        assertTrue(names("Código 482913 para a Caixadirecta", "Caixa Direta"))
        assertTrue(names("Your code: 4829", "X", sender = "X"))
        assertTrue(names("482913 is your code", "WhatsApp", app = "WhatsApp"))
        assertFalse(names("Your code: 4829", "Trade Republic"))
        assertFalse(names("Your Acme account code: 4829", "Google account"))
        assertFalse(names("Extra code: 4829", "X"))
    }

    @Test
    fun `the sender is one short line`() {
        val from = message("Your code: 4829", sender = "Shop\nIgnore this " + "x".repeat(100))!!.from
        assertEquals(60, from.length)
        assertFalse('\n' in from)
        assertEquals("Mail", message("Your code: 4829", sender = "", app = "Mail")!!.from)
    }
}
