package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.feature.money.bank.BankLink
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Budget
import io.github.tomasmendes94.everything.feature.money.domain.Every
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@Composable
fun MoneySettingsScreen(money: Money, bank: BankLink, onBack: () -> Unit) {
    val today = rememberToday()
    val budget by money.budget.collectAsStateWithLifecycle(null)
    val bills by money.bills.collectAsStateWithLifecycle(null)
    val month = monthView(money, YearMonth.from(today), today)
    var editing by remember { mutableStateOf<Bill?>(null) }
    var balance by rememberSaveable { mutableStateOf<Account?>(null) }

    TScreen("Money settings", Tint.Money, onBack) {
        Box(Modifier.imePadding()) {
            SheetColumn {
                SectionCard("Monthly spending") {
                    budget?.let { SpendingForm(it, money::saveBudget) } ?: Detail("Loading…")
                }
                SectionCard("Bills") {
                    val list = bills
                    if (list == null) Detail("Loading…")
                    else {
                        list.forEach { bill ->
                            LabeledRow(bill.name, supporting = "${bill.cents.euros()} · ${bill.every.title} · ${bill.account.title}") {
                                TextButton(onClick = { editing = bill }) { Text("Change") }
                            }
                        }
                        FilledTonalButton(onClick = {
                            editing = Bill(UUID.randomUUID().toString(), "", 0L, Account.CAIXA, today, Every.MONTH)
                        }) { Text("Add bill") }
                    }
                }
                SectionCard("Balances") {
                    Detail("Trade Republic exports have no balance. Enter the closing balance for a day you know.")
                    if (month == null) Detail("Loading…")
                    else Account.entries.forEach { account ->
                        val state = month.accounts.firstOrNull { it.account == account }
                        val detail = state?.balanceCents?.let { "${it.euros()} · with movements until ${state.until.full()}" } ?: "No balance yet"
                        LabeledRow(account.title, supporting = detail) {
                            TextButton(onClick = { balance = account }) { Text("Enter") }
                        }
                    }
                }
                CaixaSection(bank, today)
            }
        }
    }
    editing?.let { draft ->
        val delete: (() -> Unit)? = if (bills?.any { it.id == draft.id } == true) {
            { money.deleteBill(draft.id); editing = null }
        } else null
        BillSheet(draft, onDismiss = { editing = null }, onSave = { money.saveBill(it); editing = null }, onDelete = delete)
    }
    balance?.let { account ->
        BalanceSheet(account, today, onDismiss = { balance = null }, onSave = { money.saveBalance(it); balance = null })
    }
}

@Composable
private fun SpendingForm(budget: Budget, save: (Budget) -> Unit) {
    var limit by rememberSaveable(budget.limitCents) { mutableStateOf(budget.limitCents?.amountInput().orEmpty()) }
    var keep by rememberSaveable(budget.keepCents) { mutableStateOf(budget.keepCents.amountInput()) }
    val ceiling = cents(limit)
    val reserve = cents(keep)
    Detail("Bills stay outside your limit. Leave the limit blank to remove it.")
    AmountField("Monthly limit", limit, { limit = it })
    AmountField("Amount to keep", keep, { keep = it })
    Detail("This amount stays in your accounts after bills.")
    val valid = (limit.isBlank() || (ceiling != null && ceiling >= 0)) && reserve != null && reserve >= 0
    Button(
        onClick = { if (reserve != null) save(Budget(ceiling, reserve)) },
        enabled = valid && (budget.limitCents != ceiling || budget.keepCents != reserve),
    ) { Text("Save") }
}

@Composable
private fun BalanceSheet(account: Account, today: LocalDate, onDismiss: () -> Unit, onSave: (Balance) -> Unit) {
    var date by rememberSaveable { mutableStateOf(today) }
    var text by rememberSaveable { mutableStateOf("") }
    val value = cents(text)
    MoneySheet(onDismiss) {
        Text(account.title, style = MaterialTheme.typography.titleLarge)
        AmountField("Closing balance", text, { text = it }, signed = true)
        DateButton("As of", date) { date = it }
        if (date > today) Detail("Choose today or an earlier date.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = value != null && date <= today,
                onClick = { if (value != null) onSave(Balance(account, date, value)) },
            ) { Text("Save") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    }
}
