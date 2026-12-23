package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MessageLinksTest {

    @Test fun `spaces become percent-20 and plus is escaped`() {
        assertEquals("Hi%20Ana%2B1%21", MessageLinks.encode("Hi Ana+1!"))
    }

    @Test fun `non-ASCII text and emoji are UTF-8 encoded`() {
        assertEquals("Parab%C3%A9ns%20%F0%9F%8E%89", MessageLinks.encode("Parabéns 🎉"))
    }

    @Test fun `whatsapp url`() {
        assertEquals(
            "https://wa.me/351912345678?text=Happy%20birthday%21",
            MessageLinks.whatsAppUrl("351912345678", "Happy birthday!"),
        )
    }
}
