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
fun TodayMoney(money: Money, onOpen: (MoneyTab) -> Unit) {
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
        val soon = view.soon.ifEmpty { listOfNotNull(view.dues.filter { it.state != DueState.PAID }.minByOrNull { it.date }) }
        val warning = view.warnings().firstOrNull()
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
                    if (left != null) {
                        Text(left.euros(whole = true), style = MaterialTheme.typography.headlineMedium, color = if (left < 0) Tone.Orange.ink else Tone.Teal.ink)
                        Detail(if (left < 0) "Short this month" else "Left this month")
                    } else Detail("Set a monthly limit")
                }
            }
            view.limitCents?.let { Bar(view.spentCents, it, Tone.Orange, thin = true) }
            soon.take(FEW).forEach { DueLine(it) }
            if (soon.size > FEW) Detail("${soon.size - FEW} more in the next $SOON_DAYS days")
            if (warning != null) Warning(warning)
        }
    }
}

/** More bills than this do not fit on the Today screen. */
private const val FEW = 3
