package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.SOON_DAYS
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TodayMoney(money: Money, amounts: Boolean, bar: Boolean, bills: Int, onOpen: (MoneyTab) -> Unit) {
    val today = rememberToday()
    val view = monthView(money, YearMonth.from(today), today)
    val open = { onOpen(MoneyTab.MONTH) }
    Column {
        SectionHeader("Money", today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH), onAction = open)
        if (view == null) {
            Detail("Loading…")
            return@Column
        }
        // Nothing in the next days: then the next one of this month.
        val soon = if (bills == 0) emptyList() else view.soon.ifEmpty { listOfNotNull(view.dues.filter { it.state != DueState.PAID }.minByOrNull { it.date }) }
        val warning = view.warnings(amounts).firstOrNull()
        val left = view.leftCents
        Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(bottom = 8.dp)) {
            FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.padding(end = 12.dp)) {
                    if (left == null) Text(if (soon.isEmpty() && warning == null) "Set a monthly limit to see what’s left" else "Set a monthly limit", style = MaterialTheme.typography.titleMedium)
                    else if (!amounts) Text(if (left < 0) "Short this month" else "Within the limit", style = MaterialTheme.typography.titleMedium)
                    else {
                        Text(left.euros(), style = MaterialTheme.typography.headlineMedium, color = if (left < 0) MaterialTheme.colorScheme.error else LocalContentColor.current)
                        Detail(if (left < 0) "Short this month" else "Left this month")
                    }
                }
                soon.firstOrNull()?.let { due ->
                    Column(horizontalAlignment = Alignment.End) {
                        Detail(due.bill.name + if (amounts) " · ${due.bill.cents.euros()}" else "")
                        if (due.state == DueState.OVERDUE) Late(due.whenDue(today)) else Detail(due.whenDue(today))
                    }
                }
            }
            if (bar) view.limitCents?.let { LimitScale(view.spentCents, it) }
            soon.take(bills).drop(1).forEach { DueRow(it, line = true, amount = amounts) }
            if (soon.size > bills) Detail("${soon.size - bills} more in the next $SOON_DAYS days")
            if (warning != null) Box(Modifier.padding(top = 8.dp)) { Warning(warning) }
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
        due != null -> Line("${due.bill.name} · ${due.detail()}", isNeeded = true)
        left == null -> Line("Set a monthly limit")
        !amounts -> Line(if (left < 0) "Short this month" else "Within the limit")
        else -> Line("${left.euros()} " + if (left < 0) "short this month" else "left this month")
    }
}
