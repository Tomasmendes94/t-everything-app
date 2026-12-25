package io.github.tomasmendes94.everything.feature.money.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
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
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
internal fun AmountField(label: String, text: String, onChange: (String) -> Unit, signed: Boolean = false) {
    val value = cents(text)
    TTextField(
        text, onChange, Modifier.fillMaxWidth(),
        label = { Text("$label (€)") },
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
internal fun DateButton(label: String, date: LocalDate, onSelect: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    FilledTonalButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label · ${date.full()}") }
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
        Text(if (onDelete == null) "Add bill" else "Change bill", style = MaterialTheme.typography.titleLarge)
        TTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        AmountField("Amount", amount, { amount = it })
        DateButton("Due", date) { date = it }
        DropdownSelector("Repeat", every, Every.entries, Every::title, { every = it })
        DropdownSelector("Account", account, Account.entries, Account::title, { account = it })
        DropdownSelector(
            "Category", category, listOf(Category.BILLS, Category.SUBSCRIPTIONS, Category.INVESTMENT), Category::title, { category = it },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = name.isNotBlank() && value != null && value > 0,
                onClick = {
                    if (value != null) onSave(bill.copy(name = name.trim(), cents = value, account = account, anchor = date, every = every, category = category))
                },
            ) { Text("Save") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
            if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete bill", color = MaterialTheme.colorScheme.error) }
        }
    }
}
