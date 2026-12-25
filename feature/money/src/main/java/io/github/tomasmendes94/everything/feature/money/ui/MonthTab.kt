package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.bank.BankState
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.Group
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun MonthTab(
    view: MonthView?,
    today: LocalDate,
    connection: BankState?,
    stepper: @Composable () -> Unit,
    onSettings: () -> Unit,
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
            Tile(Modifier.fillMaxWidth(), onClick = onSettings, color = Tone.Teal.soft) {
                Text("Set a monthly limit", style = MaterialTheme.typography.titleLarge, color = Tone.Teal.ink)
                Text("See what’s left to spend after bills.", color = Tone.Teal.ink)
                if (view.entries.isNotEmpty()) Text("Spent so far · ${view.spentCents.euros()}")
            }
        } else {
            Spending(view, view.leftCents)
        }
        if (current) {
            val warnings = view.warnings()
            if (warnings.isNotEmpty()) Warning(warnings.joinToString("\n"))
            if (view.entries.isEmpty() && view.accounts.isEmpty()) {
                Tile(Modifier.fillMaxWidth()) {
                    when (connection) {
                        null -> Detail("Checking Caixa connection…")
                        BankState.NotConnected -> TextButton(onClick = onSettings) { Text("Connect Caixa in settings") }
                        is BankState.Connected -> Detail("Caixa connected. Update now in settings.")
                    }
                    Text("Or share an export with T:")
                    Text("Caixa: on the website, Saldos e movimentos, the Excel button.")
                    Text("Trade Republic: Profile, Statements, Transaction export.")
                }
                if (view.dues.isEmpty()) return@SheetColumn
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionHeader("Bills", "Manage", onSettings)
            if (view.dues.isEmpty()) Detail("No bills scheduled this month.")
            view.dues.forEachIndexed { index, due ->
                val color = if (due.state == DueState.OVERDUE) Tone.Amber.soft else MaterialTheme.colorScheme.surfaceContainer
                GroupRow(groupShape(index, view.dues.size), onClick = null, color = color) {
                    TwoLines(due.bill.name, due.detail(), maxLines = 2)
                    Text((due.paidBy?.cents?.let { -it } ?: due.bill.cents).euros(), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionHeader("Spending")
            if (view.byCategory.isEmpty()) Detail("No spending this month.")
            val biggest = view.byCategory.maxOfOrNull { it.second } ?: 0L
            view.byCategory.forEachIndexed { index, (category, spent) ->
                GroupRow(groupShape(index, view.byCategory.size), { onCategory(category) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row {
                            Text(category.title, Modifier.weight(1f).padding(end = 8.dp))
                            Text(spent.euros(), style = MaterialTheme.typography.titleMedium)
                        }
                        if (category.group == Group.FIXED) Detail("Outside the monthly limit")
                        Bar(spent, biggest, Tone.Orange, thin = true)
                    }
                }
            }
        }
        Tile(Modifier.fillMaxWidth()) {
            Row {
                Text("Bills and subscriptions", Modifier.weight(1f))
                Text(view.fixedCents.euros(), style = MaterialTheme.typography.titleMedium)
            }
            Row {
                Text("Income", Modifier.weight(1f))
                Text(view.incomeCents.euros(), style = MaterialTheme.typography.titleMedium, color = Tone.Teal.ink)
            }
            Row {
                Text("Invested", Modifier.weight(1f))
                Text(view.investedCents.euros(), style = MaterialTheme.typography.titleMedium, color = Tone.Violet.ink)
            }
        }
    }
}

@Composable
private fun Spending(view: MonthView, left: Long) {
    val limit = view.limitCents ?: return
    Tile(Modifier.fillMaxWidth()) {
        val label = when {
            left >= 0 -> "Left to spend"
            view.leftByCash -> "Cash shortfall"
            else -> "Over the limit"
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
        BigAmount(left, if (left < 0) Tone.Orange else Tone.Teal)
        if (view.leftByCash) Detail("Cash after bills and the amount you keep")
        Bar(view.spentCents, limit, Tone.Orange)
        Text("${view.spentCents.euros()} spent of ${limit.euros()}", style = MaterialTheme.typography.bodyMedium, color = Tone.Orange.ink)
    }
}
