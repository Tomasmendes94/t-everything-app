package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.ShareBar
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.AccountState
import io.github.tomasmendes94.everything.feature.money.domain.Investments
import io.github.tomasmendes94.everything.feature.money.domain.MonthPrices
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.Returns
import io.github.tomasmendes94.everything.feature.money.domain.pricesUntil
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first

@Composable
internal fun InvestmentsTab(money: Money, today: LocalDate) {
    val investments by remember(money, today) { money.investments(today) }.collectAsStateWithLifecycle(null)
    val cash = monthView(money, YearMonth.from(today), today)?.accounts?.firstOrNull { it.account == Account.TRADE_REPUBLIC && it.balanceCents != null }
    SheetColumn {
        val data = investments
        if (data == null) {
            Detail("Loading…")
            return@SheetColumn
        }
        val portfolio = data.portfolio
        if (portfolio.incomplete) Warning("Some purchases are missing. Export all transactions from Trade Republic, including earlier years.")
        val isins = portfolio.holdings.map { it.isin }.toSet()
        var prices by remember(isins, today) { mutableStateOf<Map<String, Price>?>(null) }
        LaunchedEffect(isins, today) { if (isins.isNotEmpty()) prices = money.prices(isins) }
        val value = remember(portfolio, prices) { Valuation(portfolio.holdings, prices.orEmpty()) }
        val looking = isins.isNotEmpty() && prices == null
        if (portfolio.holdings.isEmpty()) {
            Text("No holdings yet".takeIf { data.months.isEmpty() } ?: "No holdings now", style = MaterialTheme.typography.titleLarge)
            if (data.months.isEmpty()) Detail("Add a Trade Republic export to see what you own.")
        } else {
            TotalValue(value, looking, portfolio.incomplete)
        }
        if (data.months.isNotEmpty() && !looking) ReturnPerYear(remember(data, value, today) { YearlyReturn(data, value, today) })
        // Without the first purchases, what the older months cost and were worth is wrong too.
        if (data.months.isNotEmpty() && !portfolio.incomplete) OverTime(money, data, value, looking)
        if (value.positions.isNotEmpty() || cash != null) Holdings(value, portfolio.incomplete, cash)
        DividendsAndInterest(portfolio.returnsThisYearCents, data.returns)
    }
}

@Composable
private fun TotalValue(value: Valuation, looking: Boolean, incomplete: Boolean) = Column(Modifier.fillMaxWidth()) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Detail(when (value.missing) {
            0 -> "Total value"
            value.positions.size -> "Total at cost"
            else -> "Total value · partly at cost"
        })
        value.dates?.let { Detail("Prices · $it") }
    }
    BigAmount(value.total)
    if (looking) Detail("Looking up prices…")
    else if (value.missing > 0) Detail("Holdings without a price use their cost.")
    if (!incomplete && value.dates != null) {
        val change = signedPercent(value.gain, value.cost)?.let { " ($it)" }.orEmpty()
        Tag((if (value.missing == 0) "" else "Estimated gain · ") + value.gain.signed() + change, gainTone(value.gain))
    }
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(6.dp))
    FigureRow("Cost of current holdings", value.cost)
}

