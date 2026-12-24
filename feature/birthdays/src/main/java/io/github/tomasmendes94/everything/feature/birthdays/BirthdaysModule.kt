package io.github.tomasmendes94.everything.feature.birthdays

import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.ContactsReader
import io.github.tomasmendes94.everything.feature.birthdays.data.ContactsWriter
import io.github.tomasmendes94.everything.feature.birthdays.ui.contact.ContactDetailScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.home.HomeScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.home.TodayBirthdays
import io.github.tomasmendes94.everything.feature.birthdays.ui.onboarding.OnboardingScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.review.ReviewScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.settings.HiddenContactsScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.settings.SettingsScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Your contacts' birthdays, with reminders and messages you send yourself. */
class BirthdaysModule(context: Context, cloud: Cloud, scope: CoroutineScope) : FeatureModule {
    override val id = "birthdays"
    override val title = "Birthdays"
    override val icon = Icons.Default.Star

    private val repository = BirthdayRepository(ContactsReader(context), ContactsWriter(context), cloud.module(id), scope)

    // Which permissions were asked for is a matter of this device, so it is not synced.
    private val prefs = context.getSharedPreferences("birthdays", Context.MODE_PRIVATE)
    private var isSetUp: Boolean
        get() = prefs.getBoolean("set_up", false)
        set(value) = prefs.edit { putBoolean("set_up", value) }

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(Routes.SETUP) {
            OnboardingScreen(repository, onDone = {
                isSetUp = true
                nav.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
            })
        }
        composable(Routes.HOME) {
            HomeScreen(
                repository,
                onBack = { nav.popBackStack() },
                onOpenContact = { nav.navigate(Routes.contact(it)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.CONTACT) { entry ->
            val key = entry.arguments?.getString("key").orEmpty()
            ContactDetailScreen(
                repository,
                lookupKey = key,
                onBack = { nav.popBackStack() },
                onOpenReview = { year -> nav.navigate(Routes.review(key, year)) },
            )
        }
        composable(Routes.REVIEW, arguments = listOf(navArgument("year") { type = NavType.IntType })) { entry ->
            ReviewScreen(
                repository,
                lookupKey = entry.arguments?.getString("key").orEmpty(),
                occurrenceYear = entry.arguments?.getInt("year") ?: 0,
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(repository, onBack = { nav.popBackStack() }, onOpenHidden = { nav.navigate(Routes.HIDDEN) })
        }
        composable(Routes.HIDDEN) {
            HiddenContactsScreen(repository, onBack = { nav.popBackStack() })
        }
    }

    @Composable
    override fun TodayCard(nav: NavController) = TodayBirthdays(
        repository,
        isSetUp = isSetUp,
        onSetUp = { nav.navigate(Routes.SETUP) },
        onOpenContact = { nav.navigate(Routes.contact(it)) },
        onOpenReview = { key, year -> nav.navigate(Routes.review(key, year)) },
        onOpenAll = { nav.navigate(Routes.HOME) },
    )

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> =
        repository.loaded()?.let { birthdayReminders(it, from, to, LocalDate.now()) }.orEmpty()

    override val remindersChanged = repository.snapshot.map { }

    override suspend fun refresh() {
        repository.readContacts()
        repository.syncCloud()
    }
}

internal object Routes {
    const val SETUP = "birthdays/setup"
    const val HOME = "birthdays/home"
    const val SETTINGS = "birthdays/settings"
    const val HIDDEN = "birthdays/hidden"
    const val CONTACT = "birthdays/contact/{key}"
    const val REVIEW = "birthdays/review/{key}/{year}"

    fun contact(lookupKey: String) = "birthdays/contact/${Uri.encode(lookupKey)}"
    fun review(lookupKey: String, year: Int) = "birthdays/review/${Uri.encode(lookupKey)}/$year"
}
