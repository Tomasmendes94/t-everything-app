package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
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
    val days = remember(matching, check) { matching.filter { !check || it.unsure }.groupBy { it.movement.date } }
    val shops = remember(all, search, category, check) {
        if (category != null || check) emptyList() else all?.shops.orEmpty().filter { it.name.contains(search.trim(), ignoreCase = true) }.take(SHOPS)
    }

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        key(month) {
            LazyColumn(
                Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item {
                    if (searching) Box(Modifier.heightIn(min = 52.dp), Alignment.CenterStart) { Text("All months", style = MaterialTheme.typography.headlineSmall) }
                    else stepper()
                }
                item {
                    TTextField(
                        search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Search all months") },
                        trailingIcon = {
                            if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Clear, "Clear search") }
                        },
                    )
                }
                if (source == null) {
                    item { Detail("Loading…") }
                } else {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(check, { check = !check }, "To check (${matching.count { it.unsure }})")
                            if (category != null) ChoiceChip(true, onClear, "${category.title} ×")
                        }
                    }
                    if (check) item { FilledTonalButton(onClick = onSort) { Text("Sort by shop, all months") } }
                    if (shops.isNotEmpty()) {
                        item { Text("Shops", Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium) }
                        itemsIndexed(shops, key = { _, it -> "shop ${it.key}" }) { index, shop ->
                            GroupRow(groupShape(index, shops.size), onClick = { onShop(shop.key) }) {
                                TwoLines(shop.name, payments(shop.payments), maxLines = 2)
                                Text(shop.cents.euros(), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (days.isEmpty()) item {
                        Detail(when {
                            searching || category != null -> "No matching entries."
                            check -> "Nothing to check this month."
                            else -> "No entries this month."
                        })
                    }
                    days.forEach { (date, items) ->
                        item { Text(if (date.year == today.year) date.short() else date.full(), Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium) }
                        itemsIndexed(items, key = { _, it -> it.movement.id }) { index, entry ->
                            EntryRow(entry, entry.merchant.ifBlank { entry.movement.text }, groupShape(index, items.size)) {
                                snackbar.currentSnackbarData?.dismiss()
                                selected = entry.movement.id
                            }
                        }
                    }
                }
            }
        }
    }

    EntrySheets(money, entries.firstOrNull { it.movement.id == selected }, onDismiss = { selected = null }, onChoose = { pending = it }, onShop = onShop)
}

/** How many shops a search shows above the payments. */
private const val SHOPS = 3
