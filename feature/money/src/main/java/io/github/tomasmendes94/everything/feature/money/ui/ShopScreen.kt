package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Shop
import java.time.LocalDate
import java.time.YearMonth

/** What you spent at one shop, by month, and its payments. [shopKey] is its merchantKey. */
@Composable
internal fun ShopScreen(money: Money, shopKey: String, onBack: () -> Unit) {
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val all = everything(money, today)
    val shop = remember(all, shopKey) { all?.shops?.firstOrNull { it.key == shopKey } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by rememberPendingChoice(money, snackbar)
    val entries = remember(shop, pending) { shop?.entries.orEmpty().map { pending?.preview(it) ?: it } }

    TScreen(shop?.name ?: "Shop", onBack, snackbar = snackbar) {
        RowList {
            if (shop == null) {
                // Also after its payments got a category that is not spending.
                item { Detail(if (all == null) "Loading…" else "No spending here.") }
                return@RowList
            }
            item { ShopFigures(shop, today) }
            item { Part { PartTitle("Payments") } }
            items(entries, key = { it.movement.id }) { entry ->
                EntryRow(entry, today, entry.category.title, entry.movement.account.title) {
                    snackbar.currentSnackbarData?.dismiss()
                    selected = entry.movement.id
                }
            }
        }
    }
    EntrySheets(money, entries.firstOrNull { it.movement.id == selected }, onDismiss = { selected = null }, onChoose = { pending = it }, onShop = null)
}

@Composable
private fun ShopFigures(shop: Shop, today: LocalDate) {
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today)) }
    val months = remember(shop, today) {
        generateSequence(YearMonth.from(shop.entries.last().movement.date)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }.toList()
    }
    val spent = remember(shop, months) { months.map(shop::spentIn) }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text("Spent since ${shop.entries.last().movement.date.full()}", style = MaterialTheme.typography.titleMedium)
        BigAmount(shop.cents)
        Detail(listOfNotNull(payments(shop.payments), shop.averageCents?.let { "${it.euros()} on average" }).joinToString(" · "))
        Text("${month.title()} · ${shop.spentIn(month).euros()}", Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
        MonthChart(months, listOf(Bars("Spending", Tone.Navy, spent)), month, { month = it })
    }
}
