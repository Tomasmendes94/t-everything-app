package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.net.URLEncoder

object MessageLinks {
    /** Opens the WhatsApp chat with [normalizedNumber] and the message pre-filled. */
    fun whatsAppUrl(normalizedNumber: String, text: String): String =
        "https://wa.me/$normalizedNumber?text=${encode(text)}"

    /** Percent-encodes text for a URL query; spaces become %20 (not "+", which wa.me shows literally). */
    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
