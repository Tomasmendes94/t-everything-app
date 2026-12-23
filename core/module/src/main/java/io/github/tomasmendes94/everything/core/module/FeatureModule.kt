package io.github.tomasmendes94.everything.core.module

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import java.time.LocalDate
import java.time.LocalDateTime

/** What every feature gives the app. A feature may use `core`, never another feature. */
interface FeatureModule {
    /** Short and stable, e.g. "diet". Prefix the module's navigation routes with it. */
    val id: String
    val title: String
    val icon: ImageVector

    /** Adds the module's screens to the app's navigation. */
    fun NavGraphBuilder.screens(nav: NavController)

    /** Content of the module's card on the Today screen. The app draws the card, icon and title. */
    @Composable
    fun TodayCard(nav: NavController)

    /** Reminders due from [from] to [to], both included. */
    suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder>
}

/** One notification a module wants shown. [id] is unique and stable within the module. */
data class Reminder(
    val id: String,
    val at: LocalDateTime,
    val title: String,
    val text: String,
)
