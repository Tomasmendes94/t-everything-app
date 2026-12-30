package io.github.tomasmendes94.everything.feature.diet.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.data.ClassesException
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.FoundClasses
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import io.github.tomasmendes94.everything.feature.diet.data.UrbanSports
import io.github.tomasmendes94.everything.feature.diet.domain.AFTER_WORK
import io.github.tomasmendes94.everything.feature.diet.domain.ClassDetails
import io.github.tomasmendes94.everything.feature.diet.domain.Commute
import io.github.tomasmendes94.everything.feature.diet.domain.Membership
import io.github.tomasmendes94.everything.feature.diet.domain.NearbyClass
import io.github.tomasmendes94.everything.feature.diet.domain.SportClass
import io.github.tomasmendes94.everything.feature.diet.domain.classLink
import io.github.tomasmendes94.everything.feature.diet.domain.isWeekend
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** Classes of Urban Sports Club near your way home, to choose one as the activity of a day. Starts with the class [startId] open. */
@Composable
internal fun ClassesScreen(repository: DietRepository, urbanSports: UrbanSports, startDate: LocalDate, startId: String?, onBack: () -> Unit) {
    val settings = repository.weighing.collectAsStateWithLifecycle().value?.settings
    val commute = settings?.commute
    val today = rememberToday()
    var steps by rememberSaveable { mutableLongStateOf(0) }
    val date = startDate.plusDays(steps)
    var tries by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val planned = collected(date) { repository.activity(Days(date, date)) }?.get(date)?.sport

    TScreen(
        "Find a class", Tint.Health, onBack,
        actions = {
            if (commute != null) IconButton(onClick = { scope.launch { urbanSports.forget(date); tries++ } }) {
                Icon(Icons.Default.Refresh, contentDescription = "Look again")
            }
        },
    ) {
        SheetColumn {
            Stepper(
                date.relative(today), previous = "Day before", next = "Day after", onStep = { if (date.plusDays(it) >= today) steps += it },
                back = "Back to ${startDate.relative(today)}", onReset = { steps = 0 }.takeIf { steps != 0L },
            )
            planned?.let { PlannedTile(it, onRemove = { repository.planActivity(date, null) }) }
            when {
                settings == null -> Unit
                commute == null -> CommuteSection(settings, repository, urbanSports)
                else -> Found(date, today, settings.membership, commute, tries, startId, repository, urbanSports, onPlan = repository::planClass)
            }
        }
    }
}

