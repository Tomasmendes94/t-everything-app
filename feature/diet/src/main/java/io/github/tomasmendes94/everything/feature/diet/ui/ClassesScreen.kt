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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.DateColumn
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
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
import java.time.Duration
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
    var updated by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val planned = collected(date) { repository.activity(Days(date, date)) }?.get(date)?.sport

    TScreen(
        "Find a class", onBack, subtitle = listOfNotNull(updated.takeIf { commute != null }, "Urban Sports Club").joinToString(" · "),
        actions = { if (commute != null) IconAction(TIcons.Refresh, "Look again", { scope.launch { urbanSports.forget(date); tries++ } }) },
    ) {
        SheetColumn {
            Stepper(
                if (date > today.plusDays(1)) date.short() else "${date.relative(today)}, ${date.dayMonth()}", previous = "Day before", next = "Day after", onStep = { if (date.plusDays(it) >= today) steps += it },
                back = "Back to ${startDate.relative(today)}", onReset = { steps = 0 }.takeIf { steps != 0L },
            )
            planned?.let { PlannedNote(it, onRemove = { repository.planActivity(date, null) }) }
            when {
                settings == null -> Unit
                commute == null -> CommuteSection(settings, repository, urbanSports, isMain = true)
                else -> Found(date, today, settings.membership, commute, tries, startId, repository, urbanSports, onPlan = repository::planClass, onUpdated = { updated = it })
            }
        }
    }
}

@Composable
private fun PlannedNote(sport: PlannedClass, onRemove: () -> Unit) {
    val context = LocalContext.current
    Note(if (sport.gone) Tone.Warn else Tone.Good) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sport.gone) TIcon(TIcons.Warning, null, tint = Tone.Warn.ink)
            Text("Planned: ${sport.name}, ${sport.start.format(HOUR)}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            LinkButton("Open", onClick = { context.openClass(sport.id) }, Modifier.semantics { contentDescription = "Open in Urban Sports Club" }, goes = false)
        }
        Text(listOfNotNull(sport.studio, sport.cancelText().takeIf { !sport.gone }).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        if (sport.gone) Text(GONE, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Quiet("Removing it here does not cancel a booking.", Modifier.weight(1f))
            QuietButton("Remove from plan", onRemove)
        }
    }
}

private const val GONE = "It is no longer on the timetable. If you booked it, look in Urban Sports Club whether it was cancelled."

/** For a day whose class is gone. */
@Composable
internal fun GoneNote() = Note(Tone.Warn, GONE, title = "Class gone")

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
    /** From when the list is, or null when there is none yet. */
    onUpdated: (String?) -> Unit,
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
    val updated = answer?.let { if (live != null) "Updated ${it.at.moment()}" else "List of ${it.at.moment()}" }
    LaunchedEffect(updated) { onUpdated(updated) }
    problem?.let {
        Note(Tone.Bad, if (answer == null) it else "$it This is the list of ${answer.at.moment()}.", title = "Not updated", action = "Try again", onAction = { again++ })
    }
    if (problem == null && live == null) {
        Quiet(if (answer == null) "Looking at Urban Sports Club. The first time takes a little longer." else "Looking for what changed…")
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (answer == null) return

    val open = answer.classes.filter { date > today || it.sport.start > LocalTime.now() }
    val kinds = open.map { it.sport.kind }.distinct().sorted()
    val wanted = kind?.takeIf { it in kinds }
    if (kinds.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(wanted == null, onClick = { kind = null }, label = "All")
        kinds.forEach { ChoiceChip(it == wanted, onClick = { kind = it }, label = it) }
    }
    val (early, late) = open.filter { wanted == null || it.sport.kind == wanted }.partition { !date.isWeekend && it.sport.start < AFTER_WORK }
    Column {
        Rule()
        if (date.isWeekend) SectionHeader("Near home") else NotedHeader("After ${AFTER_WORK.format(HOUR)}", "Near your way home")
        if (late.isEmpty()) Text("No classes that you can go to.", Modifier.padding(bottom = 12.dp))
        ClassRows(late, onChoose = { chosen = it })
        if (early.isNotEmpty()) {
            Rule()
            SectionHeader("Earlier (${early.size})", if (showEarly) "Hide" else "Show", goes = false) { showEarly = !showEarly }
            if (showEarly) ClassRows(early, onChoose = { chosen = it })
        }
    }
    if (answer.unplaced > 0) Quiet("Left out: ${answer.unplaced} ${if (answer.unplaced == 1) "studio" else "studios"} that T could not find on the map.")
    chosen?.let { ClassDialog(it, date, membership, urbanSports, onPlan, onDismiss = { chosen = null }) }
}

/** When, what and where, and how many places are left. */
@Composable
internal fun ClassRows(classes: List<NearbyClass>, onChoose: (NearbyClass) -> Unit) = classes.forEach { nearby ->
    val sport = nearby.sport
    TRow(onClick = { onChoose(nearby) }) {
        DateColumn(sport.start.format(HOUR), 48.dp)
        Column(Modifier.weight(1f)) {
            Text(sport.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Quiet("${sport.studio} · ${kmText(nearby.km)}")
            if (nearby.further) Tag("A bit further", Tone.Warn)
        }
        Column(horizontalAlignment = Alignment.End) {
            sport.spots?.let { Tag(if (it == 0) "Full" else "$it left", if (it == 0) Tone.Plain else if (it == 1) Tone.Warn else Tone.Good) }
            val minutes = Duration.between(sport.start, sport.end).toMinutes()
            if (minutes > 0) Quiet("$minutes min")
        }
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
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                SecondButton(onClick = { context.openClass(sport.id) }) { Text("Book in Urban Sports Club") }
            }
        },
        confirmButton = {
            // Waits for the details, because the reminder needs them.
            PrimaryButton(enabled = details != null || problem != null, onClick = { onPlan(planned); onDismiss() }) { Text("Add to plan") }
        },
        dismissButton = { QuietButton("Close", onDismiss) },
    )
}

/** Where you live and work, and your membership. */
@Composable
internal fun CommuteSection(settings: DietSettings, repository: DietRepository, urbanSports: UrbanSports, /** The screen is about this. */ isMain: Boolean = false) {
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
        problem?.let { Note(Tone.Bad, it) }
        if (home.trim() != saved?.home || work.trim() != saved.work) {
            val enabled = !busy && home.isNotBlank() && work.isNotBlank()
            val save: () -> Unit = {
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
            }
            val words: @Composable RowScope.() -> Unit = { Text(if (busy) "Looking…" else "Save route") }
            if (isMain) PrimaryButton(save, enabled = enabled, content = words) else SecondButton(save, enabled = enabled, content = words)
        }
        Text("Membership through your employer", style = MaterialTheme.typography.labelMedium)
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
