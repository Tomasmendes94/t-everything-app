package io.github.tomasmendes94.everything.feature.lisbon

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/** All in Portuguese, like the events themselves. */
@Composable
fun LisbonScreen(repository: LisbonRepository, onBack: () -> Unit) {
    val all by repository.tips.collectAsStateWithLifecycle()
    val lastRun by repository.lastRun.collectAsStateWithLifecycle()
    val today = rememberToday()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun hide(tip: Tip) {
        repository.say(tip, Opinion.NO)
        scope.launch {
            // Hiding a few in a row: only the last one can be undone.
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Escondido: ${tip.title}", actionLabel = "Anular", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) repository.say(tip, tip.opinion)
        }
    }
    TScreen(
        "Lisboa", Tint.Lisbon, onBack, subtitle = lastRun?.let(::updated), snackbar = snackbar,
        header = { SegmentedTabs(listOf("Esta semana", "Mais tarde", "Guardados"), tab, onSelect = { tab = it }) },
    ) {
        val tips = remember(all, today) { all?.sorted(today) } ?: return@TScreen
        val card: @Composable (Tip) -> Unit = { tip ->
            TipTile(
                tip, today,
                onInterested = { repository.say(tip, if (tip.opinion == Opinion.INTERESTED) null else Opinion.INTERESTED) },
                onNo = { hide(tip) },
            )
        }
        when (tab) {
            0 -> TipList("Nada para o resto desta semana. Há sugestões novas na segunda-feira de manhã.", tips.thisWeek.isEmpty()) {
                tips.thisWeek.forEach { (day, some) ->
                    item(day.toString()) { SectionHeader(day.relative(today)) }
                    items(some, key = { it.id }) { card(it) }
                }
            }
            1 -> TipList("Nada para reservar já.", tips.later.isEmpty()) { items(tips.later, key = { it.id }) { card(it) } }
            else -> TipList("Toca em Interessa-me numa sugestão para a guardares aqui.", tips.saved.isEmpty()) { items(tips.saved, key = { it.id }) { card(it) } }
        }
    }
}

