package io.github.tomasmendes94.everything.feature.birthdays

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.ContactsReader
import io.github.tomasmendes94.everything.feature.birthdays.data.ContactsWriter
import io.github.tomasmendes94.everything.feature.birthdays.ui.contact.ContactDetailScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.home.HomeScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.home.TodayBirthdays
import io.github.tomasmendes94.everything.feature.birthdays.ui.home.birthdaysLine
import io.github.tomasmendes94.everything.feature.birthdays.ui.onboarding.OnboardingScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.review.ReviewScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.settings.HiddenContactsScreen
import io.github.tomasmendes94.everything.feature.birthdays.ui.settings.SettingsScreen
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map

/** Your contacts' birthdays, with reminders and messages you send yourself. */
class BirthdaysModule(context: Context, cloud: Cloud, scope: CoroutineScope) : FeatureModule {
    override val id = "birthdays"
    override val title = "Birthdays"

    private val repository = BirthdayRepository(ContactsReader(context), ContactsWriter(context), cloud.module(id), scope)

    // Which permissions were asked for is a matter of this device, so it is not synced.
    private val prefs = context.getSharedPreferences("birthdays", Context.MODE_PRIVATE)
    private var isSetUp: Boolean
        get() = prefs.getBoolean("set_up", false)
        set(value) = prefs.edit { putBoolean("set_up", value) }

    /** Until you set it up, that is the main screen. */
    override val place get() = Place(TIcons.Cake, Tone.Navy, if (isSetUp) Routes.HOME else Routes.SETUP)
    override val cardOptions = listOf(PEOPLE, DAYS)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(Routes.SETUP) {
            OnboardingScreen(repository, onBack = { nav.popBackStack() }, onDone = {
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
    override fun line(card: CardSettings) = birthdaysLine(repository, isSetUp)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayBirthdays(
        repository, people = card[PEOPLE], days = card[DAYS],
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

private val PEOPLE = CardOption.Choice("people", "How many people", listOf(1, 3, 5, 10), 3)
private val DAYS = CardOption.Choice("days", "How far ahead", listOf(7, 30, 366), 366) { if (it == 366) "Any time" else "$it days" }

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
