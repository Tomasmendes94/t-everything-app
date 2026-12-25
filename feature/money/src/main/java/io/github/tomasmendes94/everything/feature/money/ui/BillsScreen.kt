package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.ComingBack
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.PriceChange
import io.github.tomasmendes94.everything.feature.money.domain.Suggestion
import io.github.tomasmendes94.everything.feature.money.domain.comingBack
import io.github.tomasmendes94.everything.feature.money.domain.nextDue
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Payments that look like bills, to confirm or dismiss, and the bills there are. */
@Composable
internal fun BillsScreen(money: Money, onBack: () -> Unit) {
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val bills by money.bills.collectAsStateWithLifecycle(null)
    val months = everything(money, today)?.months
    val back = comingBack(money, months, today)
    // Everything is worked out again after each answer. Until then what has one must not come back.
    val done = remember { mutableStateListOf<String>() }
    var editing by remember { mutableStateOf<Bill?>(null) }
    var confirming by remember { mutableStateOf<Suggestion?>(null) }
    var pending by rememberPending<Suggestion>(
        snackbar,
        label = { "${it.latest.merchant} is not a bill" },
        save = {
            done += it.id
            money.dismiss(it)
        },
    )
    fun saved(label: String, undo: () -> Unit) {
        snackbar.currentSnackbarData?.dismiss()
        scope.launch { if (snackbar.showSnackbar(label, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo() }
    }

    TScreen("Bills", Tint.Money, onBack, snackbar = snackbar) {
        SheetColumn {
            val list = bills
            if (list == null) {
                Detail("Loading…")
                return@SheetColumn
            }
            if (back == null) Detail("Looking for payments that come back…")
            val suggestions = back?.suggestions.orEmpty().filter { it.id !in done && it.id != pending?.id }
            val (monthly, others) = suggestions.partition { it.every == Every.MONTH }
            listOf("Come back every month" to monthly, "Come back less often" to others).filter { it.second.isNotEmpty() }.forEach { (title, them) ->
                SectionHeader(title)
                them.forEach { one ->
                    SuggestionTile(one, today, onAdd = { confirming = one }, onDismiss = {
                        snackbar.currentSnackbarData?.dismiss()
                        pending = one
                    })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader("Your bills", "Add bill") { editing = Bill(UUID.randomUUID().toString(), "", 0L, Account.CAIXA, today, Every.MONTH) }
                if (list.isEmpty()) Detail("No bills yet. T never adds one by itself.")
                val view = months?.lastOrNull()
                list.forEachIndexed { index, bill ->
                    val due = remember(bill, view, today) { view?.let { nextDue(bill, it, today) } }
                    BillRow(bill, due, back?.changes?.get(bill.id)?.takeIf { it.to != bill.cents }, today, index, list.size, onChange = { editing = bill }) { amount ->
                        money.saveBill(bill.copy(cents = amount))
                        saved("${bill.name} is ${amount.euros()} now") { money.saveBill(bill) }
                    }
                }
            }
        }
    }
    editing?.let { draft ->
        val delete: (() -> Unit)? = if (bills?.any { it.id == draft.id } == true) {
            { money.deleteBill(draft.id); editing = null }
        } else null
        BillSheet(draft, onDismiss = { editing = null }, onSave = { money.saveBill(it); editing = null }, onDelete = delete)
    }
    confirming?.let { one ->
        BillSheet(remember(one) { one.toBill() }, onDismiss = { confirming = null }, onSave = { bill ->
            done += one.id
            money.saveBill(bill)
            confirming = null
            saved("${bill.name} is a bill now") {
                money.deleteBill(bill.id)
                done -= one.id
            }
        })
    }
}

/** Null while loading or signed out. [months] are the history, or the months that the Month tab has. The last one is the current month. */
@Composable
internal fun comingBack(money: Money, months: List<MonthView>?, today: LocalDate): ComingBack? {
    val bills by money.bills.collectAsStateWithLifecycle(null)
    val dismissed by money.dismissed.collectAsStateWithLifecycle(null)
    return produceState<ComingBack?>(null, months, bills, dismissed, today) {
        val all = months ?: return@produceState
        val known = bills ?: return@produceState
        val not = dismissed ?: return@produceState
        value = withContext(Dispatchers.Default) {
            comingBack(all.flatMap { it.entries }, known, not, all.lastOrNull()?.accounts.orEmpty().associate { it.account to it.until }, today)
        }
    }.value
}

@Composable
private fun SuggestionTile(one: Suggestion, today: LocalDate, onAdd: () -> Unit, onDismiss: () -> Unit) = Tile(Modifier.fillMaxWidth()) {
    Row {
        Text(one.latest.merchant, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
        Text(one.cents.euros(), style = MaterialTheme.typography.titleMedium)
    }
    Text(one.why(), style = MaterialTheme.typography.bodyMedium)
    Detail(one.lastPaid(today))
    one.change?.takeIf { it.up }?.let { Text(it.wentUp(today), style = MaterialTheme.typography.bodyMedium, color = Tone.Orange.ink) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onAdd) { Text("Add as bill") }
        TextButton(onClick = onDismiss) { Text("Not a bill") }
    }
}

@Composable
private fun BillRow(bill: Bill, due: Due?, change: PriceChange?, today: LocalDate, index: Int, count: Int, onChange: () -> Unit, onAmount: (Long) -> Unit) {
    val color = if (due?.state == DueState.OVERDUE) Tone.Amber.soft else MaterialTheme.colorScheme.surfaceContainer
    GroupRow(groupShape(index, count), onChange, color = color) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row {
                Text(bill.name, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
                Text(bill.cents.euros(), style = MaterialTheme.typography.titleMedium)
            }
            Detail("${bill.every.title} · ${bill.account.title}")
            if (due != null) Detail(due.whenDue(today))
            if (change != null) {
                if (change.up) Text(change.wentUp(today), style = MaterialTheme.typography.bodyMedium, color = Tone.Orange.ink)
                else Detail("Now ${change.to.euros()}")
                FilledTonalButton(onClick = { onAmount(change.to) }) { Text("Change to ${change.to.euros()}") }
            }
        }
    }
}