@Composable
private fun TipList(nothing: String, empty: Boolean, content: LazyListScope.() -> Unit) {
    if (empty) {
        Text(nothing, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content,
    )
}

/** What it is on the left, when, where and how much next to it. A tap opens its page. */
@Composable
private fun TipTile(tip: Tip, today: LocalDate, onInterested: () -> Unit, onNo: () -> Unit) {
    val context = LocalContext.current
    Tile(Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth(), onClick = { open(context, Intent(Intent.ACTION_VIEW, tip.link.toUri())) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Picture(tip, 104.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(tip.kind.icon), contentDescription = null, Modifier.size(18.dp), tint = tip.kind.tone.ink)
                    Text(tip.kind.label, style = MaterialTheme.typography.labelMedium, color = tip.kind.tone.ink)
                }
                Text(tip.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Fact(R.drawable.ic_calendar_month, tip.whenText(today))
                tip.whereText()?.let { Fact(R.drawable.ic_place, it) }
                tip.priceText()?.let { Fact(R.drawable.ic_confirmation_number, it) }
            }
        }
        if (tip.big) Tag(tip.sale(today), Tone.Orange)
        if (tip.summary.isNotEmpty()) Text(tip.summary, style = MaterialTheme.typography.bodyMedium)
        tip.howToGetIn?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val saved = tip.opinion == Opinion.INTERESTED
            TextButton(onClick = onInterested, contentPadding = PaddingValues(end = 12.dp)) {
                Icon(painterResource(if (saved) R.drawable.ic_favorite_filled else R.drawable.ic_favorite), contentDescription = null, Modifier.size(20.dp))
                Text(if (saved) "Guardado" else "Interessa-me", Modifier.padding(start = 6.dp))
            }
            TextButton(onClick = onNo, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = null, Modifier.size(20.dp))
                Text("Não é para mim", Modifier.padding(start = 6.dp))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { open(context, tip.forCalendar(today)) }) {
                Icon(painterResource(R.drawable.ic_calendar_add_on), contentDescription = "Pôr no calendário", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** One thing to know about it, with an icon that says which. */
@Composable
private fun Fact(@DrawableRes icon: Int, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Icon(painterResource(icon), contentDescription = null, Modifier.padding(top = 1.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** The picture of its page. The icon of its kind is behind it, for when there is none or it does not load. */
@Composable
private fun Picture(tip: Tip, size: Dp) {
    val tone = tip.kind.tone
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 6)).background(tone.soft), Alignment.Center) {
        Icon(painterResource(tip.kind.icon), contentDescription = null, Modifier.size(size * 0.46f), tint = tone.ink)
        if (tip.image != null) AsyncImage(tip.image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** On Today: the next [most] of this week. */
@Composable
fun TodayLisbon(repository: LisbonRepository, most: Int, onOpen: () -> Unit) {
    val all by repository.tips.collectAsStateWithLifecycle()
    val today = rememberToday()
    SectionHeader("Lisboa", "Ver tudo", onOpen)
    val tips = remember(all, today) { all?.sorted(today) } ?: return
    val next = tips.next().take(most)
    if (next.isEmpty()) {
        Text(NEW_ON_MONDAY, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        next.forEachIndexed { index, tip ->
            GroupRow(groupShape(index, next.size), onOpen) {
                Picture(tip, 48.dp)
                TwoLines(tip.title, listOfNotNull(tip.whenText(today), tip.whereText()).joinToString(" · "))
            }
        }
    }
}

@Composable
internal fun lisbonLine(repository: LisbonRepository): Line? {
    val all = repository.tips.collectAsStateWithLifecycle().value ?: return null
    val today = rememberToday()
    val tip = all.sorted(today).next().firstOrNull() ?: return Line(NEW_ON_MONDAY)
    // Something you marked, and today is the day.
    return Line("${tip.title} · ${tip.next(today)?.relative(today)}", isNeeded = tip.opinion == Opinion.INTERESTED && tip.next(today) == today)
}

/** This week, with what you marked first. */
private fun Tips.next(): List<Tip> = thisWeek.values.flatten().sortedBy { it.opinion == null }

private const val NEW_ON_MONDAY = "Há sugestões novas na segunda-feira"
private val PORTUGUESE = Locale.forLanguageTag("pt-PT")
private val DAY = DateTimeFormatter.ofPattern("EEE, d MMM", PORTUGUESE)
private val UPDATED = DateTimeFormatter.ofPattern("EEE, d MMM, HH:mm", PORTUGUESE)

private fun LocalDate.relative(today: LocalDate) = when (this) {
    today -> "Hoje"
    today.plusDays(1) -> "Amanhã"
    else -> format(DAY).replaceFirstChar { it.titlecase(PORTUGUESE) }
}

internal fun Tip.whenText(today: LocalDate): String {
    val next = next(today) ?: days.last()
    val more = days.count { it > next }
    val day = next.relative(today) + when {
        more == 0 -> ""
        // Every day up to the last one.
        next.plusDays(more.toLong()) == days.last() -> " até ${days.last().format(DAY)}"
        else -> " e mais $more ${if (more == 1) "dia" else "dias"}"
    }
    return listOfNotNull(day, time?.toString()).joinToString(" · ")
}

internal fun Tip.whereText(): String? {
    // The town, unless the name of the place has it already or it is the city itself.
    val town = area?.takeIf { !it.startsWith("Lisbo", ignoreCase = true) && place?.contains(it, ignoreCase = true) != true }
    return listOfNotNull(place, town).joinToString(" · ").ifEmpty { null }
}

/** The job writes "free", "from €7" and "€7 to €10" itself; anything else is in the words of the page. */
internal fun Tip.priceText(): String? = when {
    price == null -> null
    price == "free" -> "Grátis"
    price.startsWith("from €") -> "Desde " + price.removePrefix("from ")
    else -> price.replace(Regex("^(€\\S+) to (€\\S+)$"), "$1 a $2")
}

internal fun Tip.sale(today: LocalDate): String = when {
    saleDay == null -> "Acabado de anunciar"
    saleDay > today -> "Bilhetes à venda a partir de ${saleDay.format(DAY)}"
    else -> "Bilhetes já à venda"
}

private fun updated(run: LastRun): String {
    val good = run.succeeded?.atZone(ZoneId.systemDefault())?.format(UPDATED)
    return when {
        run.failed -> if (good == null) "A última procura falhou" else "A última procura falhou. Atualizado $good"
        good == null -> "As primeiras sugestões chegam na segunda-feira"
        else -> "Atualizado $good"
    }
}

private fun Tip.forCalendar(today: LocalDate) = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
    val day = next(today) ?: days.last()
    val start = day.atTime(time ?: LocalTime.MIDNIGHT)
    // An event for the whole day is counted in UTC.
    val zone = if (time == null) ZoneOffset.UTC else ZoneId.of("Europe/Lisbon")
    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.atZone(zone).toInstant().toEpochMilli())
    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (if (time == null) start.plusDays(1) else start.plusHours(2)).atZone(zone).toInstant().toEpochMilli())
    putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, time == null)
    putExtra(CalendarContract.Events.TITLE, title)
    putExtra(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(place, area).joinToString(", "))
    putExtra(CalendarContract.Events.DESCRIPTION, link)
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser or calendar on this device.
    }
}

/** T may have been open since yesterday. */
@Composable
private fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    return today
}
