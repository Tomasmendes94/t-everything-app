package io.github.tomasmendes94.everything.feature.alerts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.reminders.reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** What your agents and scripts want you to know, sent through backend/agent. */
class AlertsModule(private val context: Context, cloud: Cloud, private val scope: CoroutineScope) : FeatureModule {
    override val id = "alerts"
    override val title = "Alerts"

    private val repository = AlertRepository(context, cloud, scope)

    init {
        // Only the device that sends reminders gets push messages.
        scope.launch {
            combine(cloud.account.email, context.reminders.enabled) { _, enabled -> enabled }.collectLatest(repository::register)
        }
    }

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(Routes.HOME) { AlertsScreen(repository, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayTop(nav: NavController) = NewAlerts(repository, onOpen = { nav.navigate(Routes.HOME) })

    @Composable
    override fun TodayCard(nav: NavController) = LastAlert(repository, onOpen = { nav.navigate(Routes.HOME) })

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> =
        alertReminders(repository.loaded(), LocalDateTime.now())

    override val remindersChanged = repository.alerts.map { }

    override suspend fun refresh() {
        repository.register(context.reminders.enabled.value)
        repository.sync()
    }

    /** A push message: shown at once, without looking up anything. */
    internal suspend fun received(alert: Alert) {
        if (repository.received(alert)) context.reminders.showNow(id, alertReminders(listOf(alert), LocalDateTime.now()))
    }

    internal fun registerAgain() {
        scope.launch { repository.register(context.reminders.enabled.value) }
    }
}

internal object Routes {
    const val HOME = "alerts/home"
}
