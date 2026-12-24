package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.diet.data.Measured
import java.time.LocalDate

/** "6,240 steps · 35 min exercise". Null when nothing was measured. */
internal fun Measured.text(): String? = listOfNotNull(
    steps?.let { "${number(it)} steps" },
    exerciseMinutes?.takeIf { it > 0 }?.let { "$it min exercise" },
).joinToString(" · ").ifEmpty { null }

@Composable
internal fun ActivityDialog(date: LocalDate, today: LocalDate, plan: String?, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(plan.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Activity, ${date.relative(today)}") },
        text = {
            TTextField(
                text, { text = it }, label = { Text("Plan") }, placeholder = { Text("Run 5 km") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim().ifEmpty { null }); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
