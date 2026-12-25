package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Line
import io.github.tomasmendes94.everything.feature.money.domain.Trade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The files in the resources are made up. */
internal fun export(name: String): ByteArray = checkNotNull(ReadExportTest::class.java.getResourceAsStream("/$name")).use { it.readBytes() }

class ReadExportTest {
    private val august = LocalDate.of(2026, 8, 1)

    @Test fun `Caixa, one amount`() {
        val read = readExport(export("caixa.csv"))
        assertEquals(Account.CAIXA, read.account)
        assertEquals(august, read.from)
        assertEquals("the file was made before the period ended", august.withDayOfMonth(12), read.to)
        assertEquals(listOf(-110L, -110L, -5871L, -50000L, -2736L, 123456L), read.lines.map { it.cents })
        assertEquals(Line(august.withDayOfMonth(8), -5871, "COMPRA 1234 CONTINENTE ODIVELAS"), read.lines[2])
        assertEquals("DD ÁGUAS DE EXEMPLO 998877", read.lines[4].text)
        assertEquals(Balance(Account.CAIXA, august.withDayOfMonth(10), 164629), read.balance)
        assertEquals(emptyList<String>(), read.notRead)
    }

    @Test fun `Caixa, the same file in another encoding or order`() {
        val text = export("caixa.csv").decodeToString()
        val read = readExport(export("caixa.csv"))
        assertEquals(read, readExport(text.toByteArray(Charsets.ISO_8859_1)))
        assertEquals(read, readExport("\uFEFF$text".toByteArray()))
        assertEquals(read, readExport(text.replace("\n", "\r\n").toByteArray()))
        assertEquals(read, readExport(text.lines().joinToString("\n") { "$it;;" }.toByteArray()))
        val (head, rows) = text.trimEnd().split("após movimento\n")
        val oldestFirst = readExport("${head}após movimento\n${rows.lines().reversed().joinToString("\n")}".toByteArray())
        assertEquals(read.balance, oldestFirst.balance)
    }

    @Test fun `Caixa, debit and credit`() {
        val read = readExport(export("caixa-debito-credito.csv"))
        assertEquals(listOf(-4000L, 110000L), read.lines.map { it.cents })
        assertEquals(listOf("LEVANTAMENTO ALMADA", "DEVOLUÇÃO LOJA EXEMPLO"), read.lines.map { it.text })
        assertEquals(LocalDate.of(2026, 7, 1)..LocalDate.of(2026, 7, 2), read.from..read.to)
        assertEquals(106000L, read.balance?.cents)
        assertTrue(read.notRead.single().contains("LINHA ESTRAGADA"))
    }

    @Test fun `on one day the balances tell which line is the newest`() {
        fun balance(vararg rows: String) =
            readExport("Data mov.;Data-valor;Descrição;Montante;Saldo contabilístico após movimento\n${rows.joinToString("\n")}".toByteArray()).balance?.cents
        val coffee = "10-08-2026;10-08-2026;CAFE;-1,00;99,00"
        val lunch = "10-08-2026;10-08-2026;ALMOCO;-9,00;90,00"
        assertEquals(9000L, balance(lunch, coffee))
        assertEquals(9000L, balance(coffee, lunch))
    }

    @Test fun `Trade Republic`() {
        val read = readExport(export("trade-republic.csv"))
        assertEquals(Account.TRADE_REPUBLIC, read.account)
        assertNull(read.balance)
        assertEquals(august.withDayOfMonth(5)..august.withDayOfMonth(11), read.from..read.to)
        val (buy, transfer, lunch, dividend, split) = read.lines
        assertEquals("with the fee", -15000L, buy.cents)
        assertEquals(Trade("IE00TEST0010", "World ETF, Acc", "1.5000000000".toBigDecimal()), buy.trade)
        assertEquals(Category.INVESTMENT, buy.hint)
        assertEquals("it may be from somebody else", null, transfer.hint)
        assertEquals(Line(august.withDayOfMonth(7), -1200, "Tasca do \"Exemplo\"", "00000000-0000-7000-8000-000000000002", Category.EATING_OUT), lunch)
        assertEquals("after tax", 216L, dividend.cents)
        assertEquals(Category.RETURNS, dividend.hint)
        assertNull("no shares came", dividend.trade)
        assertEquals(0L, split.cents)
        assertEquals("1.5".toBigDecimal(), split.trade?.shares?.stripTrailingZeros())
        assertEquals("a type that T does not know", -250L, read.lines[5].cents)
        assertTrue(read.notRead.single().contains("Broken"))
    }

    @Test fun `Trade Republic, the other types`() {
        fun line(category: String, type: String, amount: String, shares: String = "", symbol: String = "", mcc: String = "") = readExport(
            "date,category,type,name,symbol,shares,amount,fee,tax,currency,transaction_id,mcc_code\n2026-08-01,$category,$type,X,$symbol,$shares,$amount,,,EUR,a,$mcc".toByteArray(),
        ).lines.single()
        assertEquals("-2".toBigDecimal(), line("TRADING", "SELL", "10", "2", "IE00TEST0010").trade?.shares)
        assertEquals("-2".toBigDecimal(), line("TRADING", "SELL", "10", "-2", "IE00TEST0010").trade?.shares)
        assertEquals(Category.TRANSFER, line("CASH", "CUSTOMER_INPAYMENT", "100").hint)
        assertEquals(Category.INCOME, line("CASH", "BENEFITS_SAVEBACK", "3", symbol = "IE00TEST0010").hint)
        assertEquals(Category.OTHER, line("CASH", "CARD_TRANSACTION", "-3", mcc = "9999").hint)
        assertEquals(Category.GROCERIES, line("CASH", "CARD_TRANSACTION", "-3", mcc = "5411").hint)
        mapOf(
            "5965" to Category.SHOPPING, "5816" to Category.LEISURE, "5945" to Category.SHOPPING, "7230" to Category.HEALTH, "0742" to Category.HEALTH,
            "4119" to Category.HEALTH, "5814" to Category.EATING_OUT, "9399" to Category.BILLS, "5310" to Category.SHOPPING,
            // Too mixed, or not about a kind of shop: a name or you decide.
            "5734" to Category.OTHER, "5815" to Category.OTHER, "5817" to Category.OTHER, "5818" to Category.OTHER, "7372" to Category.OTHER,
            "6012" to Category.OTHER, "8398" to Category.OTHER,
        ).forEach { (code, category) -> assertEquals(code, category, line("CASH", "CARD_TRANSACTION", "-3", mcc = code).hint) }
        assertEquals("never spending", Category.INVESTMENT, line("TRADING", "NEW_KIND_OF_ORDER", "-3", symbol = "IE00TEST0010").hint)
    }

    @Test fun `other files say what to do`() {
        fun message(bytes: ByteArray) = assertThrows(ImportException::class.java) { readExport(bytes) }.message.orEmpty()
        assertTrue(message(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0)).contains("Excel"))
        assertTrue(message("%PDF-1.7".toByteArray()).contains("PDF"))
        assertTrue(message("Date;Amount\n2026-08-01;5".toByteArray()).contains("does not know"))
        assertTrue(message(ByteArray(0)).contains("does not know"))
        assertTrue(message("Data mov.;Descrição;Montante\n".toByteArray()).contains("no movements"))
    }

    @Test fun `a quote in the text of a shop`() {
        val rows = rows("\"a;b\";\"c \"\"d\"\"\";\"e\" f;5\n\"g;1\n", ';')
        assertEquals(listOf(listOf("a;b", "c \"d\"", "\"e\" f", "5"), listOf("\"g", "1")), rows.map { it.cells })
    }
}
