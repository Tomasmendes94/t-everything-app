package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.ShareBar
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Investments
import io.github.tomasmendes94.everything.feature.money.domain.MonthPrices
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.Returns
import io.github.tomasmendes94.everything.feature.money.domain.pricesUntil
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun InvestmentsTab(money: Money, today: LocalDate) {
    val investments by remember(money, today) { money.investments(today) }.collectAsStateWithLifecycle(null)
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
            ValueTile(value, looking, portfolio.incomplete)
        }
        if (data.months.isNotEmpty() && !looking) ReturnTile(remember(data, value, today) { YearlyReturn(data, value, today) })
        // Without the first purchases, what the older months cost and were worth is wrong too.
        if (data.months.isNotEmpty() && !portfolio.incomplete) OverTime(money, data, value, looking)
        ReturnsTile(portfolio.returnsThisYearCents, data.returns)
        if (value.positions.isNotEmpty()) Holdings(value)
    }
}

@Composable
private fun ValueTile(value: Valuation, looking: Boolean, incomplete: Boolean) = Tile(Modifier.fillMaxWidth(), color = Tone.Violet.soft) {
    Text(
        when (value.missing) {
            0 -> "Total value"
            value.positions.size -> "Total at cost"
            else -> "Total value · partly at cost"
        },
        style = MaterialTheme.typography.labelLarge,
    )
    BigAmount(value.total, Tone.Violet)
    value.dates?.let { Detail("Prices · $it") }
    if (looking) Detail("Looking up prices…")
    else if (value.missing > 0) Detail("Holdings without a price use their cost.")
    Text("Cost of current holdings · ${value.cost.euros()}")
    if (!incomplete && value.dates != null) {
        val change = percent(value.gain, value.cost)?.let { " ($it)" }.orEmpty()
        val label = if (value.missing == 0) "Gain" else "Estimated gain"
        Text("$label · ${value.gain.euros()}$change", style = MaterialTheme.typography.titleMedium, color = Tone.Violet.ink)
    }
}

@Composable
private fun ReturnTile(yearly: YearlyReturn) = Tile(Modifier.fillMaxWidth()) {
    Text("Return per year", style = MaterialTheme.typography.labelLarge)
    yearly.figure?.let { Text(it, style = MaterialTheme.typography.headlineMedium) }
    yearly.gain?.let { Text(it) }
    Detail(yearly.why ?: if (yearly.figure != null) "Per year, counting when you put money in. Includes what you sold, dividends, fees and tax." else "Cannot be worked out.")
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
    val index = past.months.indexOf(month)

    SectionHeader("Over time")
    Tile(Modifier.fillMaxWidth()) {
        Text(month.title(), style = MaterialTheme.typography.titleMedium)
        Text("Cost · ${past.cost[index].euros()}")
        Text("Value · ${past.value[index]?.euros() ?: "not known"}", style = MaterialTheme.typography.titleMedium, color = Tone.Violet.ink)
        MonthChart(past.months, listOf(Bars("Cost", Tone.Indigo, past.cost), Bars("Value", Tone.Violet, past.value)), month, { chosen = it })
        if (past.why != null) Detail(if (asking || looking) "Looking up old prices…" else past.why)
    }
}

@Composable
private fun ReturnsTile(thisYear: Long, returns: List<Returns>) {
    SectionHeader("Dividends and interest")
    Tile(Modifier.fillMaxWidth()) {
        Detail("From Trade Republic this year, after tax")
        Text(thisYear.euros(), style = MaterialTheme.typography.headlineSmall)
        if (returns.isEmpty()) return@Tile
        var chosen by rememberSaveable { mutableStateOf<YearMonth?>(null) }
        val shown = returns.firstOrNull { it.month == chosen } ?: returns.last()
        Text(shown.month.title(), style = MaterialTheme.typography.titleMedium)
        Text("Dividends · ${shown.dividendCents.euros()}")
        Text("Interest · ${shown.interestCents.euros()}")
        val bars = listOf(Bars("Dividends", Tone.Teal, returns.map { it.dividendCents }), Bars("Interest", Tone.Amber, returns.map { it.interestCents }))
        val others = returns.any { it.otherCents != 0L }
        if (others) Text("Other · ${shown.otherCents.euros()}")
        val other = if (others) listOf(Bars("Other", Rest, returns.map { it.otherCents })) else emptyList()
        MonthChart(returns.map { it.month }, bars + other, shown.month, { chosen = it })
    }
}

/** The bar and the list are one thing: the colours in the list say what is what in the bar. */
@Composable
private fun Holdings(value: Valuation) {
    val spread = remember(value) { Spread(value) }
    SectionHeader("Holdings")
    ShareBar((spread.largest.map { it.value } + spread.restCents).mapIndexed { index, cents -> share(cents, value.total) to toneOf(index, spread) })
    Rows(spread.largest, value, spread)
    if (spread.rest.isNotEmpty()) {
        if (spread.largest.isNotEmpty()) Detail(listOfNotNull("The rest", percent(spread.restCents, value.total)).joinToString(" · "))
        Rows(spread.rest, value, spread)
    }
}

@Composable
private fun Rows(positions: List<Position>, value: Valuation, spread: Spread) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    positions.forEachIndexed { index, position ->
        val holding = position.holding
        GroupRow(groupShape(index, positions.size), onClick = null) {
            Box(Modifier.size(12.dp).background(toneOf(if (positions === spread.largest) index else spread.largest.size, spread).strong, CircleShape))
            val units = holding.shares.stripTrailingZeros().toPlainString().replace('.', ',')
            // The dates are in the tile at the top. Only a price that is older than the others needs its own.
            val old = position.price?.date?.takeIf { date -> value.positions.any { other -> other.price != null && other.price.date > date } }
            val note = if (position.price == null) "No price · shown at cost" else old?.let { "Price from ${it.full()}" }
            Column(Modifier.weight(1f)) {
                Text(holding.name.ifBlank { holding.isin })
                Small("$units units · Cost ${holding.costCents.euros()}")
                note?.let { Small(it) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(position.value.euros(), style = MaterialTheme.typography.titleMedium)
                percent(position.value, value.total)?.let { Small(it) }
            }
        }
    }
}

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** In thousandths, but never nothing: a bar has no cents. */
private fun share(cents: Long, total: Long) = if (cents <= 0 || total <= 0) 0 else (cents * 1000 / total).toInt().coerceAtLeast(1)

private fun toneOf(index: Int, spread: Spread) = if (index < spread.largest.size) Largest[index] else Rest

private val Largest = listOf(Tone.Violet, Tone.Teal, Tone.Amber, Tone.Pink, Tone.Indigo)
private val Rest = Tone(soft = Color(0xFFE3E6F0), strong = Color(0xFF9A9DAC), ink = Color(0xFF555866))
