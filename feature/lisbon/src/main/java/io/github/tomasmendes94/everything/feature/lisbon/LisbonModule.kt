package io.github.tomasmendes94.everything.feature.lisbon

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope

/** Things to do in and around Lisbon. backend/lisbon finds them, once a week. */
class LisbonModule(cloud: Cloud, scope: CoroutineScope) : FeatureModule {
    override val id = "lisbon"
    override val title = "Lisboa"

    private val repository = LisbonRepository(cloud, scope)

    override val place = Place(TIcons.Place, Tone.Good, HOME)
    override val cardOptions = listOf(MOST)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(HOME) { LisbonScreen(repository, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun line(card: CardSettings) = lisbonLine(repository)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayLisbon(repository, card[MOST], onOpen = { nav.navigate(HOME) })

    /** The job itself sends an alert when a big ticket sale opens. */
    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()

    override suspend fun refresh() = repository.sync()

    private companion object {
        val MOST = CardOption.Choice("most", "How many tips", listOf(1, 3, 5), 3)

        const val HOME = "lisbon/home"
    }
}
