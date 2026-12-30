package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.DateColumn
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Group
import io.github.tomasmendes94.everything.feature.money.domain.merchantKey
import java.time.LocalDate

// What every list of payments has: its rows, the sheet of one payment, and undo.

/** The change that waits until "Undo" is gone. */
@Composable
internal fun <T : Any> rememberPending(snackbar: SnackbarHostState, label: (T) -> String, save: (T) -> Unit): MutableState<T?> {
    val pending = remember { mutableStateOf<T?>(null) }
    // Undo must also restore an unknown category or a previous merchant rule. Neither
    // can be recreated with choose(), so wait for the snackbar before writing.
    LaunchedEffect(pending.value) {
        val change = pending.value ?: return@LaunchedEffect
        var undo = false
        try {
            undo = snackbar.showSnackbar(label(change), "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        } finally {
            if (!undo) save(change)
            if (pending.value === change) pending.value = null
        }
    }
    return pending
}

@Composable
internal fun rememberPendingChoice(money: Money, snackbar: SnackbarHostState): MutableState<Choice?> = rememberPending(
    snackbar,
    label = { if (it.always) "${it.category.title} for ${it.entry.merchant}" else it.category.title },
    save = { money.choose(it.entry, it.category, it.always) },
)

@Composable
internal fun EntryRow(entry: Entry, today: LocalDate, title: String, detail: String, onClick: () -> Unit) = TRow(onClick) {
    val cents = entry.movement.cents
    DateColumn(entry.movement.date.column(today), 54.dp, MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (entry.unsure) FlowRow {
            Detail("$detail · ")
            Tag("To check", Tone.Warn)
        } else Detail(detail)
    }
    Amount(cents, color = if (cents > 0 && entry.category.group == Group.INCOME) Tone.Good.ink else LocalContentColor.current, text = cents.signed())
}

/** The sheet of [entry], and the one for a bill made from it. [onShop] gets a [merchantKey]; null when you are already there. */
@Composable
internal fun EntrySheets(money: Money, entry: Entry?, onDismiss: () -> Unit, onChoose: (Choice) -> Unit, onShop: ((String) -> Unit)?) {
    var bill by remember { mutableStateOf<Bill?>(null) }
    if (entry != null) {
        EntrySheet(
            entry, onDismiss,
            onChoose = { onChoose(it); onDismiss() },
            onBill = { bill = entry.toBill(); onDismiss() },
            onShop = onShop?.takeIf { entry.hasShop() }?.let { open -> { onDismiss(); open(merchantKey(entry.movement.text)) } },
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
private fun EntrySheet(entry: Entry, onDismiss: () -> Unit, onChoose: (Choice) -> Unit, onBill: () -> Unit, onShop: (() -> Unit)?) {
    val movement = entry.movement
    var always by rememberSaveable(movement.id) { mutableStateOf(entry.forMerchant()) }
    MoneySheet(onDismiss) {
        Column {
            Text(movement.cents.euros(), style = MaterialTheme.typography.headlineMedium)
            Text(movement.text)
            Detail("${movement.date.full()} · ${movement.account.title}")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onShop != null) SecondButton(onClick = onShop) { Text("All payments at ${entry.merchant}") }
            if (movement.cents < 0) SecondButton(onClick = onBill) { Text("This comes back") }
        }
        if (entry.canRemember()) {
            Column {
                Rule()
                LabeledRow("Always for ${entry.merchant}", Modifier.toggleable(always, role = Role.Switch) { always = it }) { Switch(always, onCheckedChange = null) }
                Rule()
            }
        }
        CategoryChoice(entry.category) { onChoose(Choice(entry, it, always)) }
    }
}

@Composable
internal fun CategoryChoice(selected: Category?, onChoose: (Category) -> Unit) = Group.entries.forEach { group ->
    val title = when (group) {
        Group.FLEXIBLE -> "Flexible spending"
        Group.FIXED -> "Bills"
        Group.INCOME -> "Income"
        Group.OWN -> "Your own money"
    }
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Category.entries.filter { it.group == group }.forEach { category ->
                ChoiceChip(category == selected, { onChoose(category) }, category.title)
            }
        }
    }
}
