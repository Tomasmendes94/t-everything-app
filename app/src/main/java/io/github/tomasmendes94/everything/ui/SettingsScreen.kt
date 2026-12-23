package io.github.tomasmendes94.everything.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.BuildConfig
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.reminders.RemindersSection
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.update.UpdateState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: NavController, app: TApp) {
    val updater = app.updater
    val email by app.cloud.account.email.collectAsStateWithLifecycle()
    val update by updater.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack("today", inclusive = false) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            email?.let {
                SectionCard("Google account") {
                    LabeledRow(it, supporting = "Your data syncs with your other device") {
                        OutlinedButton(onClick = app.cloud.account::signOut) { Text("Sign out") }
                    }
                }
            }
            RemindersSection(app.reminders)
            SectionCard("Updates") {
                Text("Installed version: ${BuildConfig.VERSION_NAME}")
                Text(updateText(update))
                // Read again whenever the state changes, which is when it can have moved.
                val lastChecked = updater.lastChecked
                if (lastChecked > 0) {
                    Text(
                        "Last checked: ${DateUtils.getRelativeTimeSpanString(lastChecked)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (update is UpdateState.Available) {
                        Button(onClick = updater::installInBackground) { Text("Update now") }
                    }
                    OutlinedButton(
                        onClick = updater::checkInBackground,
                        enabled = update !is UpdateState.Checking && update !is UpdateState.Installing,
                    ) { Text("Check for updates") }
                }
            }
        }
    }
}

internal fun updateText(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Not checked yet"
    UpdateState.Checking -> "Checking…"
    UpdateState.UpToDate -> "T is up to date"
    is UpdateState.Available -> "Version ${state.release.versionName} is ready"
    is UpdateState.Installing -> "Installing version ${state.release.versionName}. T closes when it is done."
    is UpdateState.Failed -> "Could not update: ${state.message}"
}
