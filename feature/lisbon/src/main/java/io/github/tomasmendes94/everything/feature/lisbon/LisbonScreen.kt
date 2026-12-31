package io.github.tomasmendes94.everything.feature.lisbon

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.PictureShape
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TwoLines
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** All in Portuguese, like the events themselves. */
@Composable
fun LisbonScreen(repository: LisbonRepository, onBack: () -> Unit) {
    val lastRun by repository.lastRun.collectAsStateWithLifecycle()
    val (today, tips) = rememberTips(repository)
    var chosenTab by rememberSaveable { mutableIntStateOf(0) }
    // The tab of a special event can go away while you look at it.
    val tab = if (tips == null || chosenTab < FIXED_TABS + tips.specials.size) chosenTab else 0
    var isMap by rememberSaveable { mutableStateOf(false) }
    // The tips that you tapped on the map: more than one when they are in the same place.
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    fun showMap(tip: Tip?) {
        chosen = listOfNotNull(tip?.id)
        isMap = true
    }
    BackHandler(isMap) { isMap = false }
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
    val counts = tips?.let { listOf(it.thisWeek.values.sumOf(List<Tip>::size), it.later.size, it.saved.size) + it.specials.values.map(List<Tip>::size) }
    TScreen(
        "Lisboa", onBack, subtitle = lastRun?.let(::updated), snackbar = snackbar,
        // The map gets the room of the picture.
        scene = Scene.LISBON.takeUnless { isMap },
        actions = {
            if (isMap) IconAction(TIcons.Contents, "Ver a lista", { isMap = false }) else IconAction(R.drawable.ic_map, "Ver o mapa", { showMap(null) })
        },
        part = tab,
        header = {
            val titles = listOf("Esta semana", "Mais tarde", "Guardados") + tips?.specials?.keys.orEmpty().map { it.title }
            SegmentedTabs(titles.mapIndexed { i, title -> if (counts == null) title else "$title (${counts[i]})" }, tab, onSelect = {
                chosenTab = it
                chosen = emptyList()
            })
        },
    ) {
        if (tips == null) return@TScreen
        val days = when (tab) {
            0 -> tips.thisWeek
            1 -> tips.later.groupBy { it.day(today) }
            2 -> tips.saved.groupBy { it.day(today) }
            else -> tips.specials.values.elementAt(tab - FIXED_TABS).groupBy { it.day(today) }
        }
        val nothing = when (tab) {
            0 -> "Nada para o resto desta semana. Há sugestões novas na segunda-feira de manhã."
            1 -> "Nada para reservar já."
            2 -> "Toca em Interessa-me numa sugestão para a guardares aqui."
            else -> "Ainda não há sugestões."
        }
        if (isMap) {
            TipMap(days.values.flatten(), today, chosen, onChoose = { chosen = it })
            return@TScreen
        }
        TipList(nothing, days, today) { tip, wide ->
            Event(
                tip, today, wide,
                onInterested = { repository.say(tip, if (tip.opinion == Opinion.INTERESTED) null else Opinion.INTERESTED) },
                onNo = { hide(tip) },
                onMap = tip.spot?.let { { showMap(tip) } },
            )
        }
    }
}

