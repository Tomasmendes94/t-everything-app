package io.github.tomasmendes94.everything.core.ui

import android.text.format.DateFormat
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** A part of a screen with its name above it. */
@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    SectionHeader(title)
    content()
}

/** One of a few choices, or a filter. */
@Composable
fun ChoiceChip(selected: Boolean, onClick: () -> Unit, label: String) = FilterChip(
    selected, onClick, label = { Text(label, style = if (selected) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall) },
    Modifier.heightIn(min = 36.dp), shape = MaterialTheme.shapes.small,
    colors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surface, labelColor = MaterialTheme.colorScheme.onSurface,
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.primary,
    ),
    border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = MaterialTheme.colorScheme.outline, selectedBorderColor = MaterialTheme.colorScheme.primary, selectedBorderWidth = 1.dp),
)

/** Material 3 clock-face time picker in a dialog; works in minutes since midnight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initialMinuteOfDay: Int, onDismiss: () -> Unit, onConfirm: (minuteOfDay: Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = initialMinuteOfDay / 60,
        initialMinute = initialMinuteOfDay % 60,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state) },
    )
}

/** A field with the current choice, that opens a menu of [options]. */
@Composable
fun <T> DropdownSelector(
    label: String,
    selected: T?,
    options: List<T>,
    display: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(Modifier.clickable(role = Role.DropdownList) { open = true }, Arrangement.spacedBy(5.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).border(1.dp, MaterialTheme.colorScheme.outline, ControlShape).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(selected?.let(display) ?: "Select", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                TIcon(TIcons.Down, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(display(option)) }, onClick = {
                    onSelect(option)
                    open = false
                })
            }
        }
    }
}

/** What it is on the left, and a switch or another control on the right. */
@Composable
fun LabeledRow(label: String, modifier: Modifier = Modifier, supporting: String? = null, control: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        TwoLinesFull(label, supporting)
        control()
    }
}

@Composable
private fun RowScope.TwoLinesFull(label: String, supporting: String?) = Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
    Text(label, style = MaterialTheme.typography.titleMedium)
    if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Whether something T depends on is in order, with a way to fix it if not. */
@Composable
fun StatusRow(ok: Boolean, label: String, problem: String, fix: () -> Unit, okText: String = "Allowed") {
    if (ok) LabeledRow(label, supporting = okText) { TIcon(TIcons.Check, "OK", tint = MaterialTheme.colorScheme.tertiary) }
    else Note(Tone.Warn, problem, title = label, action = "Fix", onAction = fix)
}
