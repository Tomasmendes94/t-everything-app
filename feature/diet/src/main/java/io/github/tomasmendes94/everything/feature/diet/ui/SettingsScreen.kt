package io.github.tomasmendes94.everything.feature.diet.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.reminders.ReminderProblem
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.TimeDialog
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.HealthReader
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(repository: DietRepository, health: HealthReader, onBack: () -> Unit) {
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    val settings = weighing?.settings ?: DietSettings()
    val saved = collected(Unit) { repository.saved }.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Health settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WeightReminderSection(settings, repository)
            HealthConnectSection(health)
            weighing?.let { ProfileSection(it.settings.profile, repository) }
            PhotoCheckSection(repository)
            SectionCard("Saved meals") {
                if (saved.isEmpty()) Text("None yet. Turn on \"Keep to use again\" when you enter a meal.")
                saved.forEach { meal ->
                    LabeledRow(meal.name, supporting = kcalText(meal.kcal)) {
                        IconButton(onClick = { repository.deleteSaved(meal.id) }) { Icon(Icons.Default.Delete, contentDescription = "Delete ${meal.name}") }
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
                FilterChip(
                    selected = on,
                    onClick = { repository.setWeightDays(if (on) settings.weightDays - day else settings.weightDays + day) },
                    label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                )
            }
        }
        LabeledRow("Time") {
            OutlinedButton(onClick = { pickingTime = true }) {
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
