package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Line
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Statement
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate

// The file that Caixadirecta gives for "Saldos e movimentos". There are two layouts: one amount with a sign, or one
// column for money out (Débito) and one for money in (Crédito). Above the columns are a few lines about the account.

internal fun isCaixa(header: Header) =
    header.has("datamov", "descricao") && (header.has("montante") || header.has("debito", "credito"))

internal fun readCaixa(before: List<Row>, header: Header, rows: List<Row>): Statement {
    class Read(val line: Line, val balance: Long?)

    if (before.any { columnName(it.cells[0]) == "moeda" && it.cells.getOrElse(1) { "" }.trim() !in setOf("", "EUR") }) {
        throw ImportException("This account is not in euro. T only reads accounts in euro.")
    }
    val read = ArrayList<Read>()
    val notRead = ArrayList<String>()
    for (row in rows) {
        val day = header.cell(row, "datamov")
        val text = header.cell(row, "descricao")
        val date = date(day)
        val cents = cents(header, row)
        when {
            date != null && cents != null -> read += Read(Line(date, cents, text), amount(header.cellStarting(row, "saldocontab"))?.toCents())
            row.cells.all { it.isBlank() } -> Unit
            // The totals at the end.
            date == null && (row.cells.any { columnName(it).startsWith("tota") } || day.isEmpty() && text.isEmpty()) -> Unit
            else -> notRead += row.text
        }
    }

    // "Período;01-08-2026 a 08-08-2026". The end can be in the future: the file says nothing about the days after it was made.
    val period = before.firstOrNull { columnName(it.cells[0]).startsWith("periodo") }?.let { dates(it.text) }.orEmpty()
    val made = before.firstOrNull { columnName(it.cells[0]).startsWith("documentogerado") }?.let { dates(it.text) }?.firstOrNull()
    val days = read.map { it.line.date } + period.take(2).map { if (made != null && it > made) made else it }
    if (days.isEmpty()) {
        throw ImportException(if (notRead.isEmpty()) "There are no movements in this file." else "T cannot read the movements in this file.")
    }

    // Newest first, but do not count on it. On a single day the balances tell: each is the one before it plus the amount.
    val first = read.firstOrNull()
    val last = read.lastOrNull()
    val newest = when {
        first == null || last == null || read.size == 1 -> first
        first.line.date != last.line.date -> if (first.line.date > last.line.date) first else last
        else -> if (first.balance != null && read[1].balance?.plus(first.line.cents) == first.balance) first else last
    }
    return Statement(
        account = Account.CAIXA,
        source = Source.FILE,
        from = days.min(),
        to = days.max(),
        lines = read.map { it.line },
        balance = newest?.balance?.let { Balance(Account.CAIXA, newest.line.date, it) },
        notRead = notRead,
    )
}

private fun cents(header: Header, row: Row): Long? {
    if (header.has("montante")) return amount(header.cell(row, "montante"))?.toCents()
    val out = header.cell(row, "debito")
    val incoming = header.cell(row, "credito")
    if (out.isEmpty() && incoming.isEmpty()) return null
    // Some files have a zero in the column that does not apply, and some a minus in Débito.
    val debit = if (out.isEmpty()) BigDecimal.ZERO else amount(out) ?: return null
    val credit = if (incoming.isEmpty()) BigDecimal.ZERO else amount(incoming) ?: return null
    return (credit - debit.abs()).toCents()
}

/** "1.234,56", or "1234.56" after a spreadsheet saved it. */
private fun amount(cell: String): BigDecimal? {
    val text = cell.filterNot { it.isWhitespace() || it == '\u00a0' || it == '\u202f' }.removeSuffix("EUR").removeSuffix("€").replace('\u2212', '-')
    return if (DECIMAL_POINT.matches(text)) text.toBigDecimalOrNull() else text.replace(".", "").replace(',', '.').toBigDecimalOrNull()
}

private fun date(cell: String): LocalDate? = if (DATE.matches(cell)) dates(cell).firstOrNull() else null

private fun dates(text: String): List<LocalDate> = DATE.findAll(text).mapNotNull {
    val (day, month, year) = it.destructured
    try {
        LocalDate.of(year.toInt(), month.toInt(), day.toInt())
    } catch (_: DateTimeException) {
        null
    }
}.toList()

private val DATE = Regex("(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4})")
private val DECIMAL_POINT = Regex("[-+]?\\d+\\.\\d{1,2}")
