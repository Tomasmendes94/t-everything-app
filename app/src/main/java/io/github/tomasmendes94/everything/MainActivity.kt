package io.github.tomasmendes94.everything

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.ui.ALL
import io.github.tomasmendes94.everything.ui.AllScreen
import io.github.tomasmendes94.everything.ui.ArrangeBarScreen
import io.github.tomasmendes94.everything.ui.ArrangeBubbleScreen
import io.github.tomasmendes94.everything.ui.ArrangeModuleScreen
import io.github.tomasmendes94.everything.ui.ArrangeTodayScreen
import io.github.tomasmendes94.everything.ui.GroupScreen
import io.github.tomasmendes94.everything.ui.SettingsScreen
import io.github.tomasmendes94.everything.ui.TODAY
import io.github.tomasmendes94.everything.ui.TodayScreen
import io.github.tomasmendes94.everything.ui.WithBar
import io.github.tomasmendes94.everything.update.UpdateState
import io.github.tomasmendes94.everything.update.UpdateWorker

class MainActivity : ComponentActivity() {
    private val app get() = application as TApp
    private val updater get() = app.updater

    /** The screen a tapped reminder or shortcut asked for, until the navigation below has opened it. */
    private var requestedRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation the same intent is delivered again; only follow it the first time.
        if (savedInstanceState == null) requestedRoute = routeFrom(intent)
        setContent {
            TTheme {
                val nav = rememberNavController()
                WithBar(nav, app) {
                    NavHost(nav, startDestination = TODAY) {
                        composable(TODAY) { TodayScreen(nav, app) }
                        composable("settings") { SettingsScreen(nav, app) }
                        composable(ALL) { AllScreen(nav, app) }
                        composable("group/{id}") { entry -> GroupScreen(nav, app, entry.arguments?.getString("id").orEmpty()) }
                        composable("arrange/today") { ArrangeTodayScreen(nav, app) }
                        composable("arrange/bar") { ArrangeBarScreen(nav, app) }
                        composable("arrange/bubble") { ArrangeBubbleScreen(nav, app) }
                        composable("arrange/module/{id}") { entry -> ArrangeModuleScreen(nav, app, entry.arguments?.getString("id").orEmpty()) }
                        app.modules.forEach { module -> with(module) { screens(nav) } }
                    }
                }
                LaunchedEffect(requestedRoute) {
                    requestedRoute?.let { nav.navigate(it) { launchSingleTop = true } }
                    requestedRoute = null
                }
            }
        }
    }

    /** launchMode="singleTop": a reminder or shortcut tapped while T is open arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeFrom(intent)?.let { requestedRoute = it }
    }

    /**
     * While signed out, a shortcut only opens T: what you typed on its screen could not be saved. Except for the passwords, which are on the device
     * itself, and which you may need to sign in to Google.
     */
    private fun routeFrom(intent: Intent?) =
        app.reminders.routeFrom(intent) ?: shortcutRoute(intent)?.takeIf { app.cloud.account.email.value != null || it.startsWith("passwords/") }

    override fun onStart() {
        super.onStart()
        app.reminders.requestRefresh()
        updater.appVisible = true
        app.bubble.refresh() // You may have just allowed it, in Android's settings.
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
