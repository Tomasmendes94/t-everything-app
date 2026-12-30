package io.github.tomasmendes94.everything.feature.money.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.feature.money.bank.BankLink
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.flowOf

enum class MoneyTab(val title: String) { MONTH("Month"), ACTIVITY("Activity"), INVESTMENTS("Investments") }

@Composable
fun MoneyScreen(
    money: Money, bank: BankLink, startTab: MoneyTab, onOpenSettings: () -> Unit,
    onTrends: (YearMonth) -> Unit, onSort: () -> Unit, onBills: () -> Unit, onShop: (String) -> Unit, onBack: () -> Unit,
) {
    var tab by rememberSaveable(startTab) { mutableStateOf(startTab) }
    var offset by rememberSaveable { mutableLongStateOf(0) }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    val today = rememberToday()
    val month = YearMonth.from(today).plusMonths(offset)
    val snackbar = remember { SnackbarHostState() }
    val importer = viewModel<ExportImport>()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importer.read(money, uri)
    }
    fun addExport() = picker.launch(
        arrayOf("text/csv", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel", "text/plain", "application/octet-stream"),
    )

    TScreen(
        "Money", onBack, scene = Scene.MONEY,
        actions = {
            IconAction(TIcons.Settings, "Money settings", onOpenSettings)
        },
        lead = { LinkButton("Add export", ::addExport, goes = false, icon = TIcons.Download, enabled = importer.status !is ImportStatus.Reading) },
        snackbar = snackbar,
        part = tab,
        header = {
            // Keep the longest tab readable on a narrow phone with larger system text.
            val type = MaterialTheme.typography
            val tabs = if (LocalDensity.current.fontScale > 1.1f) type.copy(labelLarge = type.labelLarge.copy(fontSize = 12.sp), bodyMedium = type.bodyMedium.copy(fontSize = 12.sp)) else type
            MaterialTheme(typography = tabs) {
                SegmentedTabs(MoneyTab.entries.map { it.title }, tab.ordinal, onSelect = {
                    category = null
                    tab = MoneyTab.entries[it]
                })
            }
        },
    ) {
        if (tab == MoneyTab.INVESTMENTS) {
            InvestmentsTab(money, today)
        } else {
            val view = monthView(money, month, today)
            val stepper: @Composable () -> Unit = {
                MonthStepper(month, offset, onChange = { offset = it })
            }
            if (tab == MoneyTab.MONTH) {
                val connection by bank.state.collectAsStateWithLifecycle(null)
                // The month itself first: the ones before it would slow it down.
                val shown = view != null
                val recent by key(money, month, today, shown) { remember { if (shown) money.recent(month, today) else flowOf(null) }.collectAsStateWithLifecycle(null) }
                val bills by money.bills.collectAsStateWithLifecycle(null)
                // The months that are read here anyway. The whole history would be read again each time.
                val months = remember(view, recent, offset) { recent?.takeIf { offset == 0L && view != null }?.let { it.months + listOfNotNull(view) } }
                val back = comingBack(money, months, today)
                MonthTab(view, recent, bills.orEmpty(), back.takeIf { offset == 0L }, today, connection, stepper, onOpenSettings, onTrends, onSort, onBills) {
                    category = it
                    tab = MoneyTab.ACTIVITY
                }
            } else {
                ActivityTab(money, view, month, today, category, onClear = { category = null }, stepper, snackbar, onSort, onShop)
            }
        }
        importer.status?.let { ImportSheet(it, onClose = importer::clear) }
    }
}

@Composable
internal fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    return today
}

@Composable
internal fun monthView(money: Money, month: YearMonth, today: LocalDate): MonthView? = key(money, month, today) {
    // Drop the previous month's figures as soon as the heading changes.
    val view by remember { money.month(month, today) }.collectAsStateWithLifecycle(null)
    view
}

@Composable
private fun MonthStepper(month: YearMonth, offset: Long, onChange: (Long) -> Unit) {
    val blue = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (offset != 0L) Modifier.clickable { onChange(0) } else Modifier)) {
            Text(month.title(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            if (offset != 0L) Text("This month", style = MaterialTheme.typography.labelLarge, color = blue)
        }
        IconAction(TIcons.Previous, "Previous month", { onChange(offset - 1) }, tint = blue)
        IconAction(TIcons.Go, "Next month", { onChange(offset + 1) }, Modifier.offset(x = 10.dp), tint = blue)
    }
}
