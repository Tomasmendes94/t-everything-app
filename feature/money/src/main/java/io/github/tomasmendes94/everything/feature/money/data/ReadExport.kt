package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Statement

/** Recognises the bank by the names of the columns. [ImportException] for any other file. */
internal fun readExport(bytes: ByteArray): Statement {
    if (bytes.startsWith(0xD0, 0xCF, 0x11, 0xE0) || bytes.startsWith(0x50, 0x4B, 0x03, 0x04)) {
        throw ImportException("This is an Excel file, which T cannot read. Open it in a spreadsheet app, save it as CSV and share that to T.")
    }
    if (bytes.startsWith(0x25, 0x50, 0x44, 0x46)) {
        throw ImportException("This is a PDF, which T cannot read. Export the movements as CSV and share that to T.")
    }
    val text = decode(bytes)
    for (separator in SEPARATORS) {
        val rows = rows(text, separator)
        rows.forEachIndexed { index, row ->
            val header = Header(row)
            if (isTradeRepublic(header)) return readTradeRepublic(header, rows.drop(index + 1))
            if (isCaixa(header)) return readCaixa(rows.take(index), header, rows.drop(index + 1))
        }
    }
    throw ImportException(
        "T does not know this file. It reads the CSV of Caixa (Caixadirecta on the web: Saldos e movimentos) " +
            "and of Trade Republic (Profile, Statements, Transaction export).",
    )
}

private val SEPARATORS = listOf(';', ',', '\t')

private fun ByteArray.startsWith(vararg start: Int) = size >= start.size && start.indices.all { this[it] == start[it].toByte() }
