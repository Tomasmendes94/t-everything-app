package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.diet.data.ActivityDay
import io.github.tomasmendes94.everything.feature.diet.data.Measured
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import java.time.LocalDate

/** "6,240 steps · 35 min exercise". Null when nothing was measured. */
internal fun Measured.text(soFar: Boolean): String? = listOfNotNull(
    steps?.let { "${number(it)} steps" + if (soFar) " so far" else "" },
    exerciseMinutes?.takeIf { it > 0 }?.let { "$it min exercise" },
).joinToString(" · ").ifEmpty { null }

/** What you planned besides the classes you [booked], or null. */
internal fun ActivityDay.planBeside(booked: List<PlannedClass>): String? = plan.takeIf { booked.none { it.id == sport?.id } }

@Composable
internal fun ActivityDialog(
    date: LocalDate,
    today: LocalDate,
    plan: String?,
    onSave: (String?) -> Unit,
    onFindClass: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(plan.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Activity, ${date.relative(today)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TTextField(
                    text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Plan") }, placeholder = { Text("Run 5 km") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (date >= today) LinkButton("Find a class", onClick = { onDismiss(); onFindClass(date) })
            }
        },
        confirmButton = {
            LinkButton(
                "Save",
                onClick = {
                    // A class stays a class when you change nothing.
                    text.trim().ifEmpty { null }.let { if (it != plan) onSave(it) }
                    onDismiss()
                },
                goes = false,
            )
        },
        dismissButton = { QuietButton("Cancel", onDismiss) },
    )
}
