package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ControlShape
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.shops
import io.github.tomasmendes94.everything.feature.money.domain.usual
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Spending and income per month, or one category, in a period that you choose, with the figures of the month that you tap. */
@Composable
internal fun TrendsScreen(money: Money, start: YearMonth?, onShop: (String) -> Unit, onBack: () -> Unit) {
    val today = rememberToday()
    var selected by rememberSaveable { mutableStateOf(start) }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    // Null until you choose one.
    var from by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var to by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    val all = everything(money, today)
    val months = remember(all, from, to, start) { all?.months?.takeIf { it.isNotEmpty() }?.let { period(it, from, to, start) } }
    TScreen("Over time", onBack, subtitle = months?.let { span(it.first().month, it.last().month) }) {
        SheetColumn {
            if (all == null) {
                Detail("Loading…")
            } else if (months == null) {
                Text("No movements yet", style = MaterialTheme.typography.titleLarge)
                Detail("Add an export or connect Caixa to see your months here.")
            } else {
                val view = months.firstOrNull { it.month == selected } ?: months.last()
                Trends(
                    all, months, view, today, category, onFrom = { from = it }, onTo = { to = it },
                    onMonth = { selected = it }, onCategory = { category = it }, onShop,
                )
            }
        }
    }
}

@Composable
private fun Trends(
    all: Everything, months: List<MonthView>, view: MonthView, today: LocalDate, category: Category?,
    onFrom: (YearMonth) -> Unit, onTo: (YearMonth) -> Unit, onMonth: (YearMonth) -> Unit, onCategory: (Category?) -> Unit, onShop: (String) -> Unit,
) {
    val running = view.month == YearMonth.from(today)
    val usual = remember(all, view, today) { usual(view, all.months, all.starts, today) }
    val first = months.first().month
    val last = months.last().month
    Filters(all, category, first, last, onCategory, onFrom, onTo)
    Column(Modifier.fillMaxWidth()) {
        Text(view.month.title() + if (running) ", so far" else "", Modifier.padding(bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (category == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Figure("Spending", view.allSpentCents, Tone.Navy, "${view.spentCents.euros()} + bills ${view.fixedCents.euros()}")
                Figure("Income", view.incomeCents, Tone.Good, "Net ${(view.incomeCents - view.allSpentCents).signed()}")
            }
        } else {
            Figure(category.title, view.spent(category), Tone.Navy)
            Usual(view.spent(category), usual[category], running)
        }
        // Another period opens at the selected month again.
        key(first, last) {
            MonthChart(
                months.map { it.month },
                if (category == null) spendingAndIncome(months) else listOf(Bars(category.title, Tone.Navy, months.map { it.spent(category) })),
                view.month, onMonth, Modifier.padding(top = 12.dp),
            )
        }
        // Only when the chart has months in which an account was not there yet.
        if (all.starts.values.any { it > first.atDay(1) }) Coverage(all.starts)
    }

    if (category == null) {
        val categories = (view.byCategory + view.fixedByCategory).sortedByDescending { it.second }
        Part {
            PartTitle("Categories", COMPARED.takeIf { usual.isNotEmpty() })
            if (categories.isEmpty()) Detail("No spending in ${view.month.title()}.")
            val biggest = categories.firstOrNull()?.second ?: 0L
            categories.forEach { (one, cents) -> CategoryRow(one, cents, usual[one], running, biggest) { onCategory(one) } }
        }
    }

    val shops = remember(view, category) { shops(view.entries.filter { category == null || view.categoryOf(it) == category }).take(MOST) }
    Part {
        PartTitle("Most spent at")
        if (shops.isEmpty()) Detail("No payments in ${view.month.title()}.")
        shops.forEach { ShopRow(it) { onShop(it.key) } }
    }
}

/** What the chart shows: one category, or everything. And for which months. */
@Composable
private fun Filters(
    all: Everything, category: Category?, first: YearMonth, last: YearMonth, onCategory: (Category?) -> Unit, onFrom: (YearMonth) -> Unit, onTo: (YearMonth) -> Unit,
) {
    var showing by remember { mutableStateOf(false) }
    var timing by rememberSaveable { mutableStateOf(false) }
    val choices = remember(all) { listOf(null) + Category.entries.filter { one -> all.months.any { it.spent(one) != 0L } } }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1.3f)) {
            Filter("Show", category.name) { showing = true }
            DropdownMenu(showing, { showing = false }, Modifier.heightIn(max = 320.dp)) {
                choices.forEach { one ->
                    DropdownMenuItem(text = { Text(one.name) }, onClick = {
                        onCategory(one)
                        showing = false
                    })
                }
            }
        }
        Box(Modifier.weight(1f)) { Filter("Period", span(first, last)) { timing = true } }
    }
    if (timing) MoneySheet({ timing = false }) {
        val newestFirst = remember(all) { all.months.map { it.month }.asReversed() }
        Text("Period", style = MaterialTheme.typography.headlineSmall)
        DropdownSelector("From", first, newestFirst.filter { it <= last }, { it.format(MONTH) }, onFrom)
        DropdownSelector("To", last, newestFirst.filter { it >= first }, { it.format(MONTH) }, onTo)
        PrimaryButton(onClick = { timing = false }) { Text("Done") }
    }
}

private val Category?.name get() = this?.title ?: "All spending and income"

@Composable
private fun Filter(label: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxSize().clip(ControlShape).border(1.dp, MaterialTheme.colorScheme.outline, ControlShape).clickable(role = Role.DropdownList, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 6.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
    TIcon(TIcons.Down, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
}

/** From when the accounts are in the chart. What that does to the months before it is there when you ask for it. */
@Composable
private fun Coverage(starts: Map<Account, LocalDate>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val missing = missingText(starts)
    Column(Modifier.padding(top = 6.dp)) {
        Detail(startsText(starts))
        if (missing != null) if (open) Detail(missing) else LinkButton("What is missing", { open = true }, goes = false)
    }
}

@Composable
private fun Figure(label: String, cents: Long, tone: Tone, detail: String? = null) = Column {
    Detail(label)
    Text(cents.euros(), style = MaterialTheme.typography.headlineMedium, color = tone.ink)
    detail?.let { Detail(it) }
}

internal fun spendingAndIncome(months: List<MonthView>) = listOf(
    Bars("Spending", Tone.Navy, months.map { it.allSpentCents }),
    Bars("Income", Tone.Good, months.map { it.incomeCents }),
)

/**
 * The months of [all], oldest first, that the chart shows. Until you choose, the last [YEAR]: one big payment years ago would
 * flatten all the others. [open] is the month that you came for, so it is always in it.
 */
internal fun period(all: List<MonthView>, from: YearMonth?, to: YearMonth?, open: YearMonth?): List<MonthView> {
    val last = to ?: all.last().month
    val first = from ?: all.last().month.minusMonths(YEAR - 1).let { if (open != null && open < it) open else it }
    return all.filter { it.month in first..last }
}

/** The year once when it is the same. */
internal fun span(first: YearMonth, last: YearMonth): String =
    if (first == last) last.format(MONTH) else first.format(if (first.year == last.year) NAME else MONTH) + " – " + last.format(MONTH)

/** What "usually" is, see [usual]. */
internal const val COMPARED = "vs 6-month median"

private const val YEAR = 12L
private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val NAME = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/** How many shops of a month are shown. */
private const val MOST = 10
