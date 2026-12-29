package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.MonthView

@Composable
internal fun BigAmount(cents: Long, tone: Tone) {
    BasicText(
        cents.euros(whole = true),
        style = MaterialTheme.typography.displayMedium.copy(color = tone.ink),
        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 44.sp),
        maxLines = 1,
    )
}

@Composable
internal fun Bar(value: Long, total: Long, tone: Tone, thin: Boolean = false) {
    val fraction = if (total > 0) (value.toFloat() / total).coerceIn(0f, 1f) else if (value > 0) 1f else 0f
    val height = if (thin) 5.dp else 10.dp
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(tone.soft)) {
        Box(Modifier.fillMaxWidth(fraction).height(height).background(tone.strong, CircleShape))
    }
}

@Composable
internal fun Warning(text: String) {
    Tile(Modifier.fillMaxWidth(), color = Tone.Amber.soft) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, "Warning", Modifier.size(20.dp), tint = Tone.Amber.ink)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Tone.Amber.ink)
        }
    }
}

/** Nothing while it is not known. */
@Composable
internal fun Usual(spent: Long, usual: Long?, running: Boolean) {
    if (usual == null) return
    val color = if (spent > usual) Tone.Orange.ink else MaterialTheme.colorScheme.onSurfaceVariant
    Text(usualText(spent, usual, running), style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
internal fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun DueLine(due: Due, amount: Boolean = true) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) {
        Text(due.bill.name, style = MaterialTheme.typography.bodyLarge)
        Detail(due.detail())
    }
    if (amount) Text(due.bill.cents.euros(), style = MaterialTheme.typography.titleMedium)
}

internal fun MonthView.warnings(amounts: Boolean = true) = buildList {
    for (state in accounts) {
        state.shortCents?.let { add("${state.account.title} is ${if (amounts) (-it).euros() + " " else ""}short for bills.") }
    }
    for (state in accounts) {
        if (state.stale) add("${state.account.title}: nothing after ${state.until.short()}.")
        else if (state.balanceCents == null) add("${state.account.title}: add a balance in settings to check available cash.")
    }
}

internal fun Due.detail() = when (state) {
    DueState.PAID -> "Paid ${(paidBy?.date ?: date).short()}"
    DueState.DUE -> "Due ${date.short()}"
    DueState.OVERDUE -> "Overdue since ${date.short()}"
} + " · ${bill.account.title}"
