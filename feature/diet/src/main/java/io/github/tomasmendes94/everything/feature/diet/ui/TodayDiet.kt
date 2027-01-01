package io.github.tomasmendes94.everything.feature.diet.ui

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.BigFigure
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Scale
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Stat
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.Routes
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import io.github.tomasmendes94.everything.feature.diet.data.Tip
import io.github.tomasmendes94.everything.feature.diet.data.UrbanSports
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import io.github.tomasmendes94.everything.feature.diet.domain.Eaten
import io.github.tomasmendes94.everything.feature.diet.domain.NearbyClass
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.isDayOff
import io.github.tomasmendes94.everything.feature.diet.domain.nextClasses
import io.github.tomasmendes94.everything.feature.diet.domain.slotAt
import io.github.tomasmendes94.everything.feature.diet.domain.usualBurned
import io.github.tomasmendes94.everything.feature.diet.domain.usualSearch
import io.github.tomasmendes94.everything.feature.diet.domain.weightReminders
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.delay

/** The top of the Today screen. What you do most is here, where the rest of the day does not move it. */
@Composable
internal fun TodayFigures(
    repository: DietRepository, lastChange: LastChange, burned: Boolean, steps: Boolean, weight: Boolean,
    onOpen: (HomeTab) -> Unit, onOpenMeal: (MealRef) -> Unit,
) {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }?.let(Eaten::of)
    val days = collected(today) { repository.overview(today, 7) }?.days
    val usual = days?.let(::usualBurned)
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    var addingWeight by remember { mutableStateOf(false) }

    Column {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            val kcal = eaten?.let { number(it.kcal) } ?: "…"
            val said = "$kcal kcal eaten" + usual?.let { ", of ${it.text()} you burn on a usual day" }.orEmpty()
            BigFigure(kcal, "kcal eaten", Modifier.clickable { onOpen(HomeTab.DAY) }.clearAndSetSemantics { contentDescription = said })
            if (burned) Column(Modifier.clickable { onOpen(HomeTab.BALANCE) }.heightIn(min = 48.dp), horizontalAlignment = Alignment.End) {
                Text(usual?.text() ?: "–", style = MaterialTheme.typography.titleMedium)
                Quiet("Usual daily burn")
            }
        }
        // Without knowing what you burn, there is nothing to measure it against.
        if (eaten != null && usual != null) Scale(eaten.kcal.toFloat() / usual.kcal, Tone.Good)

        // On the days of the reminder, until you did.
        val isDue = weighing?.let { weightReminders(it.settings, it.weights, today, today, route = "").isNotEmpty() } == true
        val last = weighing?.weights?.lastOrNull()
        val lastDay = last?.date?.let { if (it >= today.minusDays(1)) it.relative(today).lowercase() else it.dayMonth() }
        val stepsStat: @Composable (Modifier) -> Unit = {
            Stat(TIcons.Steps, days?.last()?.measured?.steps?.let(::number) ?: "–", "Steps today", Tone.Good, onClick = { onOpen(HomeTab.BALANCE) }, it)
        }
        val weightStat: @Composable (Modifier) -> Unit = {
            Stat(
                TIcons.Weight, if (isDue) "Add weight" else last?.let { formatKg(it.kg) } ?: "–",
                listOfNotNull(if (isDue && last != null) formatKg(last.kg) else "Weight", lastDay).joinToString(" · "), Tone.Good,
                onClick = { if (isDue) addingWeight = true else onOpen(HomeTab.WEIGHT) }, it,
            )
        }
        if (steps && weight && LocalDensity.current.fontScale <= 1.3f) Row(verticalAlignment = Alignment.CenterVertically) {
            stepsStat(Modifier.weight(1f))
            VerticalDivider(Modifier.height(44.dp), color = MaterialTheme.colorScheme.outlineVariant)
            weightStat(Modifier.weight(1f).padding(start = 20.dp))
        } else {
            if (steps) stepsStat(Modifier.fillMaxWidth())
            if (weight) weightStat(Modifier.fillMaxWidth())
        }

        Row(Modifier.padding(top = 4.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            PrimaryButton(onClick = { onOpenMeal(MealRef(planned = false, today, slotAt(LocalTime.now()))) }, Modifier.weight(1.6f).fillMaxHeight()) {
                ButtonIcon(TIcons.Add)
                Text("Log a meal")
            }
            SecondButton(onClick = { onOpen(HomeTab.DAY) }, Modifier.weight(1f).fillMaxHeight()) { Text("Open day") }
        }
        lastChange.change?.let { change ->
            LaunchedEffect(change) {
                delay(8_000)
                lastChange.forget(change)
            }
            Note(Tone.Good, change.text, Modifier.padding(top = 10.dp), action = "Undo", onAction = { change.undo(); lastChange.forget(change) })
        }
    }
    if (addingWeight) WeightDialog(weighing?.weights.orEmpty(), today, today, repository, onDismiss = { addingWeight = false })
}

/** What you do today, classes that you could go to, and the tip. */
@Composable
internal fun TodayFitness(
    repository: DietRepository, urbanSports: UrbanSports, most: Int, tips: Boolean,
    onFindClass: (LocalDate, String?) -> Unit, onOpenDay: () -> Unit,
) {
    val today = rememberToday()
    val tip = collected(today) { repository.tips(today) }?.firstOrNull()?.takeIf { tips && !it.dismissed && it.date > today.minusDays(7) }

    Column {
        SectionHeader("Fitness", "Find a class") { onFindClass(today, null) }
        Plans(repository, today, onFindClass, onOpenDay)
        NextClasses(repository, urbanSports, today, most, onFindClass)
        tip?.let {
            Note(Tone.Good, it.text, Modifier.padding(top = 5.dp, bottom = 3.dp), title = "Tip of the week", action = "Got it", isQuiet = true, onAction = { repository.dismissTip(it) })
        }
    }
}

