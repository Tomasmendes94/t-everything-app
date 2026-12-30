package io.github.tomasmendes94.everything.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.update.Updater

/** Whether T may install its own updates; read again when you come back from Android's settings. */
@Composable
fun rememberMayInstall(updater: Updater): Boolean {
    var allowed by remember { mutableStateOf(updater.mayInstall) }
    LifecycleResumeEffect(updater) {
        allowed = updater.mayInstall
        onPauseOrDispose {}
    }
    return allowed
}

/** Needed once per device. Without it every update waits for a tap. */
@Composable
fun InstallPermissionCard() {
    val context = LocalContext.current
    Note(Tone.Action, "Let T install its own updates. You do this once.", Modifier.padding(bottom = 8.dp), action = "Allow") {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
    }
}
