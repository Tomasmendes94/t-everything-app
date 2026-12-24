package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class HomeTab(val title: String) { DAY("Day"), WEEK("Week"), BALANCE("Balance"), WEIGHT("Weight") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    repository: DietRepository,
    startTab: HomeTab,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMeal: (MealRef) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    val today = rememberToday()
    // As days from today, so that "today" stays today when T was open overnight.
    var dayOffset by rememberSaveable { mutableLongStateOf(0) }
    var weekOffset by rememberSaveable { mutableLongStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun say(message: String, undo: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = undo?.let { "Undo" }, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }

    fun logPlanned(meal: Meal) {
        repository.saveEaten(meal.copy(added = System.currentTimeMillis()))
        say("${meal.name}: logged as eaten") { repository.deleteEaten(meal.id) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Health") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                HomeTab.entries.forEach { Tab(selected = tab == it, onClick = { tab = it }, text = { Text(it.title) }) }
            }
            when (tab) {
                HomeTab.DAY -> DayTab(
                    repository, today.plusDays(dayOffset), today,
                    onStep = { dayOffset += it },
                    onOpenMeal = onOpenMeal,
                    onLogPlanned = ::logPlanned,
                )
                HomeTab.WEEK -> WeekTab(
                    repository, today.plusWeeks(weekOffset), today,
                    onStep = { weekOffset += it },
                    onOpenMeal = onOpenMeal,
                    onLogPlanned = ::logPlanned,
                    say = { say(it) },
                )
                HomeTab.BALANCE -> BalanceTab(repository, today, onOpenSettings)
                HomeTab.WEIGHT -> WeightTab(repository, today)
            }
        }
    }
}

/** What a tap on a planned meal does: log it, or change it while its day has not come yet. */
internal fun tapPlanned(meal: Meal, today: LocalDate, onLogPlanned: (Meal) -> Unit, onOpenMeal: (MealRef) -> Unit) =
    if (meal.date > today) onOpenMeal(MealRef(meal, planned = true)) else onLogPlanned(meal)
