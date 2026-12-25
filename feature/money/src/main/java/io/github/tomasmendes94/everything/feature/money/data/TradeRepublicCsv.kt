package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Line
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Statement
import io.github.tomasmendes94.everything.feature.money.domain.Trade
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException

// Trade Republic's "Transaction export". Always in English, with a decimal point, and not sorted. The account and the
// investments are in one file. New types can appear at any time: those are read like any other line.

internal fun isTradeRepublic(header: Header) = header.has("date", "category", "type", "amount", "currency", "transaction_id")

internal fun readTradeRepublic(header: Header, rows: List<Row>): Statement {
    val filled = rows.filter { row -> row.cells.any { it.isNotBlank() } }
    val (read, notRead) = filled.map { it to line(header, it) }.partition { it.second != null }
    val lines = read.mapNotNull { it.second }
    if (lines.isEmpty()) {
        throw ImportException(if (notRead.isEmpty()) "There are no transactions in this file." else "T cannot read the transactions in this file.")
    }
    // The file does not say which period you chose.
    return Statement(Account.TRADE_REPUBLIC, Source.FILE, lines.minOf { it.date }, lines.maxOf { it.date }, lines, notRead = notRead.map { it.first.text })
}

/** Null when it cannot be read. */
private fun line(header: Header, row: Row): Line? {
    fun cell(column: String) = header.cell(row, column)
    val date = try {
        LocalDate.parse(cell("date").ifEmpty { cell("datetime").take(10) })
    } catch (_: DateTimeParseException) {
        return null
    }
    val type = cell("type").ifEmpty { return null }
    // The amount is without the fee and the tax.
    val parts = listOf("amount", "fee", "tax").map(::cell).filter { it.isNotEmpty() }.map { number(it) ?: return null }
    val shares = cell("shares").takeIf { it.isNotEmpty() }?.let { number(it) ?: return null }
    val trade = trade(cell("category"), type, cell("symbol"), cell("name"), shares, parts.isNotEmpty())
    if (parts.isEmpty() && trade == null) return null
    if (parts.isNotEmpty() && cell("currency") != "EUR") return null
    val cents = parts.sumOf { it }.toCents()
    return Line(
        date = date,
        cents = cents,
        text = listOf("name", "description", "counterparty_name").map(::cell).firstOrNull { it.isNotEmpty() } ?: type,
        bankId = cell("transaction_id").ifEmpty { null },
        hint = if (trade != null) Category.INVESTMENT else hint(cell("category"), type, cell("symbol"), cell("mcc_code")),
        trade = trade,
    )
}

/** Shares are also filled in for a dividend, but then none came or went. */
private fun trade(category: String, type: String, isin: String, name: String, shares: BigDecimal?, hasAmount: Boolean): Trade? = when {
    isin.isEmpty() -> null
    // Paid here, while the units come in a line of their own.
    type == "PRIVATE_MARKET_BUY" && category == "CASH" && hasAmount -> Trade(isin, name, BigDecimal.ZERO)
    category !in SECURITIES || shares == null || shares.signum() == 0 -> null
    type in SHARES_LEAVE -> Trade(isin, name, -shares.abs())
    type == "BUY" -> Trade(isin, name, shares.abs())
    else -> Trade(isin, name, shares)
}

private val SECURITIES = setOf("TRADING", "CORPORATE_ACTION", "DELIVERY")
private val SHARES_LEAVE = setOf("SELL", "BUY_CANCELLED", "FINAL_MATURITY", "REDEMPTION", "WARRANT_EXERCISE")

/** [Category.OTHER] for a payment of which the bank does not say what it was for. */
private fun hint(category: String, type: String, isin: String, mcc: String): Category? = when {
    type in RETURNS -> Category.RETURNS
    type in REWARDS -> Category.INCOME
    type.startsWith("CARD_") && type != "CARD_ORDERING_FEE" -> mcc.toIntOrNull()?.let(::categoryOfShop) ?: Category.OTHER
    type in PAYMENTS -> Category.OTHER
    // You topped up the account. A transfer can also come from somebody else, so T compares those with Caixa.
    type.startsWith("CUSTOMER_INPAYMENT") -> Category.TRANSFER
    // Money for or from a security that is neither a trade nor a return, also of types that T does not know.
    category in SECURITIES || isin.isNotEmpty() || type in FOR_SECURITIES -> Category.INVESTMENT
    else -> null
}

/** After tax, so a tax on them counts too. */
private val RETURNS = setOf(
    "DIVIDEND", "DISTRIBUTION", "DIVIDEND_EQUIVALENT_PAYMENT", "INTEREST_PAYMENT", "INTEREST_PAYMENT_CANCELLED", "EARNINGS",
    "TAX_OPTIMIZATION", "PRE_DETERMINED_TAX_BASE", "SEC_ACCOUNT", "TAX",
)
private val REWARDS = setOf("BENEFITS_SAVEBACK", "BONUS", "REFERRAL", "STOCKPERK", "GIFT", "KINDERGELD_BONUS", "PEA_MARKETING")
private val PAYMENTS = setOf("CARD_ORDERING_FEE", "FEE", "PAYMENT", "DIRECT_DEBIT", "TRANSFER_DIRECT_DEBIT_INBOUND")
private val FOR_SECURITIES = setOf("PRIVATE_MARKET_BUY", "PRIVATE_MARKET_SELL", "FINAL_MATURITY", "TILG", "LIQUIDATION_PROCEEDS", "BOND_ACCRUED_INTEREST")

/** A comma only after a spreadsheet saved the file: Trade Republic writes no thousands separator. */
private fun number(text: String): BigDecimal? = text.replace(',', '.').toBigDecimalOrNull()

/**
 * From the code of the card networks for the kind of shop (MCC). Null for the ones that say too little: a bank (6012) or a
 * charity (8398), and 5734, 5815, 5817, 5818 and 7372, under which subscriptions, games and software are mixed. There a clear name decides.
 */
private fun categoryOfShop(code: Int): Category? = when (code) {
    5411, 5422, 5441, 5451, 5462, 5499, 5921 -> Category.GROCERIES
    in 5811..5814 -> Category.EATING_OUT
    4011, 4111, 4112, 4121, 4131, 4784, 4789, 5172, 5511, 5521, 5531, 5532, 5533, 5541, 5542, 5552, 5571, 7523, 7531, 7534, 7535, 7538, 7542, 7549 ->
        Category.TRANSPORT
    in 3000..3999, 4411, 4511, 4582, 4722, 5962, 7011, 7012, 7032, 7033, 7512, 7513, 7519 -> Category.TRAVEL
    in 4812..4816, 4900, 5960, 6300, 6513, 9211, 9222, 9311, 9399 -> Category.BILLS
    4899, 5968 -> Category.SUBSCRIPTIONS
    742, 4119, 5047, 5122, 5912, 5975, 5976, 7230, 7297, 7298, in 8011..8099 -> Category.HEALTH
    6010, 6011 -> Category.CASH
    4457, 5816, 7829, 7832, 7841, in 7911..7999, 8641, 8699 -> Category.LEISURE
    2741, 4215, 5021, 5039, 5044, 5045, 5046, 5065, 5072, 5074, 5085, 5094, 5099, 5111, 5131, 5137, 5139, 5192, 5193, 5198, 5199,
    in 5200..5399, in 5611..5699, in 5712..5733, 5735, in 5931..5950, 5961, 5963, 5964, 5965, 5966, 5969, in 5970..5999,
    7210, 7211, 7216, 7221, 7251, 7296, 7338, 7395, in 7622..7699, 9402 -> Category.SHOPPING
    else -> null
}
