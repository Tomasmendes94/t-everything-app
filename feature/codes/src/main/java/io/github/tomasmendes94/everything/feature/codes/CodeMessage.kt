package io.github.tomasmendes94.everything.feature.codes

import java.text.Normalizer

/** A message with a code in it. Only what is needed to answer an agent is kept, and only in memory. */
data class CodeMessage(
    val code: String,
    /** The number or name of who sent it, or the title of the notification. */
    val from: String,
    /** It also mentions money. Such a code can approve a payment, so an agent only gets it when you approve that. */
    val payment: Boolean,
    /** For a payment, so that you can see what you approve. Otherwise empty. */
    val text: String,
    /** The words in it and in the name of who sent it, to see which service it is from. */
    private val words: Set<String>,
    val at: Long,
) {
    /** Whether it names [service], such as "Trade Republic". A part of the name is enough, but not one that many services have. */
    fun names(service: String): Boolean {
        val asked = wordsOf(service)
        return asked.joinToString("") in words || asked.filterNot { it in COMMON }.any { part -> words.any { it == part || part.length >= 4 && part in it } }
    }

    companion object {
        /** Null when there is no code in it. [app]: the one that showed it, for a notification. */
        fun from(sender: String, text: String, at: Long, app: String = ""): CodeMessage? {
            val plain = plain(text)
            val code = codeIn(plain) ?: return null
            val payment = PAYMENT.containsMatchIn(plain) || PAYMENT.containsMatchIn(plain(sender))
            return CodeMessage(
                code = code,
                from = sender.ifBlank { app }.replace(Regex("\\p{Cntrl}+"), " ").trim().take(60),
                payment = payment,
                text = if (payment) text.trim() else "",
                words = wordsOf("$sender $app $text").toSet(),
                at = at,
            )
        }

        /** The code in a text without accents, or null. Of several numbers, the one closest to a word such as "code". */
        internal fun codeIn(text: String): String? {
            val hints = HINT.findAll(text).toList()
            if (hints.isEmpty()) return null
            return CANDIDATE.findAll(text)
                .filterNot { NOT_BEFORE.containsMatchIn(text.take(it.range.first)) || NOT_AFTER.containsMatchIn(text.drop(it.range.last + 1)) }
                .map { it to it.value.substringAfter("G-").replace(Regex("[ -]"), "") }
                .filter { (_, code) -> code.any(Char::isDigit) }
                .minByOrNull { (match, code) ->
                    val distance = hints.minOf { hint ->
                        if (hint.range.first > match.range.last) hint.range.first - match.range.last else match.range.first - hint.range.last
                    }
                    // Most codes have six digits. Letters are more often part of a reference.
                    distance - (if (code.length == 6) 15 else 0) + (if (code.any(Char::isLetter)) 15 else 0)
                }?.second
        }

        private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

        private fun wordsOf(text: String) = plain(text).lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

        /** In English, Portuguese and German. */
        private val HINT = Regex(
            "code|c[oó]digo|\\botp\\b|\\bpin\\b|\\bm?tan\\b|token|pass(word|code|e)|senha|palavra-passe|verif|one-time|autentica|kennwort",
            RegexOption.IGNORE_CASE,
        )

        /** `123456`, `123 456`, `G-123456`, `AB12CD`: not a part of a longer number, an amount or an address. */
        private val CANDIDATE = Regex("(?<![\\p{L}\\p{N}*+/=_-]|\\d[.,: ])(?:G-)?(?:\\d{4,8}|\\d{3}[ -]\\d{3}|(?=[A-Z]*\\d)[A-Z0-9]{5,8})(?![\\p{L}\\p{N}*/=_-]|[.,:]\\d| \\d)")

        /** Amounts, and the last digits of a card, an account or a phone. */
        private val NOT_BEFORE = Regex("([€$£]|\\b(eur|usd|gbp|ending( in| with)?|ends (in|with)|terminad[oa] em|final|endend auf)) ?$", RegexOption.IGNORE_CASE)
        private val NOT_AFTER = Regex("^ ?([€$£]|(eur|usd|gbp|euros?)\\b)", RegexOption.IGNORE_CASE)

        private val PAYMENT = Regex(
            "[€$£]|\\b(eur|usd|gbp|euros?|iban|mb ?way|multibanco)\\b" +
                "|\\b(pay|pays|paying|paid|payments?|payees?|purchases?|transfers?|transactions?|withdrawals?|beneficiary|direct debit)\\b" +
                "|\\b(pag(ar|amentos?|ou|ue)|compras?|transfer(ir|encias?)|transac+(ao|oes)|levantamentos?|beneficiari[oa]s?|debitos?)\\b" +
                "|\\w*(zahlung|uberweisung|transaktion|lastschrift)(en)?\\b|\\bbezahlen\\b",
            RegexOption.IGNORE_CASE,
        )

        /** Parts of names that say nothing about which service it is. */
        private val COMMON = setOf("account", "app", "bank", "banco", "code", "codigo", "conta", "email", "login", "mail", "online", "service", "sign", "the", "verification", "web")
    }
}