@Composable
private fun ReturnPerYear(yearly: YearlyReturn) = TRow {
    Column(Modifier.weight(1f)) {
        Text("Return per year", style = MaterialTheme.typography.bodyLarge)
        yearly.gain?.let { Detail(it) }
        Detail(yearly.why ?: if (yearly.figure != null) "Per year, counting when you put money in. Includes what you sold, dividends, fees and tax." else "Cannot be worked out.")
    }
    yearly.figure?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun OverTime(money: Money, data: Investments, now: Valuation, looking: Boolean) {
    val until = remember(data) { data.pricesUntil() }
    var old by remember { mutableStateOf<Map<String, MonthPrices>>(emptyMap()) }
    var asking by remember(until) { mutableStateOf(true) }
    LaunchedEffect(until, looking) {
        val prices = money.monthPrices(until)
        // The value of now goes first. Until then, what this device has.
        if (looking) old = prices.first() else prices.collect { old = it }
        asking = looking
    }
    val past = remember(data, now, old) { PastValue(data, now, old) }
    var chosen by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    val month = chosen?.takeIf { it in past.months } ?: past.months.last()

    Part {
        PartTitle("Over time", month.title())
        MonthChart(past.months, listOf(Bars("Cost", Tone.Navy, past.cost), Bars("Value", Tone.Good, past.value)), month, { chosen = it }, figures = true)
        if (past.why != null) Detail(if (asking || looking) "Looking up old prices…" else past.why)
    }
}

@Composable
private fun DividendsAndInterest(thisYear: Long, returns: List<Returns>) = Part {
    PartTitle("Dividends and interest")
    Text(thisYear.euros(), style = MaterialTheme.typography.headlineMedium, color = Tone.Good.ink)
    Detail("From Trade Republic this year, after tax")
    if (returns.isEmpty()) return@Part
    var chosen by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    val shown = returns.firstOrNull { it.month == chosen } ?: returns.last()
    Text(shown.month.title(), Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
    val bars = listOf(Bars("Dividends", Tone.Good, returns.map { it.dividendCents }), Bars("Interest", Tone.Navy, returns.map { it.interestCents }))
    val other = if (returns.any { it.otherCents != 0L }) listOf(Bars("Other", Tone.Plain, returns.map { it.otherCents })) else emptyList()
    MonthChart(returns.map { it.month }, bars + other, shown.month, { chosen = it }, figures = true)
}

/** The bar has the parts in the order of the list. */
@Composable
private fun Holdings(value: Valuation, incomplete: Boolean, cash: AccountState?) = Part {
    val spread = remember(value) { Spread(value) }
    PartTitle("Holdings", Account.TRADE_REPUBLIC.title)
    if (value.positions.size > 1) {
        ShareBar(spread.largest.mapIndexed { index, it -> share(it.value, value.total) to Parts[index % Parts.size] } + (share(spread.restCents, value.total) to Tone.Plain), Modifier.padding(bottom = 12.dp))
    }
    spread.largest.forEach { HoldingRow(it, value, incomplete) }
    if (spread.rest.isNotEmpty()) {
        if (spread.largest.isNotEmpty()) Detail(listOfNotNull("The rest", percent(spread.restCents, value.total)).joinToString(" · "))
        spread.rest.forEach { HoldingRow(it, value, incomplete) }
    }
    if (cash != null) TRow {
        TwoLines("Cash at ${cash.account.title}", "Not in the total value · with movements until ${cash.until.short()}", maxLines = 2)
        Amount(cash.balanceCents ?: 0)
    }
}

@Composable
private fun HoldingRow(position: Position, value: Valuation, incomplete: Boolean) = TRow {
    val holding = position.holding
    val units = holding.shares.stripTrailingZeros().toPlainString().replace('.', ',')
    // The dates are at the top. Only a price that is older than the others needs its own.
    val old = position.price?.date?.takeIf { date -> value.positions.any { other -> other.price != null && other.price.date > date } }
    val note = if (position.price == null) "No price · shown at cost" else old?.let { "Price from ${it.full()}" }
    Column(Modifier.weight(1f)) {
        Text(holding.name.ifBlank { holding.isin }, style = MaterialTheme.typography.titleMedium)
        Detail("$units units · ${holding.costCents.euros()} cost")
        if (value.positions.size > 1) percent(position.value, value.total)?.let { Detail("$it of the total") }
        note?.let { Detail(it) }
    }
    Column(horizontalAlignment = Alignment.End) {
        Amount(position.value)
        val gain = position.value - holding.costCents
        if (position.price != null && !incomplete) signedPercent(gain, holding.costCents)?.let { Tag(it, gainTone(gain)) }
    }
}

private fun gainTone(gain: Long) = if (gain < 0) Tone.Bad else Tone.Good

/** In thousandths, but never nothing: a bar has no cents. */
private fun share(cents: Long, total: Long) = if (cents <= 0 || total <= 0) 0 else (cents * 1000 / total).toInt().coerceAtLeast(1)

private val Parts = listOf(Tone.Navy, Tone.Good, Tone.Action)