@Composable
private fun PlannedTile(sport: PlannedClass, onRemove: () -> Unit) {
    val context = LocalContext.current
    Tile(Modifier.fillMaxWidth(), color = Tone.Violet.soft) {
        Text("Your plan", style = MaterialTheme.typography.labelLarge)
        Text(sport.plan, style = MaterialTheme.typography.titleMedium)
        if (sport.gone) Text("It is no longer on the timetable. If you booked it, look in Urban Sports Club whether it was cancelled.")
        else sport.cancelText()?.let { Text(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { context.openClass(sport.id) }) { Text("Open in Urban Sports Club") }
            TextButton(onClick = onRemove) { Text("Remove from plan") }
        }
        Text("Removing it here does not cancel a booking.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Found(
    date: LocalDate,
    today: LocalDate,
    membership: Membership,
    commute: Commute,
    tries: Int,
    startId: String?,
    repository: DietRepository,
    urbanSports: UrbanSports,
    onPlan: (PlannedClass) -> Unit,
) {
    var again by remember { mutableIntStateOf(0) }
    // Starts empty for another day, so that you never see the classes of the day before.
    var live by remember(date, membership, commute, tries, again) { mutableStateOf<FoundClasses?>(null) }
    var saved by remember(date, membership, commute) { mutableStateOf<FoundClasses?>(null) }
    var problem by remember(date, membership, commute, tries, again) { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var showEarly by rememberSaveable { mutableStateOf(false) }
    var chosen by remember(date) { mutableStateOf<NearbyClass?>(null) }
    var opened by rememberSaveable { mutableStateOf(startId == null) }

    LaunchedEffect(date, membership, commute, tries, again) {
        try {
            live = urbanSports.find(date, membership, commute)
        } catch (e: ClassesException) {
            problem = e.message
        }
    }
    val timetable = collected(date) { repository.timetable(date) }?.takeIf { it.date == date }?.timetable
    LaunchedEffect(timetable, membership, commute, problem) {
        // Before T knows the place of any studio, this has nothing to show.
        saved = timetable?.let { urbanSports.findIn(it, date, membership, commute) }?.takeIf { it.classes.isNotEmpty() || it.unplaced == 0 }
    }

    val answer = live ?: saved
    LaunchedEffect(answer) {
        if (opened) return@LaunchedEffect
        answer?.classes?.firstOrNull { it.sport.id == startId }?.let { chosen = it; opened = true }
    }
    problem?.let {
        Text(if (answer == null) it else "$it This is the list of ${answer.at.moment()}.")
        FilledTonalButton(onClick = { again++ }) { Text("Try again") }
    }
    when {
        problem != null -> Unit
        answer == null -> Text("Looking at Urban Sports Club. The first time takes a little longer.")
        live == null -> Text("The list of ${answer.at.moment()}. Looking for what changed…", style = MaterialTheme.typography.bodySmall)
        else -> Text("Updated ${answer.at.moment()}", style = MaterialTheme.typography.bodySmall)
    }
    if (problem == null && live == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (answer == null) return

    val open = answer.classes.filter { date > today || it.sport.start > LocalTime.now() }
    val kinds = open.map { it.sport.kind }.distinct().sorted()
    val wanted = kind?.takeIf { it in kinds }
    if (kinds.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(wanted == null, onClick = { kind = null }, label = "All")
        kinds.forEach { ChoiceChip(it == wanted, onClick = { kind = it }, label = it) }
    }
    val (early, late) = open.filter { wanted == null || it.sport.kind == wanted }.partition { !date.isWeekend && it.sport.start < AFTER_WORK }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionHeader(if (date.isWeekend) "Near home" else "After ${AFTER_WORK.format(HOUR)}")
        if (late.isEmpty()) Text("No classes that you can go to.")
        ClassRows(late, onChoose = { chosen = it })
        if (early.isNotEmpty()) {
            SectionHeader("Earlier (${early.size})", if (showEarly) "Hide" else "Show") { showEarly = !showEarly }
            if (showEarly) ClassRows(early, onChoose = { chosen = it })
        }
    }
    if (answer.unplaced > 0) Text(
        "Left out: ${answer.unplaced} ${if (answer.unplaced == 1) "studio" else "studios"} that T could not find on the map.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    chosen?.let { ClassDialog(it, date, membership, urbanSports, onPlan, onDismiss = { chosen = null }) }
}

@Composable
internal fun ClassRows(classes: List<NearbyClass>, onChoose: (NearbyClass) -> Unit) = classes.forEachIndexed { index, nearby ->
    val sport = nearby.sport
    GroupRow(groupShape(index, classes.size), onClick = { onChoose(nearby) }) {
        Text(sport.start.format(HOUR), style = MaterialTheme.typography.titleMedium)
        TwoLines(sport.name, listOfNotNull(sport.studio, kmText(nearby.km), sport.spotsText()).joinToString(" · "), maxLines = 2)
        if (nearby.further) Tag("A bit further", Tone.Amber)
    }
}

@Composable
private fun ClassDialog(
    nearby: NearbyClass,
    date: LocalDate,
    membership: Membership,
    urbanSports: UrbanSports,
    onPlan: (PlannedClass) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sport = nearby.sport
    var details by remember { mutableStateOf<ClassDetails?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sport.id) {
        try {
            details = urbanSports.details(sport.id)
        } catch (e: ClassesException) {
            problem = e.message
        }
    }
    val planned = PlannedClass(date, sport.id, sport.name, sport.studio, sport.start, details?.cancelBy, details?.fee)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sport.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${date.short()}, ${sport.start.format(HOUR)}–${sport.end.format(HOUR)}")
                Text("${sport.studio} · ${kmText(nearby.km)}")
                details?.address?.let { Text(it) }
                sport.spotsText()?.let { Text(it) }
                details?.limits?.get(membership)?.let { Text("Visits with ${membership.name}: $it") }
                when {
                    problem != null -> Text("$problem Without the details, T cannot remind you to cancel in time.")
                    details == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> Text(planned.cancelText() ?: "The site does not say until when you can cancel, so T will not remind you.")
                }
                FilledTonalButton(onClick = { context.openClass(sport.id) }) { Text("Book in Urban Sports Club") }
            }
        },
        confirmButton = {
            // Waits for the details, because the reminder needs them.
            Button(enabled = details != null || problem != null, onClick = { onPlan(planned); onDismiss() }) { Text("Add to plan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Where you live and work, and your membership. */
@Composable
internal fun CommuteSection(settings: DietSettings, repository: DietRepository, urbanSports: UrbanSports) {
    val saved = settings.commute
    var home by rememberSaveable(saved?.home) { mutableStateOf(saved?.home.orEmpty()) }
    var work by rememberSaveable(saved?.work) { mutableStateOf(saved?.work.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    SectionCard("Classes on your way") {
        Text("T looks for classes of Urban Sports Club near your way between home and work by car, and in the weekend near home.")
        TTextField(home, { home = it }, Modifier.fillMaxWidth(), label = { Text("Home: street and town") }, singleLine = true)
        TTextField(work, { work = it }, Modifier.fillMaxWidth(), label = { Text("Work: street and town") }, singleLine = true)
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (home.trim() != saved?.home || work.trim() != saved.work) Button(
            enabled = !busy && home.isNotBlank() && work.isNotBlank(),
            onClick = {
                scope.launch {
                    busy = true
                    problem = null
                    try {
                        repository.setCommute(urbanSports.commute(home.trim(), work.trim()))
                    } catch (e: ClassesException) {
                        problem = e.message
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(if (busy) "Looking…" else "Save route") }
        Text("Membership through your employer")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Membership.entries.forEach { ChoiceChip(it == settings.membership, onClick = { repository.setMembership(it) }, label = it.name) }
        }
    }
}

/** Null when the site did not say. */
internal fun PlannedClass.cancelText(now: LocalDateTime = LocalDateTime.now()): String? = cancelBy?.let { by ->
    val day = if (by.toLocalDate() == now.toLocalDate()) "today, " else "${by.toLocalDate().short()}, "
    if (now < by) "Cancel for free until $day${by.format(HOUR)}" + fee?.let { ", then it costs $it" }.orEmpty()
    else "Too late to cancel for free" + fee?.let { ": it costs $it" }.orEmpty()
}

private fun SportClass.spotsText(): String? = when (spots) {
    null -> null
    0 -> "Full"
    1 -> "1 place left"
    else -> "$spots places left"
}

/** "07:10", or "Mon 4 Jan, 07:10" on another day. */
private fun Long.moment(): String {
    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
    return (if (at.toLocalDate() == LocalDate.now()) "" else "${at.toLocalDate().short()}, ") + at.format(HOUR)
}

private fun kmText(km: Double): String = String.format(Locale.getDefault(), "%.1f km", km)

private fun Context.openClass(id: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, classLink(id).toUri()))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, "There is no browser to open this", Toast.LENGTH_SHORT).show()
}
