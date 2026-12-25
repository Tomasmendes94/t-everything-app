package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Unknown
import io.github.tomasmendes94.everything.feature.money.domain.unknown

private class ShopChoice(val shop: Unknown, val category: Category)

/** What T does not know, over all months: one category for all payments of a shop at once. */
@Composable
internal fun SortScreen(money: Money, onBack: () -> Unit) {
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val all = everything(money, today)
    val unknown = remember(all) { all?.let { unknown(it.entries) } }
    // All months are worked out again after each choice. Until then a shop that is done must not come back.
    val done = remember { mutableStateListOf<String>() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by rememberPending<ShopChoice>(
        snackbar,
        label = { "${it.category.title} for ${it.shop.name}" },
        save = {
            done += it.shop.key
            money.chooseShop(it.shop.key, it.category)
        },
    )
    val shops = unknown?.filter { it.key !in done && it.key != pending?.shop?.key }

    TScreen("To sort", Tint.Money, onBack, snackbar = snackbar) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item {
                    Column(Modifier.padding(bottom = 12.dp)) {
                        Detail(when {
                            shops == null -> "Loading…"
                            shops.isEmpty() -> "Nothing to sort. T knows every shop."
                            else -> "T does not know these. Choose a category once, and it counts for all payments there, also later ones."
                        })
                    }
                }
                itemsIndexed(shops.orEmpty(), key = { _, it -> it.key }) { index, shop ->
                    GroupRow(groupShape(index, shops.orEmpty().size), onClick = {
                        snackbar.currentSnackbarData?.dismiss()
                        selected = shop.key
                    }) {
                        TwoLines(shop.name, payments(shop.entries.size), maxLines = 2)
                        Text(shop.cents.euros(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    shops?.firstOrNull { it.key == selected }?.let { shop ->
        UnknownSheet(shop, onDismiss = { selected = null }) {
            pending = ShopChoice(shop, it)
            selected = null
        }
    }
}

@Composable
private fun UnknownSheet(shop: Unknown, onDismiss: () -> Unit, onChoose: (Category) -> Unit) {
    var whole by rememberSaveable(shop.key) { mutableStateOf(false) }
    MoneySheet(onDismiss) {
        Text(shop.name, style = MaterialTheme.typography.headlineSmall)
        Detail("${payments(shop.entries.size)} · ${shop.cents.euros()}")
        // The categories have to be in reach without passing every payment.
        shop.entries.take(if (whole) shop.entries.size else FEW).forEach { entry ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(entry.movement.text)
                    Detail("${entry.movement.date.full()} · ${entry.movement.account.title}")
                }
                Text(entry.movement.cents.euros(), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (!whole && shop.entries.size > FEW) TextButton(onClick = { whole = true }) { Text("Show all ${shop.entries.size}") }
        CategoryChoice(selected = null, onChoose)
    }
}

private const val FEW = 3
