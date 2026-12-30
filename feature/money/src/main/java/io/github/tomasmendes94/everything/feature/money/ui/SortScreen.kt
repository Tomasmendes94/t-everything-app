package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Unknown
import io.github.tomasmendes94.everything.feature.money.domain.likely
import io.github.tomasmendes94.everything.feature.money.domain.mostUsed
import io.github.tomasmendes94.everything.feature.money.domain.unknown
import kotlinx.coroutines.delay

private class ShopChoice(val shop: Unknown, val category: Category)

/** What T does not know, over all months: one category for all payments of a shop at once. */
@Composable
internal fun SortScreen(money: Money, onBack: () -> Unit) {
    val today = rememberToday()
    val all = everything(money, today)
    val unknown = remember(all) { all?.let { unknown(it.entries) } }
    val used = remember(all) { mostUsed(all?.entries.orEmpty()) }
    // All months are worked out again after each choice. Until then a shop that is done must not come back.
    val done = remember { mutableStateListOf<String>() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // Is only saved when you can no longer undo it: T cannot make a shop unknown again.
    var pending by remember { mutableStateOf<ShopChoice?>(null) }
    var undone by remember { mutableStateOf<ShopChoice?>(null) }
    LaunchedEffect(pending) {
        val change = pending ?: return@LaunchedEffect
        try {
            delay(UNDO_MILLIS)
        } finally {
            if (undone !== change) {
                done += change.shop.key
                money.chooseShop(change.shop.key, change.category)
            }
            if (pending === change) pending = null
        }
    }
    fun choose(shop: Unknown, category: Category) {
        // Another category for the same shop comes in the place of the first.
        if (pending?.shop?.key == shop.key) undone = pending
        pending = ShopChoice(shop, category)
    }
    val shops = unknown?.filter { it.key !in done }
    val left = shops?.count { it.key != pending?.shop?.key } ?: 0

    TScreen("To sort", onBack, subtitle = if (left == 0) null else if (left == 1) "1 shop remaining" else "$left shops remaining") {
        RowList {
            item {
                Box(Modifier.padding(bottom = 12.dp)) {
                    Detail(when {
                        shops == null -> "Loading…"
                        shops.isEmpty() -> "Nothing to sort. T knows every shop."
                        else -> "Choose a category once; T remembers it for all payments at that shop."
                    })
                }
            }
            items(shops.orEmpty(), key = { it.key }) { shop ->
                val chosen = pending?.takeIf { it.shop.key == shop.key }?.category
                UnknownRow(shop, likely(shop, used), chosen, onOpen = { selected = shop.key }, onChoose = { choose(shop, it) }) {
                    undone = pending
                    pending = null
                }
            }
        }
    }
    shops?.firstOrNull { it.key == selected }?.let { shop ->
        UnknownSheet(shop, onDismiss = { selected = null }) {
            choose(shop, it)
            selected = null
        }
    }
}

@Composable
private fun UnknownRow(shop: Unknown, likely: List<Category>, chosen: Category?, onOpen: () -> Unit, onChoose: (Category) -> Unit, onUndo: () -> Unit) = Column(Modifier.padding(bottom = 6.dp)) {
    TRow(onOpen) {
        val accounts = shop.entries.map { it.movement.account.title }.distinct().joinToString(", ")
        TwoLines(shop.name, "${shop.entries.first().movement.date.short()} · ${payments(shop.entries.size)} · $accounts", maxLines = 2)
        Amount(shop.cents)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (likely + listOfNotNull(chosen)).distinct().forEach { ChoiceChip(it == chosen, { onChoose(it) }, it.title) }
        ChoiceChip(false, onOpen, "More…")
    }
    if (chosen != null) Note(Tone.Good, "${chosen.title} for ${shop.name}", Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, action = "Undo", onAction = onUndo)
}

@Composable
private fun UnknownSheet(shop: Unknown, onDismiss: () -> Unit, onChoose: (Category) -> Unit) {
    var whole by rememberSaveable(shop.key) { mutableStateOf(false) }
    MoneySheet(onDismiss) {
        Column {
            Text(shop.name, style = MaterialTheme.typography.headlineSmall)
            Detail("${payments(shop.entries.size)} · ${shop.cents.euros()}")
        }
        // The categories have to be in reach without passing every payment.
        Column {
            shop.entries.take(if (whole) shop.entries.size else FEW).forEach { entry ->
                TRow {
                    TwoLines(entry.movement.text, "${entry.movement.date.full()} · ${entry.movement.account.title}", maxLines = 3)
                    Amount(entry.movement.cents)
                }
            }
            Rule()
            if (!whole && shop.entries.size > FEW) LinkButton("Show all ${shop.entries.size}", { whole = true }, goes = false)
        }
        CategoryChoice(selected = null, onChoose)
    }
}

private const val FEW = 3

/** Long enough to read it and get to the button. */
private const val UNDO_MILLIS = 8_000L