/** Under a heading for each day; side by side where there is room for two. */
@Composable
private fun TipList(nothing: String, days: Map<LocalDate, List<Tip>>, today: LocalDate, event: @Composable (Tip, Boolean) -> Unit) {
    if (days.isEmpty()) {
        Text(nothing, Modifier.padding(GUTTER), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    BoxWithConstraints {
        val wide = maxWidth >= 700.dp
        LazyVerticalGrid(
            GridCells.Fixed(if (wide) 2 else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = if (wide) 32.dp else GUTTER, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            days.forEach { (day, some) ->
                item(key = day.toString(), span = { GridItemSpan(maxLineSpan) }) { DayHeader(day, today) }
                items(some, key = { it.id }) { event(it, wide) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayHeader(day: LocalDate, today: LocalDate) =
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp), Arrangement.SpaceBetween) {
        Text(day.relative(today), Modifier.alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        // "Hoje" and "Amanhã" do not say which day it is.
        if (day <= today.plusDays(1)) {
            Text(
                day.format(FULL_DAY).replaceFirstChar { it.titlecase(PORTUGUESE) }, Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

/** The time, the price and the place are always in the same spot. A tap opens its page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Event(tip: Tip, today: LocalDate, wide: Boolean, onInterested: () -> Unit, onNo: () -> Unit, onMap: (() -> Unit)?) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable { openPage(context, tip) }) {
        Rule()
        Column(Modifier.padding(top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Picture(tip, 94.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(listOfNotNull(tip.time?.toString(), tip.kind.label).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = Palette.Teal)
                        tip.priceText()?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Palette.Teal) }
                    }
                    Text(tip.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val where = listOfNotNull(tip.whereText(), tip.moreText(today)?.replaceFirstChar { it.titlecase(PORTUGUESE) })
                    if (where.isNotEmpty() || onMap != null) {
                        Row(
                            if (onMap == null) Modifier else Modifier.fillMaxWidth().clickable(onClickLabel = "Ver no mapa", onClick = onMap).heightIn(min = 40.dp),
                            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                        ) {
                            Text(where.joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted)
                            if (onMap != null) TIcon(R.drawable.ic_map, "Ver no mapa", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            if (tip.big) Text(tip.sale(today), style = MaterialTheme.typography.labelMedium, color = Palette.Teal)
            if (tip.summary.isNotEmpty()) Text(tip.summary, style = MaterialTheme.typography.bodyMedium)
            tip.howToGetIn?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            val saved = tip.opinion == Opinion.INTERESTED
            FlowRow(Modifier.fillMaxWidth(), if (wide) Arrangement.spacedBy(32.dp) else Arrangement.SpaceBetween) {
                LinkButton(
                    if (saved) "Guardado" else "Interessa-me", onInterested, Modifier.align(Alignment.CenterVertically),
                    goes = false, icon = if (saved) TIcons.HeartFull else TIcons.Heart,
                )
                TextButton(onNo, Modifier.align(Alignment.CenterVertically), colors = ButtonDefaults.textButtonColors(contentColor = muted), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    TIcon(TIcons.Close, null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text("Não é para mim")
                }
                Box(if (wide) Modifier.weight(1f) else Modifier, Alignment.CenterEnd) {
                    IconAction(TIcons.CalendarAdd, "Pôr no calendário", { open(context, tip.forCalendar(today)) }, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** The picture of its page. The icon of its kind is behind it, for when there is none or it does not load. */
@Composable
internal fun Picture(tip: Tip, size: Dp) {
    Box(Modifier.size(size).clip(PictureShape).background(Palette.Sky), Alignment.Center) {
        TIcon(tip.kind.icon, null, Modifier.size(size * 0.46f), tint = Palette.Navy)
        if (tip.image != null) AsyncImage(tip.image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** On Today: the next [most] of this week. */
@Composable
fun TodayLisbon(repository: LisbonRepository, most: Int, onOpen: () -> Unit) {
    val (today, tips) = rememberTips(repository)
    SectionHeader("Lisboa", "Ver tudo", onAction = onOpen)
    val next = (tips ?: return).next().take(most)
    if (next.isEmpty()) {
        Text(NEW_ON_MONDAY, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column {
        next.forEachIndexed { index, tip ->
            TRow(onOpen, line = index > 0) {
                Picture(tip, 52.dp)
                TwoLines(tip.title, listOfNotNull(tip.whenText(today), tip.whereText()).joinToString(" · "))
                Go()
            }
        }
    }
}

@Composable
internal fun lisbonLine(repository: LisbonRepository): Line? {
    val (today, tips) = rememberTips(repository)
    val tip = (tips ?: return null).next().firstOrNull() ?: return Line(NEW_ON_MONDAY)
    // Something you marked, and today is the day.
    return Line("${tip.title} · ${tip.day(today).relative(today)}", isNeeded = tip.opinion == Opinion.INTERESTED && tip.day(today) <= today)
}

/** This week, with what you marked first, also for a special event. */
internal fun Tips.next(): List<Tip> = (thisWeek.values.flatten() + specials.values.flatten().filter { it.opinion == Opinion.INTERESTED }).sortedBy { it.opinion == null }

private const val FIXED_TABS = 3

private const val NEW_ON_MONDAY = "Há sugestões novas na segunda-feira"
private val PORTUGUESE = Locale.forLanguageTag("pt-PT")
private val FULL_DAY = DateTimeFormatter.ofPattern("EEEE, d MMM", PORTUGUESE)
private val DAY = DateTimeFormatter.ofPattern("EEE, d MMM", PORTUGUESE)
private val UPDATED = DateTimeFormatter.ofPattern("EEE, d MMM, HH:mm", PORTUGUESE)

private fun LocalDate.relative(today: LocalDate) = when (this) {
    today -> "Hoje"
    today.plusDays(1) -> "Amanhã"
    else -> format(DAY).replaceFirstChar { it.titlecase(PORTUGUESE) }
}

internal fun Tip.whenText(today: LocalDate): String {
    val day = day(today).relative(today) + moreText(today)?.let { " $it" }.orEmpty()
    return listOfNotNull(day, time?.toString()).joinToString(" · ")
}

/** The days after the next one, or null when that is the only one. */
internal fun Tip.moreText(today: LocalDate): String? {
    val next = day(today)
    val more = days.count { it > next }
    return when {
        more == 0 -> null
        // Every day up to the last one.
        next.plusDays(more.toLong()) == days.last() -> "até ${days.last().format(DAY)}"
        else -> "e mais $more ${if (more == 1) "dia" else "dias"}"
    }
}

internal fun Tip.whereText(): String? {
    // The town, unless the name of the place has it already or it is the city itself.
    val town = area?.takeIf { !it.startsWith("Lisbo", ignoreCase = true) && place?.contains(it, ignoreCase = true) != true }
    return listOfNotNull(place, town).joinToString(" · ").ifEmpty { null }
}

/** The job writes "free", "€7", "from €7" and "€7 to €10" itself; anything else is in the words of the page. */
internal fun Tip.priceText(): String? = when {
    price == null -> null
    price == "free" -> "Grátis"
    OURS.matches(price) -> price.replace("from ", "Desde ").replace(" to ", " a ").replace(AMOUNT) { euros(it.groupValues[1]) }
    else -> price.replace(BARE) { euros(it.value) }
}

private val AMOUNT = Regex("""€(\d+(?:[.,]\d{1,2})?)""")
/** A price that the page starts with a number only, such as "5, preço normal". */
private val BARE = Regex("""^\d+(?:[.,]\d{1,2})?(?=, \D|$)""")
private val OURS = Regex("(from )?${AMOUNT.pattern}( to ${AMOUNT.pattern})?")

private fun euros(amount: String) = amount.replace(',', '.').toBigDecimal().setScale(2).toPlainString().replace('.', ',') + "\u00a0€"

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
    val day = day(today)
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

internal fun openPage(context: Context, tip: Tip) = open(context, Intent(Intent.ACTION_VIEW, tip.link.toUri()))

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser or calendar on this device.
    }
}

/** Today, and the tips as they are now: T may have been open since yesterday, and a special event ends while you look. */
@Composable
private fun rememberTips(repository: LisbonRepository): Pair<LocalDate, Tips?> {
    val all by repository.tips.collectAsStateWithLifecycle()
    val specials by repository.specials.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(Instant.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = Instant.now() }
    val on = remember(specials, now) { specials.orEmpty().filter { it.until > now } }
    LaunchedEffect(on) {
        val end = on.minOfOrNull { it.until } ?: return@LaunchedEffect
        delay(Duration.between(Instant.now(), end).toMillis().coerceAtLeast(0) + 1)
        now = Instant.now()
    }
    val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
    return today to remember(all, today, on) { all?.sorted(today, on) }
}
