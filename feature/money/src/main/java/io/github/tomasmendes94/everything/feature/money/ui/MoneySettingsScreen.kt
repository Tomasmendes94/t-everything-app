package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.feature.money.bank.BankLink
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Budget
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MoneySettingsScreen(money: Money, banks: List<BankLink>, onBills: () -> Unit, onBack: () -> Unit) {
    val today = rememberToday()
    val budget by money.budget.collectAsStateWithLifecycle(null)
    val bills by money.bills.collectAsStateWithLifecycle(null)
    val month = monthView(money, YearMonth.from(today), today)
    var balance by rememberSaveable { mutableStateOf<Account?>(null) }

    TScreen("Money settings", onBack) {
        Box(Modifier.imePadding()) {
            SheetColumn {
                SectionCard("Monthly spending") {
                    budget?.let { SpendingForm(it, money::saveBudget) } ?: Detail("Loading…")
                }
                Rule()
                SectionCard("Bills") {
                    LabeledRow(bills?.let { if (it.size == 1) "1 bill" else "${it.size} bills" } ?: "Loading…") {
                        LinkButton("Manage", onBills)
                    }
                }
                Rule()
                SectionCard("Balances") {
                    Detail("Trade Republic exports have no balance. Connect it below, or enter the closing balance for a day you know.")
                    if (month == null) Detail("Loading…")
                    else Column {
                        Account.entries.forEach { account ->
                            val state = month.accounts.firstOrNull { it.account == account }
                            val detail = state?.balanceCents?.let { "${it.euros()} · with movements until ${state.until.full()}" } ?: "No balance yet"
                            Rule()
                            LabeledRow(account.title, supporting = detail) { LinkButton("Enter", { balance = account }, goes = false) }
                        }
                    }
                }
                banks.forEach {
                    Rule()
                    BankSection(it, today)
                }
            }
        }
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
    AmountField("Monthly limit", limit, { limit = it }, about = "Bills stay outside your limit. Leave the limit blank to remove it.")
    AmountField("Amount to keep", keep, { keep = it }, about = "This amount stays in your accounts after bills.")
    val valid = (limit.isBlank() || (ceiling != null && ceiling >= 0)) && reserve != null && reserve >= 0
    PrimaryButton(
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
        Text(account.title, style = MaterialTheme.typography.headlineSmall)
        AmountField("Closing balance", text, { text = it }, signed = true)
        DateField("As of", date) { date = it }
        if (date > today) Detail("Choose today or an earlier date.")
        SaveOrCancel(enabled = value != null && date <= today, onDismiss, onSave = { if (value != null) onSave(Balance(account, date, value)) })
    }
}
