package io.github.tomasmendes94.everything.feature.lisbon

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope

/** Things to do in and around Lisbon. backend/lisbon finds them, once a week. */
class LisbonModule(cloud: Cloud, scope: CoroutineScope) : FeatureModule {
    override val id = "lisbon"
    override val title = "Lisbon"

    private val repository = LisbonRepository(cloud, scope)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(HOME) { LisbonScreen(repository, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayCard(nav: NavController) = TodayLisbon(repository, onOpen = { nav.navigate(HOME) })

    /** The job itself sends an alert when a big ticket sale opens. */
    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()

    override suspend fun refresh() = repository.sync()

    private companion object {
        const val HOME = "lisbon/home"
    }
}
