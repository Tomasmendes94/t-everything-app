package io.github.tomasmendes94.everything.feature.money.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.RoundButton
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.feature.money.bank.BankLink
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class MoneyTab(val title: String) { MONTH("Month"), ACTIVITY("Activity"), INVESTMENTS("Investments") }

@Composable
fun MoneyScreen(money: Money, bank: BankLink, startTab: MoneyTab, onOpenSettings: () -> Unit, onBack: () -> Unit) {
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
        "Money", Tint.Money, onBack,
        actions = {
            TextButton(onClick = ::addExport, enabled = importer.status !is ImportStatus.Reading) { Text("Add export") }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Money settings") }
        },
        snackbar = snackbar,
        header = {
            // Keep the longest tab readable on a narrow phone with larger system text.
            val type = MaterialTheme.typography
            val tabs = if (LocalDensity.current.fontScale > 1.1f) type.copy(labelLarge = type.labelLarge.copy(fontSize = 12.sp)) else type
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
                MonthTab(view, today, connection, stepper, onOpenSettings) {
                    category = it
                    tab = MoneyTab.ACTIVITY
                }
            } else {
                ActivityTab(money, view, month, category, onClear = { category = null }, stepper, snackbar)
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

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
private fun MonthStepper(month: YearMonth, offset: Long, onChange: (Long) -> Unit) {
    val soft = MaterialTheme.colorScheme.surfaceContainer
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (offset != 0L) Modifier.clickable { onChange(0) } else Modifier)) {
            Text(month.format(monthTitle), style = MaterialTheme.typography.headlineSmall)
            if (offset != 0L) Text("This month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", { onChange(offset - 1) }, soft)
        RoundButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", { onChange(offset + 1) }, soft)
    }
}
