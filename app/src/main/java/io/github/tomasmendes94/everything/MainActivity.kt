package io.github.tomasmendes94.everything

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.ui.SettingsScreen
import io.github.tomasmendes94.everything.ui.TodayScreen
import io.github.tomasmendes94.everything.update.UpdateState
import io.github.tomasmendes94.everything.update.UpdateWorker

class MainActivity : ComponentActivity() {
    private val updater get() = (application as TApp).updater

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "today") {
                    composable("today") { TodayScreen(nav, modules, updater) }
                    composable("settings") { SettingsScreen(nav, updater) }
                    modules.forEach { module -> with(module) { screens(nav) } }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        updater.appVisible = true
        if (!BuildConfig.DEBUG) updater.checkInBackground()
    }

    override fun onStop() {
        super.onStop()
        updater.appVisible = false
        // Installing closes the app, so an update found while it is open waits until you leave.
        val state = updater.state.value
        if (state is UpdateState.Available || state is UpdateState.Checking) UpdateWorker.runOnce(this)
    }
}
