package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Price
import java.time.LocalDate

@Composable
internal fun InvestmentsTab(money: Money, today: LocalDate) {
    val portfolio by remember(money, today) { money.portfolio(today) }.collectAsStateWithLifecycle(null)
    SheetColumn {
        val data = portfolio
        if (data == null) {
            Detail("Loading…")
            return@SheetColumn
        }
        if (data.incomplete) Warning("Some purchases are missing. Export all transactions from Trade Republic, including earlier years.")
        val isins = data.holdings.map { it.isin }.toSet()
        var prices by remember(isins, today) { mutableStateOf<Map<String, Price>?>(null) }
        LaunchedEffect(isins, today) { if (isins.isNotEmpty()) prices = money.prices(isins) }
        val value = remember(data, prices) { Valuation(data.holdings, prices.orEmpty()) }
        if (data.holdings.isEmpty()) {
            Text("No holdings yet", style = MaterialTheme.typography.titleLarge)
            Detail("Add a Trade Republic export to see what you own.")
        } else {
            Tile(Modifier.fillMaxWidth(), color = Tone.Violet.soft) {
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
                if (prices == null) Detail("Looking up prices…")
                else if (value.missing > 0) Detail("Holdings without a price use their cost.")
                Text("Cost of current holdings · ${value.cost.euros()}")
                if (!data.incomplete && value.dates != null) {
                    val change = percent(value.gain, value.cost)?.let { " ($it)" }.orEmpty()
                    val label = if (value.missing == 0) "Gain" else "Estimated gain"
                    Text("$label · ${value.gain.euros()}$change", style = MaterialTheme.typography.titleMedium, color = Tone.Violet.ink)
                }
            }
        }
        Tile(Modifier.fillMaxWidth()) {
            Detail("Trade Republic interest and dividends this year")
            Text(data.returnsThisYearCents.euros(), style = MaterialTheme.typography.headlineSmall)
        }
        if (value.positions.isNotEmpty()) SectionHeader("Holdings")
        value.positions.forEach { HoldingTile(it, value.total) }
    }
}

@Composable
private fun HoldingTile(position: Position, total: Long) {
    val holding = position.holding
    Tile(Modifier.fillMaxWidth()) {
        Text(holding.name.ifBlank { holding.isin }, style = MaterialTheme.typography.titleMedium)
        val units = holding.shares.stripTrailingZeros().toPlainString().replace('.', ',')
        Detail("$units units · Cost ${holding.costCents.euros()}")
        Row {
            Text(position.value.euros(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Tone.Violet.ink)
            percent(position.value, total)?.let { Text(it) }
        }
        Bar(position.value, total, Tone.Violet, thin = true)
        Detail(position.price?.let { "Price from ${it.date.full()}" } ?: "No price · shown at cost")
    }
}
