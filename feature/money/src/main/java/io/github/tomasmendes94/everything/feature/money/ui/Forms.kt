package io.github.tomasmendes94.everything.feature.money.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ControlShape
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.Every
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoneySheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = FORM_WIDTH,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = GUTTER, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Composable
internal fun AmountField(label: String, text: String, onChange: (String) -> Unit, signed: Boolean = false, about: String? = null) {
    val value = cents(text)
    TTextField(
        text, onChange, Modifier.fillMaxWidth(),
        label = { Text("$label (€)") },
        supportingText = about?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = text.isNotBlank() && (value == null || (!signed && value < 0)),
        trailingIcon = if (signed) {
            {
                // Some decimal keyboards have no minus key.
                TextButton(onClick = {
                    onChange(if (text.startsWith('-')) text.drop(1) else "-$text")
                }) { Text("±") }
            }
        } else null,
    )
}

@Composable
internal fun DateField(label: String, date: LocalDate, onSelect: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.clickable(role = Role.Button) { open = true }, Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).border(1.dp, MaterialTheme.colorScheme.outline, ControlShape).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(date.full(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TIcon(TIcons.Calendar, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) {
        val context = LocalContext.current
        DisposableEffect(context) {
            val dialog = DatePickerDialog(
                context, android.R.style.Theme_Material_Light_Dialog_Alert,
                { _, year, month, day -> onSelect(LocalDate.of(year, month + 1, day)) },
                date.year, date.monthValue - 1, date.dayOfMonth,
            )
            dialog.setOnDismissListener { open = false }
            dialog.show()
            onDispose { dialog.dismiss() }
        }
    }
}

@Composable
internal fun BillSheet(bill: Bill, onDismiss: () -> Unit, onSave: (Bill) -> Unit, onDelete: (() -> Unit)? = null) {
    var name by rememberSaveable { mutableStateOf(bill.name) }
    var amount by rememberSaveable { mutableStateOf(bill.cents.takeIf { it > 0 }?.amountInput().orEmpty()) }
    var date by rememberSaveable { mutableStateOf(bill.anchor) }
    var account by rememberSaveable { mutableStateOf(bill.account) }
    var every by rememberSaveable { mutableStateOf(bill.every) }
    var category by rememberSaveable { mutableStateOf(bill.category) }
    val value = cents(amount)
    MoneySheet(onDismiss) {
        Text(if (onDelete == null) "Add bill" else "Change bill", style = MaterialTheme.typography.headlineSmall)
        TTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        AmountField("Amount", amount, { amount = it })
        DateField("Due", date) { date = it }
        DropdownSelector("Repeat", every, Every.entries, Every::title, { every = it })
        DropdownSelector("Account", account, Account.entries, Account::title, { account = it })
        DropdownSelector(
            "Category", category, listOf(Category.BILLS, Category.SUBSCRIPTIONS, Category.INVESTMENT), Category::title, { category = it },
        )
        SaveOrCancel(
            enabled = name.isNotBlank() && value != null && value > 0, onDismiss,
            onSave = {
                if (value != null) onSave(bill.copy(name = name.trim(), cents = value, account = account, anchor = date, every = every, category = category))
            },
        )
        if (onDelete != null) DangerButton(onClick = onDelete, Modifier.padding(top = 16.dp)) { Text("Delete bill") }
    }
}

@Composable
internal fun SaveOrCancel(enabled: Boolean, onCancel: () -> Unit, onSave: () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically,
) {
    PrimaryButton(onClick = onSave, enabled = enabled) { Text("Save") }
    QuietButton("Cancel", onCancel)
}
