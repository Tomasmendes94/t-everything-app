package io.github.tomasmendes94.everything.feature.birthdays.domain

/**
 * Turns whatever is stored in a contact into an international number: digits only, country code
 * first, no "+" (the form wa.me wants), e.g. "912 345 678" -> "351912345678".
 */
object PhoneNormalizer {
    private val EXTENSION = Regex("""(?i)(ext\.?|x|[,;#]).*$""")
    private val TRUNK_ZERO_AFTER_CC = Regex("""\(0\)""") // "+44 (0)20 …"

    fun countryDigits(countryCode: String): String = countryCode.filter(Char::isDigit)

    /** Returns null when the result can't be a valid E.164 number (8–15 digits). */
    fun normalize(raw: String, defaultCountryCode: String): String? {
        val cleaned = TRUNK_ZERO_AFTER_CC.replace(EXTENSION.replace(raw, ""), "").trim()
        val digits = cleaned.filter(Char::isDigit)
        if (digits.isEmpty()) return null
        val cc = countryDigits(defaultCountryCode)

        val international = when {
            cleaned.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            // Already carries the default country code, just without "+" (e.g. "351912345678").
            cc.isNotEmpty() && digits.startsWith(cc) && digits.length - cc.length >= 9 -> digits
            cc.isEmpty() -> return null
            // National number: drop a single trunk "0" (UK 07…, DE 0151…); PT numbers have none.
            else -> cc + digits.removePrefix("0")
        }
        return international.takeIf { it.length in 8..15 && !it.startsWith("0") }
    }

    fun display(normalized: String): String = "+$normalized"
}
