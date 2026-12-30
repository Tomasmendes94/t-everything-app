package io.github.tomasmendes94.everything.feature.birthdays.ui.contact

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.format.TextStyle
import java.util.Locale

/** Day + month are required, the year is optional. */
@Composable
fun BirthdayDialog(initial: BirthdayDate?, onDismiss: () -> Unit, onSave: (BirthdayDate) -> Unit) {
    var month by rememberSaveable { mutableStateOf(initial?.month) }
    var day by rememberSaveable { mutableStateOf(initial?.day) }
    var yearText by rememberSaveable { mutableStateOf(initial?.year?.toString().orEmpty()) }

    val thisYear = LocalDate.now().year
    val year = yearText.toIntOrNull()
    val yearValid = yearText.isEmpty() || (yearText.length == 4 && year != null && year in 1901..thisYear)
    val maxDay = month?.let { BirthdayDate.maxDayOf(it) } ?: 31
    val impossibleLeapDay = month == 2 && day == 29 && year != null && yearText.length == 4 && !Year.isLeap(year.toLong())
    val result = if (month != null && day != null && yearValid && !impossibleLeapDay) {
        BirthdayDate.orNull(month!!, day!!, if (yearText.isEmpty()) null else year)
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Birthday") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownSelector(
                        label = "Day",
                        selected = day,
                        options = (1..maxDay).toList(),
                        display = { it.toString() },
                        onSelect = { day = it },
                        modifier = Modifier.weight(1f),
                    )
                    DropdownSelector(
                        label = "Month",
                        selected = month,
                        options = (1..12).toList(),
                        display = { Month.of(it).getDisplayName(TextStyle.FULL, Locale.getDefault()) },
                        onSelect = { m ->
                            month = m
                            // e.g. 31 → 30 when switching to April
                            day = day?.coerceAtMost(BirthdayDate.maxDayOf(m))
                        },
                        modifier = Modifier.weight(1.4f),
                    )
                }
                TTextField(
                    value = yearText,
                    onValueChange = { v -> yearText = v.filter(Char::isDigit).take(4) },
                    label = { Text("Year (optional)") },
                    singleLine = true,
                    isError = !yearValid,
                    supportingText = {
                        Text(if (yearValid) "Leave empty if you don't know it — the age just won't be shown." else "Enter a year between 1901 and $thisYear")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (impossibleLeapDay) {
                    Text("$year wasn't a leap year, so it had no 29 February.", color = MaterialTheme.colorScheme.error)
                } else if (month == 2 && day == 29) {
                    Text("In non-leap years you'll be reminded on 28 February.")
                }
            }
        },
        confirmButton = {
            LinkButton("Save", onClick = { result?.let(onSave) }, goes = false, enabled = result != null)
        },
        dismissButton = { QuietButton("Cancel", onDismiss) },
    )
}
