package io.github.tomasmendes94.everything.feature.money.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale

/** UTF-8, or the older encoding that Caixa also used. */
internal fun decode(bytes: ByteArray): String = try {
    StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    bytes.toString(StandardCharsets.ISO_8859_1)
}.removePrefix("\uFEFF")

internal class Row(val cells: List<String>, /** As it is in the file. */ val text: String)

/** Rows of a file with [separator] between the cells. A cell in quotes can hold the separator and line ends. */
internal fun rows(text: String, separator: Char): List<Row> {
    val rows = ArrayList<Row>()
    var cells = ArrayList<String>()
    var start = 0
    var at = 0
    while (at < text.length) {
        val quoteEnd = if (text[at] == '"') closingQuote(text, at + 1, separator) else -1
        val end = if (quoteEnd >= 0) quoteEnd + 1 else text.indexOfAny(charArrayOf(separator, '\n', '\r'), at).let { if (it < 0) text.length else it }
        cells += if (quoteEnd >= 0) text.substring(at + 1, quoteEnd).replace("\"\"", "\"") else text.substring(at, end)
        at = end + 1
        if (end == text.length || text[end] != separator) {
            rows += Row(cells, text.substring(start, end))
            cells = ArrayList()
            if (end < text.length && text[end] == '\r' && text.getOrNull(end + 1) == '\n') at++
            start = at
        }
    }
    if (cells.isNotEmpty()) rows += Row(cells + "", text.substring(start)) // ends with a separator
    return rows
}

/** The quote that ends the cell, or -1 when the first one was only a character in the text. */
private fun closingQuote(text: String, from: Int, separator: Char): Int {
    var at = text.indexOf('"', from)
    while (at >= 0) {
        val next = text.getOrNull(at + 1)
        if (next == null || next == separator || next == '\n' || next == '\r') return at
        at = text.indexOf('"', if (next == '"') at + 2 else at + 1)
    }
    return -1
}

/** Finds columns by name: "Data-valor" and "Data valor" are the same. */
internal class Header(row: Row) {
    private val names = row.cells.map(::columnName)

    fun has(vararg columns: String) = columns.all { it in names }

    fun cell(row: Row, column: String): String = row.cells.getOrNull(names.indexOf(column)).orEmpty().trim()

    /** The first column of which the name starts with [prefix]. */
    fun cellStarting(row: Row, prefix: String): String = row.cells.getOrNull(names.indexOfFirst { it.startsWith(prefix) }).orEmpty().trim()
}

/** Only letters, digits and _, in lower case and without accents. */
internal fun columnName(cell: String): String =
    Normalizer.normalize(cell, Normalizer.Form.NFD).lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }

internal fun BigDecimal.toCents(): Long = movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
