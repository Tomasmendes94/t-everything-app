package io.github.tomasmendes94.everything.core.module

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import io.github.tomasmendes94.everything.core.ui.Tone
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** What every feature gives the app. A feature may use `core`, never another feature. */
interface FeatureModule {
    /** Short and stable, e.g. "diet". Prefix the module's navigation routes with it. */
    val id: String
    val title: String

    /** Adds the module's screens to the app's navigation. */
    fun NavGraphBuilder.screens(nav: NavController)

    /** How you get to the module. Null when it has no screen: then it is not on Today, in the bar, or anywhere else that you arrange. */
    val place: Place? get() = null

    /** The module's part of the Today screen at its full size, with its own header. [card] has what you chose for [cardOptions]. */
    @Composable
    fun TodayCard(nav: NavController, card: CardSettings)

    /** The module in one line, for when that is all you want to see of it. Null while there is nothing to say yet. */
    @Composable
    fun line(card: CardSettings): Line? = null

    /** What you can choose about [TodayCard] and [TodayTop]. */
    val cardOptions: List<CardOption> get() = emptyList()

    /** Whether a group of yours shows [TodayCard] in place of [line]. Only when all of the module is one tap away from it. */
    val cardInGroup: Boolean get() = false

    /** Whether [TodayCard] is also there while you are signed out. */
    val worksSignedOut: Boolean get() = false

    /** What belongs at the very top of the Today screen, above the white sheet: the figures of the day. Only with a [TodayCard]. */
    @Composable
    fun TodayTop(nav: NavController, card: CardSettings) = Unit

    /** What cannot wait, for the top of Today when [TodayTop] is not there: also when you hid the module. */
    @Composable
    fun TodayUrgent(nav: NavController) = Unit

    /** What you can start straight from the home screen of the device. */
    val shortcuts: List<Shortcut> get() = emptyList()

    /** What the bubble can do without opening T. */
    val actions: List<Action> get() = emptyList()

    /** Reminders due from [from] to [to], both included. */
    suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder>

    /** Emits when the answer of [reminders] may have changed, here or on the other device. */
    val remindersChanged: Flow<Unit> get() = emptyFlow()

    /**
     * Fetch what changed outside T: contacts, the cloud. Called when T opens, about once an hour in
     * the background, and before a reminder is shown. It may be cut short after a few seconds.
     */
    suspend fun refresh() = Unit

    /** You typed [text] in the notification of the reminder [id], which has a [Reminder.input]. */
    suspend fun answer(id: String, text: String): ReminderReply = ReminderReply("Open T for this.", accepted = false)
}

/** [id] is unique and stable within the module, because one on the home screen is found by it. */
data class Shortcut(val id: String, val label: String, @DrawableRes val icon: Int, val route: String)

/** [home] is the route of the module's main screen. */
class Place(@DrawableRes val icon: Int, val tone: Tone, val home: String)

/** [run] is called on the main thread. [id] is unique and stable within the module. */
class Action(val id: String, val label: String, @DrawableRes val icon: Int, val run: () -> Unit)

/** [isNeeded] when there is something for you to do or know now. A tap opens [route], or the module's main screen. */
class Line(val text: String, val isNeeded: Boolean = false, val route: String? = null)

/** Something you can choose about a card. [id] is stable, and unique within the module. */
sealed interface CardOption {
    val id: String
    val label: String

    class Switch(override val id: String, override val label: String, val default: Boolean = true) : CardOption

    class Choice(override val id: String, override val label: String, val values: List<Int>, val default: Int, val text: (Int) -> String = Int::toString) : CardOption
}

/** What you chose, by the ID of the option. A switch is 0 or 1. */
class CardSettings(private val chosen: Map<String, Int> = emptyMap()) {
    operator fun get(option: CardOption.Switch): Boolean = chosen[option.id]?.let { it != 0 } ?: option.default

    /** A value that an older version offered counts as not chosen. */
    operator fun get(option: CardOption.Choice): Int = chosen[option.id]?.takeIf { it in option.values } ?: option.default
}

/** One notification a module wants shown. [id] is unique and stable within the module. */
data class Reminder(
    val id: String,
    val at: LocalDateTime,
    /** If the device was off at [at], the reminder is still shown late, but not from this moment on. */
    val until: LocalDateTime,
    val title: String,
    val text: String,
    val channel: ReminderChannel,
    /** The screen a tap opens. */
    val route: String,
    /** Label of a button that also opens [route]. */
    val action: String? = null,
    val pictureUri: String? = null,
    /** Lets you type the answer in the notification; it goes to [FeatureModule.answer]. */
    val input: ReminderInput? = null,
)

data class ReminderInput(val button: String, val hint: String)

/** What the notification says after you typed in it. If it was not [accepted], you can type again. */
data class ReminderReply(val text: String, val accepted: Boolean)

/** A kind of reminder whose sound you can change in Android's settings. */
data class ReminderChannel(
    val id: String,
    val name: String,
    val description: String,
    val priority: Priority,
)

/** How much a notification may disturb you. Android keeps what you change about it in its own settings. */
enum class Priority {
    /** Silent, only in the list. */
    LOW,

    /** Makes a sound. */
    NORMAL,

    /** Makes a sound and pops up on screen. */
    HIGH,

    /** Rings like an alarm clock until you stop it, for a few minutes at most. Also when the phone is on silent. */
    ALARM,
}
