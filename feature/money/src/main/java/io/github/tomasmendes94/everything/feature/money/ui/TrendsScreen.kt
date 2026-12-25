package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.money.data.Money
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
    TScreen("Over time", Tint.Money, onBack) {
        SheetColumn {
            if (all == null) {
                Detail("Loading…")
            } else if (all.months.isEmpty()) {
                Text("No movements yet", style = MaterialTheme.typography.titleLarge)
                Detail("Add an export or connect Caixa to see your months here.")
            } else {
                val months = remember(all, from, to, start) { period(all.months, from, to, start) }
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
    val choices = remember(all) {
        listOf(Show(null)) + Category.entries.filter { one -> all.months.any { it.spent(one) != 0L } }.map(::Show)
    }
    DropdownSelector("Show", Show(category), choices, Show::title, { onCategory(it.category) })
    val first = months.first().month
    val last = months.last().month
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val newestFirst = remember(all) { all.months.map { it.month }.asReversed() }
        DropdownSelector("From", first, newestFirst.filter { it <= last }, { it.format(MONTH) }, onFrom, Modifier.weight(1f))
        DropdownSelector("To", last, newestFirst.filter { it >= first }, { it.format(MONTH) }, onTo, Modifier.weight(1f))
    }
    Tile(Modifier.fillMaxWidth()) {
        Text(view.month.title() + if (running) ", so far" else "", style = MaterialTheme.typography.titleMedium)
        if (category == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Figure("Spending", view.allSpentCents, Tone.Orange)
                Figure("Income", view.incomeCents, Tone.Teal)
            }
            Detail("Flexible ${view.spentCents.euros()} · Bills and subscriptions ${view.fixedCents.euros()}")
        } else {
            Figure(category.title, view.spent(category), Tone.Orange)
            Usual(view.spent(category), usual[category], running)
        }
        // Another period opens at the selected month again.
        key(first, last) {
            MonthChart(
                months.map { it.month },
                if (category == null) spendingAndIncome(months) else listOf(Bars(category.title, Tone.Orange, months.map { it.spent(category) })),
                view.month, onMonth, Modifier.padding(top = 8.dp),
            )
        }
        // Only when the chart has months in which an account was not there yet.
        if (all.starts.values.any { it > first.atDay(1) }) Detail(startsText(all.starts))
    }

    if (category == null) {
        val categories = (view.byCategory + view.fixedByCategory).sortedByDescending { it.second }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionHeader("Categories")
            if (categories.isEmpty()) Detail("No spending in ${view.month.title()}.")
            categories.forEachIndexed { index, (one, cents) ->
                GroupRow(groupShape(index, categories.size), { onCategory(one) }) {
                    Column {
                        Row {
                            Text(one.title, Modifier.weight(1f).padding(end = 8.dp))
                            Text(cents.euros(), style = MaterialTheme.typography.titleMedium)
                        }
                        Usual(cents, usual[one], running)
                    }
                }
            }
        }
    }

    val shops = remember(view, category) { shops(view.entries.filter { category == null || view.categoryOf(it) == category }).take(MOST) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionHeader("Most spent at")
        if (shops.isEmpty()) Detail("No payments in ${view.month.title()}.")
        shops.forEachIndexed { index, shop ->
            GroupRow(groupShape(index, shops.size), { onShop(shop.key) }) {
                TwoLines(shop.name, payments(shop.payments), maxLines = 2)
                Text(shop.cents.euros(), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** What the chart shows: one category, or everything. */
private data class Show(val category: Category?) {
    val title get() = category?.title ?: "All spending and income"
}

@Composable
private fun Figure(label: String, cents: Long, tone: Tone) = Column {
    Text(label, style = MaterialTheme.typography.labelLarge)
    Text(cents.euros(), style = MaterialTheme.typography.headlineMedium, color = tone.ink)
}

internal fun spendingAndIncome(months: List<MonthView>) = listOf(
    Bars("Spending", Tone.Orange, months.map { it.allSpentCents }),
    Bars("Income", Tone.Teal, months.map { it.incomeCents }),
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

private const val YEAR = 12L
private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** How many shops of a month are shown. */
private const val MOST = 10
