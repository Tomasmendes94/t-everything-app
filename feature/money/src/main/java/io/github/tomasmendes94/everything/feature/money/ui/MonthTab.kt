package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Scale
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.money.bank.BankState
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.ComingBack
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.Recent
import io.github.tomasmendes94.everything.feature.money.domain.unknown
import io.github.tomasmendes94.everything.feature.money.domain.usual
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun MonthTab(
    view: MonthView?,
    recent: Recent?,
    bills: List<Bill>,
    /** Null while loading, and for another month than the current one. */
    back: ComingBack?,
    today: LocalDate,
    connection: BankState?,
    stepper: @Composable () -> Unit,
    onSettings: () -> Unit,
    onTrends: (YearMonth) -> Unit,
    onSort: () -> Unit,
    onBills: () -> Unit,
    onCategory: (Category) -> Unit,
) {
    SheetColumn {
        stepper()
        if (view == null) {
            Detail("Loading…")
            return@SheetColumn
        }
        val current = view.month == YearMonth.from(today)
        if (view.leftCents == null) {
            Text("See what’s left to spend after bills.")
            if (view.entries.isNotEmpty()) Text("Spent so far · ${view.spentCents.euros()}", style = MaterialTheme.typography.titleMedium)
            PrimaryButton(onClick = onSettings) { Text("Set a monthly limit") }
        } else {
            Spending(view, view.leftCents)
        }
        if (current) {
            val warnings = view.warnings()
            if (warnings.isNotEmpty()) Warning(warnings.joinToString("\n"))
            if (view.entries.isEmpty() && view.accounts.isEmpty()) {
                Part {
                    PartTitle("Your payments")
                    when (connection) {
                        null -> Detail("Checking Caixa connection…")
                        BankState.NotConnected -> LinkButton("Connect Caixa in settings", onSettings)
                        is BankState.Connected -> Detail("Caixa connected. Update now in settings.")
                    }
                    Text("Or share an export with T:", Modifier.padding(top = 8.dp))
                    Text("Caixa: on the website, Saldos e movimentos, the Excel button.")
                    Text("Trade Republic: Profile, Statements, Transaction export.")
                }
                if (view.dues.isEmpty()) return@SheetColumn
            }
        }
        if (view.soon.isNotEmpty()) Part {
            SectionHeader("Due soon", view.soon.sumOf { it.bill.cents }.euros(), onAction = onBills)
            view.soon.forEachIndexed { index, due -> DueRow(due, line = index > 0, onClick = onBills) }
        }
        ComesBack(back, bills, today, onBills)
        val months = recent?.months.orEmpty()
        if (months.isNotEmpty()) Part {
            SectionHeader("Over time", "All months", onAction = { onTrends(view.month) })
            MonthChart((months + view).map { it.month }, spendingAndIncome(months + view), view.month, onTrends)
        }
        if (remember(view, months) { unknown((months + view).flatMap { it.entries }).isNotEmpty() }) {
            TRow(onSort) {
                TwoLines("Sort what T does not know", "Choose a category once for all payments of a shop.", maxLines = 2)
                Go()
            }
        }
        Part {
            SectionHeader("Bills", "Manage", onAction = onBills)
            if (view.dues.isEmpty()) Detail("No bills scheduled this month.")
            view.dues.forEach { due ->
                val state = due.paidBy?.let { "Paid ${it.date.short()}" } ?: "Due"
                DueRow(due, line = true, detail = "$state · ${due.bill.account.title}")
            }
        }
        val usual = remember(view, recent, today) { recent?.let { usual(view, it.months, it.starts, today) }.orEmpty() }
        Part {
            PartTitle("Spending", COMPARED.takeIf { usual.isNotEmpty() })
            if (view.byCategory.isEmpty()) Detail("No spending this month.")
            val biggest = view.byCategory.maxOfOrNull { it.second } ?: 0L
            view.byCategory.forEach { (category, spent) -> CategoryRow(category, spent, usual[category], current, biggest) { onCategory(category) } }
        }
        Part {
            Spacer(Modifier.height(8.dp))
            FigureRow("Bills and subscriptions", view.fixedCents, Tone.Navy.ink)
            FigureRow("Income", view.incomeCents, Tone.Good.ink)
            FigureRow("Invested", view.investedCents)
        }
    }
}

/** What T found in the last months: payments that may be bills, and bills that cost more now. */
@Composable
private fun ComesBack(back: ComingBack?, bills: List<Bill>, today: LocalDate, onBills: () -> Unit) {
    val found = back?.monthly.orEmpty()
    val rises = bills.mapNotNull { bill -> back?.changes?.get(bill.id)?.takeIf { it.up }?.let { bill to it } }
    if (found.isEmpty() && rises.isEmpty()) return
    Column {
        if (found.isNotEmpty()) TRow(onBills) {
            Column(Modifier.weight(1f)) {
                Text(comeBackText(found.size), style = MaterialTheme.typography.titleMedium)
                Detail(found.joinToString(", ") { it.latest.merchant })
                Detail(if (found.size == 1) "Is it a bill?" else "Are they bills?")
            }
            Go()
        }
        rises.forEach { (bill, change) ->
            TRow(onBills) {
                Column(Modifier.weight(1f)) {
                    Text(bill.name, style = MaterialTheme.typography.titleMedium)
                    Text(change.wentUp(today), style = MaterialTheme.typography.labelMedium, color = Tone.Warn.ink)
                }
                Go()
            }
        }
    }
}

@Composable
private fun Spending(view: MonthView, left: Long) {
    val limit = view.limitCents ?: return
    Column(Modifier.fillMaxWidth()) {
        val label = when {
            left >= 0 -> "Left to spend"
            view.leftByCash -> "Cash shortfall"
            else -> "Over the limit"
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
        BigAmount(left)
        if (view.leftByCash) Detail("Cash after bills and the amount you keep")
        LimitScale(view.spentCents, limit)
        FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
            Detail("${view.spentCents.euros()} spent")
            Detail("${limit.euros()} limit")
        }
    }
}

/** What is spent of the limit. */
@Composable
internal fun LimitScale(spent: Long, limit: Long) =
    Scale(if (limit > 0) spent.toFloat() / limit else if (spent > 0) 1f else 0f, if (spent > limit) Tone.Bad else Tone.Navy)
