package io.github.tomasmendes94.everything.feature.diet

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.ai.Ai
import io.github.tomasmendes94.everything.core.ai.AiException
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderReply
import io.github.tomasmendes94.everything.core.module.Shortcut
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.watch.CaloriesForWatch
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.feature.diet.data.Bookings
import io.github.tomasmendes94.everything.feature.diet.data.Coach
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Estimates
import io.github.tomasmendes94.everything.feature.diet.data.HealthReader
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.data.UrbanSports
import io.github.tomasmendes94.everything.feature.diet.domain.TIP_DAYS
import io.github.tomasmendes94.everything.feature.diet.domain.classReminders
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.parseKg
import io.github.tomasmendes94.everything.feature.diet.domain.slotAt
import io.github.tomasmendes94.everything.feature.diet.domain.tipInput
import io.github.tomasmendes94.everything.feature.diet.domain.tipIsDue
import io.github.tomasmendes94.everything.feature.diet.domain.toMeal
import io.github.tomasmendes94.everything.feature.diet.domain.together
import io.github.tomasmendes94.everything.feature.diet.domain.watchMeals
import io.github.tomasmendes94.everything.feature.diet.domain.weightReminders
import io.github.tomasmendes94.everything.feature.diet.ui.ClassesScreen
import io.github.tomasmendes94.everything.feature.diet.ui.HomeScreen
import io.github.tomasmendes94.everything.feature.diet.ui.HomeTab
import io.github.tomasmendes94.everything.feature.diet.ui.LastChange
import io.github.tomasmendes94.everything.feature.diet.ui.MealScreen
import io.github.tomasmendes94.everything.feature.diet.ui.SettingsScreen
import io.github.tomasmendes94.everything.feature.diet.ui.TodayFigures
import io.github.tomasmendes94.everything.feature.diet.ui.TodayFitness
import io.github.tomasmendes94.everything.feature.diet.ui.healthLine
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** What you eat, what you plan to eat, and your weight. */
class DietModule(context: Context, cloud: Cloud, ai: Ai, private val scope: CoroutineScope) : FeatureModule, CaloriesForWatch {
    override val id = "diet"
    override val title = "Health"

    private val repository = DietRepository(cloud.module(id), scope)
    private val photos = MealPhotos(context.applicationContext)
    private val coach = Coach(ai)
    private val estimates = Estimates(context.applicationContext, repository, photos, coach)
    private val lastChange = LastChange()
    private val health = HealthReader(context.applicationContext)
    private val urbanSports = UrbanSports(context.applicationContext)
    private val bookings = Bookings(context.applicationContext, urbanSports)

    // Each device tries at most once a day, so a tip that keeps failing costs next to nothing.
    private val prefs = context.getSharedPreferences("diet", Context.MODE_PRIVATE)

