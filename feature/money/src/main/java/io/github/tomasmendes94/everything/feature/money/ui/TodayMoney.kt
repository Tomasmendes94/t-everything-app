package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.R
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.SOON_DAYS
import java.time.YearMonth

@Composable
fun TodayMoney(money: Money, amounts: Boolean, bar: Boolean, bills: Int, onOpen: (MoneyTab) -> Unit) {
    val today = rememberToday()
    val view = monthView(money, YearMonth.from(today), today)
    val open = { onOpen(MoneyTab.MONTH) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader("Money", "Open", open)
        if (view == null) {
            Detail("Loading…")
            return@Column
        }
        // Nothing in the next days: then the next one of this month.
        val soon = if (bills == 0) emptyList() else view.soon.ifEmpty { listOfNotNull(view.dues.filter { it.state != DueState.PAID }.minByOrNull { it.date }) }
        val warning = view.warnings(amounts).firstOrNull()
        if (view.leftCents == null && soon.isEmpty() && warning == null) {
            GroupRow(groupShape(0, 1), open) {
                IconBadge(painterResource(R.drawable.ic_wallet), Tone.Teal)
                Text("Set a monthly limit to see what’s left", Modifier.weight(1f))
            }
            return@Column
        }
        Tile(Modifier.fillMaxWidth(), onClick = open) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(painterResource(R.drawable.ic_wallet), Tone.Teal)
                Column {
                    val left = view.leftCents
                    if (left != null && !amounts) Text(if (left < 0) "Short this month" else "Within the limit", style = MaterialTheme.typography.titleMedium)
                    else if (left != null) {
                        Text(left.euros(whole = true), style = MaterialTheme.typography.headlineMedium, color = if (left < 0) Tone.Orange.ink else Tone.Teal.ink)
                        Detail(if (left < 0) "Short this month" else "Left this month")
                    } else Detail("Set a monthly limit")
                }
            }
            if (bar) view.limitCents?.let { Bar(view.spentCents, it, Tone.Orange, thin = true) }
            soon.take(bills).forEach { DueLine(it, amounts) }
            if (soon.size > bills) Detail("${soon.size - bills} more in the next $SOON_DAYS days")
            if (warning != null) Warning(warning)
        }
    }
}

@Composable
internal fun moneyLine(money: Money, amounts: Boolean): Line? {
    val today = rememberToday()
    val view = monthView(money, YearMonth.from(today), today) ?: return null
    val left = view.leftCents
    val warning = view.warnings(amounts).firstOrNull()
    val due = view.soon.firstOrNull()
    return when {
        warning != null -> Line(warning, isNeeded = true)
        due != null -> Line("${due.bill.name}: ${due.detail()}", isNeeded = true)
        left == null -> Line("Set a monthly limit")
        !amounts -> Line(if (left < 0) "Short this month" else "Within the limit")
        else -> Line("${left.euros(whole = true)} " + if (left < 0) "short this month" else "left this month")
    }
}
