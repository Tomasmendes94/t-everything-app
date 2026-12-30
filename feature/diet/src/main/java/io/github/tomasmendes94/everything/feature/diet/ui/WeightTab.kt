package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.drawStop
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.parseKg
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

private const val CHART_DAYS = 90L

@Composable
internal fun WeightTab(repository: DietRepository, today: LocalDate, add: Boolean, onAdding: () -> Unit) {
    val weighing by repository.weighing.collectAsStateWithLifecycle()
    val weights = weighing?.weights.orEmpty()
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    // The weights have to be there first, because the dialog starts with the one of today.
    LaunchedEffect(add, weighing != null) {
        if (add && weighing != null) {
            editing = today
            onAdding()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, top = 12.dp, bottom = 24.dp)) {
            item(key = "summary") {
                val recent = weights.filter { it.date > today.minusDays(CHART_DAYS) }
                val last = weights.lastOrNull()
                if (last == null) {
                    Text(if (weighing == null) "Loading…" else "No weights yet.", Modifier.padding(bottom = 12.dp))
                } else {
                    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Quiet(last.date.relative(today))
                        if (recent.size >= 2) {
                            val change = last.kg - recent.first().kg
                            Tag("${signedKg(change)} since ${recent.first().date.dayMonth()}", if (change <= 0) Tone.Good else Tone.Plain)
                        }
                    }
                    Figure(formatKg(last.kg).removeSuffix(" kg"), "kg", MaterialTheme.typography.displayLarge)
                }
                if (recent.size >= 2) WeightChart(recent)
                PrimaryButton(onClick = { editing = today }, Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    ButtonIcon(TIcons.Add)
                    Text("Add weight")
                }
                if (weights.isNotEmpty()) {
                    Rule()
                    NotedHeader("All weights", "Tap to change")
                }
            }
            items(weights.asReversed(), key = { it.date.toString() }) { weight ->
                TRow(onClick = { editing = weight.date }) {
                    Text(weight.date.relative(today), Modifier.weight(1f))
                    Text(formatKg(weight.kg), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    editing?.let { start -> WeightDialog(weights, start, today, repository, onDismiss = { editing = null }) }
}

@Composable
internal fun WeightDialog(weights: List<Weight>, start: LocalDate, today: LocalDate, repository: DietRepository, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(start) }
    val known = weights.firstOrNull { it.date == date }
    var text by remember(date) { mutableStateOf(known?.kg?.toString().orEmpty()) }
    val kg = parseKg(text)
    val focus = remember { FocusRequester() }
    fun save() {
        repository.saveWeight(date, kg ?: return)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weight") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Stepper(date.relative(today), previous = "Day before", next = "Day after", onStep = { if (date.plusDays(it) <= today) date = date.plusDays(it) })
                AmountField(
                    "Weight in kg", text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), isError = text.isNotBlank() && kg == null,
                    keyboardType = KeyboardType.Decimal, onDone = ::save,
                )
                if (known != null) DangerButton(onClick = { repository.deleteWeight(date); onDismiss() }) { Text("Delete") }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        },
        confirmButton = { LinkButton("Save", ::save, goes = false, enabled = kg != null) },
        dismissButton = { QuietButton("Cancel", onDismiss) },
    )
}

/** The list under it has the same figures, so the chart only shows the course and its lowest and highest line. The stop is on the last one. */
@Composable
private fun WeightChart(weights: List<Weight>) {
    val line = Tone.Good.strong
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val low = floor(weights.minOf { it.kg })
    val high = max(ceil(weights.maxOf { it.kg }), low + 2)
    val first = weights.first()
    val last = weights.last()
    val span = ChronoUnit.DAYS.between(first.date, last.date).toFloat()
    val said = "From ${formatKg(first.kg)} on ${first.date.dayMonth()} to ${formatKg(last.kg)} on ${last.date.dayMonth()}"

    Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(176.dp).semantics { contentDescription = said }) {
        val lines = listOf(low, (low + high) / 2, high).map { it to measurer.measure(if (it % 1 == 0.0) "${it.toInt()}" else "$it", label) }
        val start = measurer.measure(first.date.dayMonth(), label)
        val end = measurer.measure(last.date.dayMonth(), label)
        val left = lines.maxOf { it.second.size.width } + 12.dp.toPx()
        val right = size.width - 9.dp.toPx()
        val top = lines[0].second.size.height / 2f
        val bottom = size.height - start.size.height - 14.dp.toPx()
        fun y(kg: Double) = bottom - ((kg - low) / (high - low)).toFloat() * (bottom - top)
        fun x(date: LocalDate) = left + 6.dp.toPx() + ChronoUnit.DAYS.between(first.date, date) / span * (right - left - 6.dp.toPx())

        lines.forEach { (kg, text) ->
            drawLine(grid, Offset(left, y(kg)), Offset(size.width, y(kg)), 1.dp.toPx())
            drawText(text, topLeft = Offset(0f, y(kg) - text.size.height / 2))
        }
        drawText(start, topLeft = Offset(left, size.height - start.size.height))
        drawText(end, topLeft = Offset(size.width - end.size.width, size.height - end.size.height))

        val points = weights.map { Offset(x(it.date), y(it.kg)) }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // With one for each day they would only hide the line.
        if (points.size * 14.dp.toPx() < right - left) points.dropLast(1).forEach {
            drawCircle(Color.White, 4.dp.toPx(), it)
            drawCircle(line, 4.dp.toPx(), it, style = Stroke(2.dp.toPx()))
        }
        drawStop(points.last().x, points.last().y, 9f)
    }
}