    override val place = Place(TIcons.Health, Tone.Good, "diet/home")
    override val cardOptions = listOf(BURNED, STEPS, WEIGHT, CLASSES, TIP)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(Routes.HOME) { entry ->
            HomeScreen(
                repository, bookings, lastChange,
                startTab = HomeTab.entries.firstOrNull { it.name == entry.arguments?.getString("tab") } ?: HomeTab.DAY,
                addWeight = entry.arguments?.getString("add") == "true",
                onBack = { nav.popBackStack() },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenMeal = { nav.navigate(Routes.meal(it)) },
                onFindClass = { nav.navigate(Routes.classes(it)) },
            )
        }
        composable(Routes.CLASSES) { entry ->
            val arguments = requireNotNull(entry.arguments)
            ClassesScreen(repository, urbanSports, bookings, LocalDate.parse(arguments.getString("date")), arguments.getString("id"), onBack = { nav.popBackStack() })
        }
        composable(Routes.MEAL) { entry ->
            val arguments = requireNotNull(entry.arguments)
            MealScreen(
                repository, photos, coach, estimates, lastChange,
                MealRef(
                    planned = arguments.getString("planned") == "true",
                    date = LocalDate.parse(arguments.getString("date")),
                    slot = Slot.valueOf(arguments.getString("slot")!!),
                    id = arguments.getString("id"),
                ),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.LOG) {
            // The moment it was opened, not the moment it is drawn again.
            val now = rememberSaveable { LocalDateTime.now().toString() }.let(LocalDateTime::parse)
            MealScreen(
                repository, photos, coach, estimates, lastChange, MealRef(planned = false, now.toLocalDate(), slotAt(now.toLocalTime())),
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(repository, health, urbanSports, bookings, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayTop(nav: NavController, card: CardSettings) = TodayFigures(
        repository, lastChange, burned = card[BURNED], steps = card[STEPS], weight = card[WEIGHT],
        onOpen = { nav.navigate(Routes.home(it)) },
        onOpenMeal = { nav.navigate(Routes.meal(it)) },
    )

    @Composable
    override fun line(card: CardSettings) = healthLine(repository)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayFitness(
        repository, urbanSports, bookings, most = card[CLASSES], tips = card[TIP],
        onFindClass = { date, id -> nav.navigate(Routes.classes(date, id)) },
        onOpenDay = { nav.navigate(Routes.home(HomeTab.DAY)) },
    )

    override val shortcuts = listOf(Shortcut("log", "Log a meal", R.drawable.shortcut_meal, Routes.LOG))

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> =
        repository.loadedWeighing()?.let { weightReminders(it.settings, it.weights, from, to, Routes.ADD_WEIGHT) }.orEmpty() +
            classReminders(together(bookings.read(), repository.loadedClasses().orEmpty()), from, to, { Routes.classes(it) })

    override val remindersChanged = merge(repository.weighing.map { }, repository.classes.map { }, bookings.classes.map { })

    override suspend fun refresh() {
        val today = LocalDate.now()
        // Does nothing on a device where T may not read Health Connect, such as the tablet.
        health.read(today.minusDays(HEALTH_DAYS), today)?.let { repository.saveMeasured(it) }
        repository.syncCloud(today)
        scope.launch { tipOfTheWeek(today) }
        scope.launch { bookings.refresh() }
    }

    private suspend fun tipOfTheWeek(today: LocalDate) {
        if (prefs.getLong(TIP_TRIED, 0) == today.toEpochDay()) return
        val overview = repository.overview(today, TIP_DAYS).filterNotNull().first()
        val tips = repository.tips(today).filterNotNull().first()
        if (!tipIsDue(tips, overview.days, today)) return
        prefs.edit { putLong(TIP_TRIED, today.toEpochDay()) }
        try {
            repository.saveTip(today, coach.weeklyTip(tipInput(overview.days, overview.meals, overview.weights, tips)))
        } catch (e: AiException) {
            Log.i("DietModule", "No tip today", e)
        }
    }

    override fun watchDay(today: LocalDate): Flow<WatchDay?> = combine(
        repository.overview(today, 0), repository.weighing, repository.saved,
    ) { overview, weighing, saved ->
        if (overview == null || weighing == null || saved == null) return@combine null
        val day = overview.days.last()
        WatchDay(
            date = today,
            eaten = day.eaten?.kcal ?: 0,
            burned = day.burned?.kcal,
            burnedEstimated = day.burned?.estimated == true,
            buttons = weighing.settings.quickAdds,
            meals = watchMeals(saved),
        )
    }

    override suspend fun quickAdd(entry: QuickAdd): Boolean {
        // Signed out: the watch keeps the entry until T can save it.
        if (repository.loadedWeighing() == null) return false
        if (entry.undone) {
            repository.deleteEaten(entry.id)
        } else {
            val saved = entry.mealId?.let { repository.savedMeal(it) }
            repository.saveEaten(entry.toMeal(saved))
            saved?.let { repository.markUsed(it.id) }
        }
        return true
    }

    /** The only reminder you can type in is the one for your weight. */
    override suspend fun answer(id: String, text: String): ReminderReply {
        val kg = parseKg(text) ?: return ReminderReply("\"$text\" is not a weight in kg. Try again, such as 80.4", accepted = false)
        if (repository.loadedWeighing() == null) return ReminderReply("Not saved: sign in to T first.", accepted = false)
        repository.saveWeight(LocalDate.now(), kg)
        return ReminderReply("Saved: ${formatKg(kg)}", accepted = true)
    }
}

private val BURNED = CardOption.Switch("burned", "Calories burned")
private val STEPS = CardOption.Switch("steps", "Steps")
private val WEIGHT = CardOption.Switch("weight", "Weight")
private val CLASSES = CardOption.Choice("classes", "How many classes", listOf(1, 3, 5), 3)
private val TIP = CardOption.Switch("tip", "Tip of the week")

private const val HEALTH_DAYS = 14L
private const val TIP_TRIED = "tip_tried"

/** An existing meal, or a new one when [id] is null. */
data class MealRef(val planned: Boolean, val date: LocalDate, val slot: Slot, val id: String? = null) {
    constructor(meal: Meal, planned: Boolean) : this(planned, meal.date, meal.slot, meal.id)
}

internal object Routes {
    const val HOME = "diet/home?tab={tab}&add={add}"
    const val ADD_WEIGHT = "diet/home?tab=WEIGHT&add=true"

    /** A meal you eat now. */
    const val LOG = "diet/log"
    const val MEAL = "diet/meal/{date}/{slot}?planned={planned}&id={id}"
    const val SETTINGS = "diet/settings"
    const val CLASSES = "diet/classes/{date}?id={id}"

    /** With [id], that class is open. */
    fun classes(date: LocalDate, id: String? = null) = "diet/classes/$date" + id?.let { "?id=$it" }.orEmpty()
    fun home(tab: HomeTab) = "diet/home?tab=${tab.name}"
    fun meal(ref: MealRef) = "diet/meal/${ref.date}/${ref.slot.name}?planned=${ref.planned}" + ref.id?.let { "&id=$it" }.orEmpty()
}
