package io.github.tomasmendes94.everything.feature.diet.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.reminders.ReminderProblem
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TimeDialog
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.diet.data.Bookings
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.HealthReader
import io.github.tomasmendes94.everything.feature.diet.data.UrbanSports
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun SettingsScreen(repository: DietRepository, health: HealthReader, urbanSports: UrbanSports, bookings: Bookings, onBack: () -> Unit) {
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    val settings = weighing?.settings ?: DietSettings()
    val saved = collected(Unit) { repository.saved }.orEmpty()

    TScreen("Health settings", onBack = onBack) {
        SheetColumn(spacing = 20.dp) {
            WeightReminderSection(settings, repository)
            HealthConnectSection(health)
            weighing?.let { ProfileSection(it.settings.profile, repository) }
            weighing?.let { CommuteSection(it.settings, repository, urbanSports) }
            BookingsSection(bookings)
            PhotoCheckSection(repository)
            weighing?.let { QuickAddSection(it.settings.quickAdds, repository) }
            SectionCard("Saved meals") {
                if (saved.isEmpty()) Text("None yet. Turn on \"Keep to use again\" when you enter a meal.")
                Column {
                    saved.forEach { meal ->
                        TRow {
                            TwoLines(meal.name, kcalText(meal.kcal), maxLines = 2)
                            IconAction(TIcons.Delete, "Delete ${meal.name}", { repository.deleteSaved(meal.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeightReminderSection(settings: DietSettings, repository: DietRepository) {
    val context = LocalContext.current
    var pickingTime by remember { mutableStateOf(false) }
    SectionCard("Weight reminder") {
        Text("Skipped when you weighed yourself in the last two days.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayOfWeek.entries.forEach { day ->
                val on = day in settings.weightDays
                ChoiceChip(
                    on, onClick = { repository.setWeightDays(if (on) settings.weightDays - day else settings.weightDays + day) },
                    label = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                )
            }
        }
        LabeledRow("Time") {
            SecondButton(onClick = { pickingTime = true }) {
                Text(settings.weightTime.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")))
            }
        }
        if (settings.weightDays.isNotEmpty()) ReminderProblem()
    }
    if (pickingTime) {
        TimeDialog(settings.weightMinuteOfDay, onDismiss = { pickingTime = false }) {
            repository.setWeightMinute(it)
            pickingTime = false
        }
    }
}
