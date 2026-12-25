package io.github.tomasmendes94.everything.feature.money.domain

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** What identifies a merchant across payments: "CONTINENTE" for "COMPRA 1234 CONTINENTE ODIVELAS". */
fun merchantKey(text: String): String = keys.getOrPut(text) { merchantWords(text).joinToString(" ") { it.plain } }

/** The history asks for the same few thousand texts again for every month and bill. */
private val keys = ConcurrentHashMap<String, String>()

/** The readable form of [merchantKey]: "Continente". */
internal fun merchantName(text: String): String = merchantWords(text).withIndex().joinToString(" ") { (index, word) ->
    when {
        // Whose phone it is, T does not know.
        word.isPhone() -> "MB WAY ${word.raw}"
        index > 0 && word.plain in PARTICLES -> word.raw.lowercase(PORTUGUESE)
        // A short first one is mostly initials, such as EDP. A mix of cases was chosen by somebody.
        index == 0 && word.raw.length <= 3 || word.raw.any { it.isLowerCase() } -> word.raw
        else -> word.raw.lowercase(PORTUGUESE).replaceFirstChar { it.uppercase(PORTUGUESE) }
    }
}

/** Upper case, without accents and signs, with one space between words. */
internal fun plain(text: String): String = words(text).joinToString(" ") { it.plain }

private class Word(val raw: String) {
    val plain = Normalizer.normalize(raw, Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == '&' }.uppercase(Locale.ROOT)
}

private fun words(text: String) = WORD.findAll(text).map { Word(it.value) }.filter { it.plain.isNotEmpty() }.toList()

private fun merchantWords(text: String): List<Word> {
    // What follows a star is the shop for "PAYPAL *SHOP", but a number of the order for "AMZN MKTP PT*2K4AB1".
    val star = text.indexOf('*')
    val order = star > 0 && text.drop(star + 1).trim().substringBefore(' ').any { it.isDigit() }
    val all = words(if (order) text.take(star) else text)

    var words = all.filterNot { it.isNumber() }.ifEmpty { all }
    if (words.firstOrNull()?.plain in CASH_MACHINE) return words.take(1)
    val transfer = isTransfer(text)
    // Of an MB WAY transfer Caixa only gives the phone number, partly hidden. Without it everybody would be the same.
    words = words.dropWhile { it.plain in PHRASES }.ifEmpty { all.filter { transfer && it.isPhone() }.ifEmpty { words } }
    if (transfer) return words // Maia is also a surname
    // A town at the end says where, not who. "Café Porto" keeps it, or all cafés would be the same.
    while (words.size > 1 && words.last().plain in ENDINGS && !(words.size == 2 && words[0].plain in KINDS)) words = words.dropLast(1)
    return words
}

/** A card, a date, a reference. "H3" is a restaurant. */
private fun Word.isNumber() = plain.all { it.isDigit() } || plain.count { it.isDigit() } >= 2

/** False for the [key] of a line such as "TRANSFERENCIA", which does not say from whom. */
internal fun saysWho(key: String): Boolean = key.split(' ').any { it !in PHRASES }

private fun Word.isPhone() = PHONE.matches(plain)

/** Money sent to or received from somebody, as Caixa writes it. */
internal fun isTransfer(text: String): Boolean = plain(text).let { it.substringBefore(' ') in TRANSFERS || it.startsWith("MB WAY") }

/** Bought with a card, paid as a bill or taken from a machine, as Caixa writes it. */
internal fun isPurchase(text: String): Boolean = plain(text).substringBefore(' ') in PURCHASES

/** Collected by who has to be paid, as Caixa writes it. */
internal fun isDirectDebit(text: String): Boolean = plain(text).let { it.substringBefore(' ') in setOf("DD", "COBRANCA") || it.startsWith("DEBITO DIRE") }

internal fun isRefund(text: String): Boolean = plain(text).substringBefore(' ') in REFUNDS

private val PORTUGUESE: Locale = Locale.forLanguageTag("pt-PT")
private val WORD = Regex("[\\p{L}\\p{M}\\p{N}&'’]+")

private val PHONE = Regex("9[0-9X]{8}")

private fun set(words: String) = words.split(' ').toSet()

private val CASH_MACHINE = set("LEVANTAMENTO LEVANTAMENTOS")
private val TRANSFERS = set("TRF TRANSF TRANSFERENCIA TFI MBWAY")
private val PURCHASES = CASH_MACHINE + set("COMPRA COMPRAS PAGAMENTO PAGAMENTOS PAG DD DEBITO COBRANCA")
private val REFUNDS = set("DEVOLUCAO DEV ESTORNO REEMBOLSO")

/** How Caixa and payment services start a line. None of it says who was paid. */
private val PHRASES = TRANSFERS + PURCHASES + REFUNDS + set(
    "C DEB CRED CARTAO ELETRONICA ELECTRONICA ONLINE SERV SERVICO SERVICOS DIRETO DIRECTO IMED IMEDIATA SEPA P2P MB WAY DE PARA P REC " +
        "RECEBIDA ENVIADA BXVAL PAYPAL SUMUP SQ ZETTLE",
)
private val ENDINGS = set(
    "LISBOA PORTO ODIVELAS AMADORA LOURES SINTRA ALMADA CASCAIS OEIRAS BRAGA COIMBRA AVEIRO FARO SETUBAL LEIRIA EVORA GAIA MATOSINHOS MAIA " +
        "SEIXAL BARREIRO MONTIJO GUIMARAES VISEU SANTAREM FUNCHAL PORTIMAO ALBUFEIRA PT PRT PORTUGAL LDA SA UNIPESSOAL COM",
)
private val KINDS = set("CAFE RESTAURANTE PASTELARIA PADARIA FARMACIA HOTEL BAR TAXI TALHO MERCADO SUPERMERCADO CLINICA HOSPITAL CINEMA")
private val PARTICLES = set("DE DA DO DAS DOS E")
