package io.github.tomasmendes94.everything.watch

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.BuildConfig
import io.github.tomasmendes94.everything.core.ui.SectionCard

/** Only there when you have a watch with T on it. */
@Composable
fun WatchSection(link: WatchLink) {
    val watch by link.watch.collectAsStateWithLifecycle()
    watch?.let {
        SectionCard("Watch") {
            Text("Installed version: ${it.versionName}")
            if (it.versionCode < BuildConfig.VERSION_CODE) {
                Text(it.problem?.let { why -> "Could not update: $why. Open T on the watch to try again." } ?: "Version ${BuildConfig.VERSION_NAME} is on its way to the watch")
            }
        }
    }
}
