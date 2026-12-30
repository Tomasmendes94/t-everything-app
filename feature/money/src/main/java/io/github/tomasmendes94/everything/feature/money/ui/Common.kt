package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.DateColumn
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.MonthView

/** The figure that a screen is about, in red below zero. It gets smaller when there is no room for it. */
@Composable
internal fun BigAmount(cents: Long) {
    val text = cents.euros()
    BasicText(
        buildAnnotatedString {
            append(text.dropLast(2))
            withStyle(SpanStyle(fontSize = 0.66.em)) { append(text.takeLast(2)) }
        },
        style = MaterialTheme.typography.displayLarge.copy(color = if (cents < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface),
        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 56.sp),
        maxLines = 1,
    )
}

/** An amount at the end of a row. */
@Composable
internal fun Amount(cents: Long, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, text: String = cents.euros()) =
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, softWrap = false)

/** A part of a screen, with a line above it. */
@Composable
internal fun Part(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    Rule()
    content()
}

/** The name of a part, with something about it on the right. */
@Composable
internal fun PartTitle(title: String, about: String? = null, isFigure: Boolean = false) = FlowRow(
    Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.SpaceBetween, Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically,
) {
    Text(title, Modifier.padding(end = 12.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    if (about != null) if (isFigure) Text(about, style = MaterialTheme.typography.titleMedium) else Detail(about)
}

@Composable
internal fun Bar(value: Long, total: Long, tone: Tone) {
    val fraction = if (total > 0) (value.toFloat() / total).coerceIn(0f, 1f) else if (value > 0) 1f else 0f
    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.fillMaxWidth(fraction).height(5.dp).background(tone.strong))
    }
}

/** [end] is what you can do about it. */
@Composable
internal fun Warning(text: String, tone: Tone = Tone.Warn, end: @Composable () -> Unit = {}) = Note(tone) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        TIcon(TIcons.Warning, "Warning", tint = tone.ink)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = tone.ink)
        end()
    }
}

/** What was spent on [category], next to what is usual when that is known. The bar is a part of the [biggest]. */
@Composable
internal fun CategoryRow(category: Category, spent: Long, usual: Long?, running: Boolean, biggest: Long, onClick: () -> Unit) = TRow(onClick) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row {
            Text(category.title, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
            Amount(spent)
        }
        Usual(spent, usual, running)
        Box(Modifier.padding(top = 2.dp)) { Bar(spent, biggest, if (usual != null && spent > usual) Tone.Warn else Tone.Navy) }
    }
}

/** Nothing while it is not known. */
@Composable
internal fun Usual(spent: Long, usual: Long?, running: Boolean) {
    if (usual == null) return
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Detail(usualText(usual, running))
        fromUsual(spent, usual, running)?.let { Tag(it, if (spent > usual) Tone.Warn else Tone.Plain) }
    }
}

@Composable
internal fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Should have been paid already. */
@Composable
internal fun Late(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    TIcon(TIcons.Warning, null, Modifier.size(18.dp), tint = Tone.Warn.ink)
    Text(text, style = MaterialTheme.typography.labelMedium, color = Tone.Warn.ink)
}

@Composable
internal fun DueRow(due: Due, line: Boolean, detail: String = due.bill.account.title, amount: Boolean = true, onClick: (() -> Unit)? = null) = TRow(onClick, line = line) {
    DateColumn(due.date.short())
    Column(Modifier.weight(1f)) {
        Text(due.bill.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (due.state == DueState.OVERDUE) Late("Overdue · ${due.bill.account.title}") else Detail(detail)
    }
    if (amount) Amount(due.paidBy?.cents?.let { -it } ?: due.bill.cents)
}

/** One figure of a few under each other. */
@Composable
internal fun FigureRow(label: String, cents: Long, color: Color = LocalContentColor.current) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
    Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
    Amount(cents, color = color)
}

/** Where a list of payments or shops goes: as wide as a form, with its rows right under each other. */
@Composable
internal fun RowList(content: LazyListScope.() -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(horizontal = GUTTER, vertical = 12.dp), content = content)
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
