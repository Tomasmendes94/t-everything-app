package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class HomeTab(val title: String) { DAY("Day"), WEEK("Week"), BALANCE("Balance"), WEIGHT("Weight") }

@Composable
internal fun HomeScreen(
    repository: DietRepository,
    lastChange: LastChange,
    startTab: HomeTab,
    /** Opens the weight to type, on the tab for it. */
    addWeight: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMeal: (MealRef) -> Unit,
    onFindClass: (LocalDate) -> Unit,
) {
    // A reminder can ask for another tab while this screen is already open.
    var tab by rememberSaveable(startTab, addWeight) { mutableStateOf(startTab) }
    var addingWeight by rememberSaveable(startTab, addWeight) { mutableStateOf(addWeight) }
    val today = rememberToday()
    // As days from today, so that "today" stays today when T was open overnight.
    var dayOffset by rememberSaveable { mutableLongStateOf(0) }
    var weekOffset by rememberSaveable { mutableLongStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun say(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    val change = lastChange.change
    LaunchedEffect(change) {
        if (change == null) return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(change.text, actionLabel = "Undo", duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) change.undo()
        lastChange.forget(change)
    }

    fun logPlanned(meal: Meal) {
        repository.saveEaten(meal.copy(added = System.currentTimeMillis()))
        lastChange.set("${meal.name}: logged as eaten") { repository.deleteEaten(meal.id) }
    }

    fun openDay(date: LocalDate) {
        dayOffset = ChronoUnit.DAYS.between(today, date)
        tab = HomeTab.DAY
    }

    TScreen(
        "Health", Tint.Health, onBack,
        actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") } },
        snackbar = snackbar,
        header = { SegmentedTabs(HomeTab.entries.map { it.title }, tab.ordinal, onSelect = { tab = HomeTab.entries[it] }) },
    ) {
        when (tab) {
            HomeTab.DAY -> DayTab(
                repository, today.plusDays(dayOffset), today,
                onStep = { dayOffset += it },
                onToday = { dayOffset = 0 },
                onOpenMeal = onOpenMeal,
                onFindClass = onFindClass,
                onLogPlanned = ::logPlanned,
            )
            HomeTab.WEEK -> WeekTab(
                repository, today.plusWeeks(weekOffset), today,
                onStep = { weekOffset += it },
                onThisWeek = { weekOffset = 0 },
                onOpenDay = ::openDay,
                onOpenMeal = onOpenMeal,
                onFindClass = onFindClass,
                onLogPlanned = ::logPlanned,
                say = { say(it) },
            )
            HomeTab.BALANCE -> BalanceTab(repository, today, onOpenSettings, onOpenDay = ::openDay)
            HomeTab.WEIGHT -> WeightTab(repository, today, add = addingWeight, onAdding = { addingWeight = false })
        }
    }
}

/** What a tap on a planned meal does: log it, or change it while its day has not come yet. */
internal fun tapPlanned(meal: Meal, today: LocalDate, onLogPlanned: (Meal) -> Unit, onOpenMeal: (MealRef) -> Unit) =
    if (meal.date > today) onOpenMeal(MealRef(meal, planned = true)) else onLogPlanned(meal)
