package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.Shop
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun ActivityTab(
    money: Money,
    view: MonthView?,
    month: YearMonth,
    today: LocalDate,
    category: Category?,
    onClear: () -> Unit,
    stepper: @Composable () -> Unit,
    snackbar: SnackbarHostState,
    onSort: () -> Unit,
    onShop: (String) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var check by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by rememberPendingChoice(money, snackbar)

    // Everything is only read while you search.
    val searching = search.isNotBlank()
    val all = if (searching) everything(money, today) else null
    val source = if (searching) all?.entries else view?.entries
    val entries = remember(source, pending) { source.orEmpty().map { pending?.preview(it) ?: it } }
    val matching = remember(entries, search, category) { entries.filter { it.matches(search.trim(), category) } }
    val unsure = matching.count { it.unsure }
    val shown = if (check) matching.filter { it.unsure } else matching
    val shops = remember(all, search, category, check) {
        if (category != null || check) emptyList() else all?.shops.orEmpty().filter { it.name.contains(search.trim(), ignoreCase = true) }.take(SHOPS)
    }

    Box(Modifier.imePadding()) {
        key(month) {
            RowList {
                item {
                    if (searching) Box(Modifier.heightIn(min = 52.dp), Alignment.CenterStart) { Text("All months", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall) }
                    else stepper()
                }
                item {
                    TTextField(
                        search, { search = it }, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp).semantics { contentDescription = "Search all months" }, singleLine = true,
                        placeholder = { Text("Search all months or amount") },
                        leadingIcon = { TIcon(TIcons.Search, null) },
                        trailingIcon = if (search.isEmpty()) null else ({ IconAction(TIcons.Close, "Clear search", { search = "" }) }),
                    )
                }
                if (source == null) {
                    item { Detail("Loading…") }
                } else {
                    if (unsure > 0) item {
                        Warning("${payments(unsure)} to check") { LinkButton("Sort", onSort) }
                    }
                    if (unsure > 0 || check || category != null) item {
                        FlowRow(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                            if (unsure > 0 || check) ChoiceChip(check, { check = !check }, "Only to check")
                            if (category != null) ChoiceChip(true, onClear, "${category.title} ×")
                        }
                    }
                    if (shops.isNotEmpty()) {
                        item { PartTitle("Shops") }
                        items(shops, key = { "shop ${it.key}" }) { ShopRow(it) { onShop(it.key) } }
                        item { PartTitle("Payments") }
                    }
                    if (shown.isEmpty()) item {
                        Detail(when {
                            searching || category != null -> "No matching entries."
                            check -> "Nothing to check this month."
                            else -> "No entries this month."
                        })
                    }
                    items(shown, key = { it.movement.id }) { entry ->
                        EntryRow(entry, today, entry.merchant.ifBlank { entry.movement.text }, "${entry.category.title} · ${entry.movement.account.title}") {
                            snackbar.currentSnackbarData?.dismiss()
                            selected = entry.movement.id
                        }
                    }
                    // An older month can still have some.
                    if (unsure == 0 && !searching && category == null) item { LinkButton("Sort by shop, all months", onSort) }
                }
            }
        }
    }

    EntrySheets(money, entries.firstOrNull { it.movement.id == selected }, onDismiss = { selected = null }, onChoose = { pending = it }, onShop = onShop)
}

@Composable
internal fun ShopRow(shop: Shop, onClick: () -> Unit) = TRow(onClick) {
    TwoLines(shop.name, payments(shop.payments), maxLines = 2)
    Amount(shop.cents)
    Go()
}

/** How many shops a search shows above the payments. */
private const val SHOPS = 3