/** The activity of today, and the next class that you planned. */
@Composable
private fun Plans(repository: DietRepository, today: LocalDate, onFindClass: (LocalDate, String?) -> Unit, onOpenDay: () -> Unit) {
    val activity = collected(today) { repository.activity(Days(today, today)) }?.get(today)
    val classes by repository.classes.collectAsStateWithLifecycle()
    var planning by remember { mutableStateOf(false) }
    val exercise = activity?.measured?.exerciseMinutes?.takeIf { it > 0 }?.let { "$it min exercise so far" }
    val next = classes?.firstOrNull { it.date > today }
    val hasToday = activity?.plan != null || exercise != null
    if (hasToday) {
        val sport = activity?.sport
        TRow(onClick = { if (sport != null) onFindClass(today, null) else onOpenDay() }, line = false) {
            ActivityIcon(sport)
            TwoLines(activity?.plan ?: "Exercise", listOfNotNull("Planned for today".takeIf { activity?.plan != null }, sport?.notice(), exercise).joinToString(" · "), maxLines = 2)
            if (sport != null) Go() else IconAction(TIcons.Edit, "Change the activity of today", { planning = true }, tint = MaterialTheme.colorScheme.primary)
        }
    }
    next?.let {
        TRow(onClick = { onFindClass(it.date, null) }, line = hasToday) {
            ActivityIcon(it)
            TwoLines(it.plan, listOfNotNull("Planned, ${if (it.date == today.plusDays(1)) "tomorrow" else it.date.short()}", it.notice()).joinToString(" · "), maxLines = 2)
            Go()
        }
    }
    if (planning) {
        ActivityDialog(today, today, activity?.plan, onSave = { repository.planActivity(today, it) }, onFindClass = { onFindClass(it, null) }, onDismiss = { planning = false })
    }
}

/** A runner, or a warning for a class that is no longer there. */
@Composable
private fun ActivityIcon(sport: PlannedClass? = null) =
    if (sport?.gone == true) TIcon(TIcons.Warning, null, Modifier.size(30.dp), tint = Tone.Warn.ink) else TIcon(TIcons.Run, null, Modifier.size(30.dp), tint = Tone.Good.ink)

private fun PlannedClass.notice(): String? = if (gone) "No longer on the timetable" else cancelText()

/** The first [most] classes near your way, from the timetable that backend/classes keeps: Today itself asks no website. */
@Composable
private fun NextClasses(repository: DietRepository, urbanSports: UrbanSports, today: LocalDate, most: Int, onFindClass: (LocalDate, String?) -> Unit) {
    val settings = repository.weighing.collectAsStateWithLifecycle().value?.settings ?: return
    val commute = settings.commute
    if (commute == null) {
        TRow(onClick = { onFindClass(today, null) }) {
            TIcon(TIcons.Place, null, Modifier.size(30.dp), tint = Tone.Good.ink)
            TwoLines("Set your way home", "Then T shows classes near it here", maxLines = 2)
            Go()
        }
        return
    }
    val planned = repository.classes.collectAsStateWithLifecycle().value ?: return
    // A class starts, so what is left of today changes.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LifecycleResumeEffect(Unit) {
        now = LocalDateTime.now()
        onPauseOrDispose { }
    }
    val days = listOf(today, today.plusDays(1))
    val timetables = days.map { day -> collected(day) { repository.timetable(day) }?.takeIf { it.date == day } }
    if (timetables.any { it == null }) return
    var found by remember { mutableStateOf<List<Pair<LocalDate, List<NearbyClass>>>?>(null) }
    LaunchedEffect(timetables, settings.membership, commute) {
        found = timetables.filterNotNull().map { stored ->
            stored.date to stored.timetable?.let { urbanSports.findIn(it).classes(usualSearch(stored.date), settings.membership, commute) }.orEmpty()
        }
    }
    val (day, classes) = nextClasses(found ?: return, planned.mapTo(HashSet()) { it.date }, now, most) ?: run {
        Quiet("No other classes known for today and tomorrow. Tap Find a class to look now.", Modifier.padding(vertical = 8.dp))
        return
    }
    Quiet("${day.relative(today)}, near ${if (day.isDayOff) "home" else "your way home"}", Modifier.padding(top = 10.dp, bottom = 8.dp))
    ClassRows(classes, onChoose = { onFindClass(day, it.sport.id) })
}

@Composable
internal fun healthLine(repository: DietRepository): Line? {
    val today = rememberToday()
    val eaten = collected(today) { repository.eaten(Days(today, today)) }?.let(Eaten::of) ?: return null
    val steps = collected(today) { repository.activity(Days(today, today)) }?.get(today)?.measured?.steps
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    if (weighing?.let { weightReminders(it.settings, it.weights, today, today, route = "").isNotEmpty() } == true) {
        return Line("Time to weigh yourself", isNeeded = true, Routes.ADD_WEIGHT)
    }
    return Line(listOfNotNull("${number(eaten.kcal)} kcal eaten", steps?.let { "${number(it)} steps" }).joinToString(" · "))
}
