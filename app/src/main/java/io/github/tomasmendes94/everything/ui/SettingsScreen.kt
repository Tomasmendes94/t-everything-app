package io.github.tomasmendes94.everything.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.BuildConfig
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.reminders.RemindersSection
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.feature.codes.CodesSection
import io.github.tomasmendes94.everything.update.UpdateState
import io.github.tomasmendes94.everything.watch.WatchSection

@Composable
fun SettingsScreen(nav: NavController, app: TApp) {
    val updater = app.updater
    val email by app.cloud.account.email.collectAsStateWithLifecycle()
    val update by updater.state.collectAsStateWithLifecycle()
    TScreen("Settings", onBack = { nav.popBackStack("today", inclusive = false) }) {
        SheetColumn(20.dp) {
            email?.let {
                SectionCard("Google account") {
                    LabeledRow(it, supporting = "Your data syncs with your other device") {
                        QuietButton("Sign out", app.cloud.account::signOut)
                    }
                }
            }
            if (email != null) ArrangeSection(nav, app)
            RemindersSection(app.reminders)
            if (email != null) CodesSection(app.codes)
            WatchSection(app.watchLink)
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (update is UpdateState.Available) {
                        PrimaryButton(onClick = updater::installInBackground) { Text("Update now") }
                    }
                    SecondButton(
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
