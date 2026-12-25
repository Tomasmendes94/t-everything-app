package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Group
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import java.time.YearMonth

@Composable
internal fun ActivityTab(
    money: Money,
    view: MonthView?,
    month: YearMonth,
    category: Category?,
    onClear: () -> Unit,
    stepper: @Composable () -> Unit,
    snackbar: SnackbarHostState,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var check by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var bill by remember { mutableStateOf<Bill?>(null) }
    var pending by remember { mutableStateOf<Choice?>(null) }

    // Undo must also restore an unknown category or a previous merchant rule. Neither
    // can be recreated with choose(), so wait for the snackbar before writing.
    LaunchedEffect(pending) {
        val choice = pending ?: return@LaunchedEffect
        var undo = false
        try {
            val label = if (choice.always) "${choice.category.title} for ${choice.entry.merchant}" else choice.category.title
            undo = snackbar.showSnackbar(label, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        } finally {
            if (!undo) money.choose(choice.entry, choice.category, choice.always)
            if (pending === choice) pending = null
        }
    }

    val entries = remember(view, pending) { view?.entries.orEmpty().map { pending?.preview(it) ?: it } }
    val matching = remember(entries, search, category) { entries.filter { it.matches(search.trim(), category) } }
    val days = remember(matching, check) { matching.filter { !check || it.unsure }.groupBy { it.movement.date } }

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        key(month) {
            LazyColumn(
                Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item { stepper() }
                item {
                    TTextField(
                        search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Search this month") },
                        trailingIcon = {
                            if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Clear, "Clear search") }
                        },
                    )
                }
                if (view == null) {
                    item { Detail("Loading…") }
                } else {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(check, { check = !check }, "To check (${matching.count { it.unsure }})")
                            if (category != null) ChoiceChip(true, onClear, "${category.title} ×")
                        }
                    }
                    if (days.isEmpty()) item {
                        Detail(when {
                            search.isNotBlank() || category != null -> "No matching entries."
                            check -> "Nothing to check this month."
                            else -> "No entries this month."
                        })
                    }
                    days.forEach { (date, items) ->
                        item { Text(date.short(), Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium) }
                        itemsIndexed(items, key = { _, it -> it.movement.id }) { index, entry ->
                            GroupRow(groupShape(index, items.size), onClick = {
                                snackbar.currentSnackbarData?.dismiss()
                                selected = entry.movement.id
                            }) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.merchant.ifBlank { entry.movement.text }, style = MaterialTheme.typography.bodyLarge)
                                    Detail("${entry.category.title} · ${entry.movement.account.title}")
                                    if (entry.unsure) Text("To check", style = MaterialTheme.typography.labelMedium, color = Tone.Amber.ink)
                                }
                                Text(entry.movement.cents.euros(), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    entries.firstOrNull { it.movement.id == selected }?.let { entry ->
        EntrySheet(
            entry, onDismiss = { selected = null },
            onChoose = { pending = it; selected = null },
            onBill = { bill = entry.toBill(); selected = null },
        )
    }
    bill?.let { draft ->
        BillSheet(draft, onDismiss = { bill = null }, onSave = {
            money.saveBill(it)
            bill = null
        })
    }
}

@Composable
private fun EntrySheet(entry: Entry, onDismiss: () -> Unit, onChoose: (Choice) -> Unit, onBill: () -> Unit) {
    val movement = entry.movement
    var always by rememberSaveable(movement.id) { mutableStateOf(entry.forMerchant()) }
    MoneySheet(onDismiss) {
        Text(movement.cents.euros(), style = MaterialTheme.typography.headlineMedium)
        Text(movement.text)
        Detail("${movement.date.full()} · ${movement.account.title}")
        if (movement.cents < 0) FilledTonalButton(onClick = onBill) { Text("This comes back") }
        if (entry.canRemember()) {
            Row(
                Modifier.fillMaxWidth().toggleable(always, role = Role.Switch) { always = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Always for ${entry.merchant}", Modifier.weight(1f).padding(end = 8.dp))
                Switch(always, onCheckedChange = null)
            }
        }
        Group.entries.forEach { group ->
            val title = when (group) {
                Group.FLEXIBLE -> "Flexible spending"
                Group.FIXED -> "Bills"
                Group.INCOME -> "Income"
                Group.OWN -> "Your own money"
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Category.entries.filter { it.group == group }.forEach { category ->
                    ChoiceChip(category == entry.category, { onChoose(Choice(entry, category, always)) }, category.title)
                }
            }
        }
    }
}
