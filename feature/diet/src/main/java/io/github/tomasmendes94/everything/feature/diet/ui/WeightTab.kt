package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import io.github.tomasmendes94.everything.feature.diet.domain.formatKg
import io.github.tomasmendes94.everything.feature.diet.domain.parseKg
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlinx.coroutines.flow.map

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
        LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(key = "summary") {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(Modifier.fillMaxWidth()) {
                        weights.lastOrNull()?.let {
                            Text(it.date.relative(today), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatKg(it.kg), style = MaterialTheme.typography.displayMedium)
                        } ?: Text(if (weighing == null) "Loading…" else "No weights yet.")
                        val recent = weights.filter { it.date > today.minusDays(CHART_DAYS) }
                        if (recent.size >= 2) WeightChart(recent)
                    }
                    Button(onClick = { editing = today }, Modifier.fillMaxWidth().height(54.dp)) { Text("Add weight", style = MaterialTheme.typography.titleMedium) }
                    if (weights.isNotEmpty()) SectionHeader("All weights")
                }
            }
            itemsIndexed(weights.asReversed(), key = { _, weight -> weight.date.toString() }) { index, weight ->
                GroupRow(groupShape(index, weights.size), onClick = { editing = weight.date }) {
                    Text(weight.date.relative(today), Modifier.weight(1f))
                    Text(formatKg(weight.kg), style = MaterialTheme.typography.titleMedium)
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper(date.relative(today), previous = "Day before", next = "Day after", onStep = { if (date.plusDays(it) <= today) date = date.plusDays(it) })
                AmountField(
                    "kg", text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), isError = text.isNotBlank() && kg == null,
                    keyboardType = KeyboardType.Decimal, onDone = ::save,
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        },
        confirmButton = {
            TextButton(onClick = ::save, enabled = kg != null) { Text("Save") }
        },
        dismissButton = {
            if (known != null) TextButton(onClick = { repository.deleteWeight(date); onDismiss() }) { Text("Delete") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** The list under it has the same figures, so the chart only shows the course and its lowest and highest line. */
@Composable
private fun WeightChart(weights: List<Weight>) {
    val line = Tone.Violet.strong
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val low = floor(weights.minOf { it.kg })
    val high = max(ceil(weights.maxOf { it.kg }), low + 2)
    val first = weights.first().date
    val span = ChronoUnit.DAYS.between(first, weights.last().date).toFloat()

    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val left = 36.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun y(kg: Double) = bottom - ((kg - low) / (high - low)).toFloat() * (bottom - top)
        fun x(date: LocalDate) = left + ChronoUnit.DAYS.between(first, date) / span * (right - left)

        listOf(low, (low + high) / 2, high).forEach { kg ->
            drawLine(grid, Offset(left, y(kg)), Offset(right, y(kg)), 1.dp.toPx())
            val text = measurer.measure(if (kg % 1 == 0.0) "${kg.toInt()}" else "$kg", label)
            drawText(text, topLeft = Offset(0f, y(kg) - text.size.height / 2))
        }
        val start = measurer.measure(first.short(), label)
        val end = measurer.measure(weights.last().date.short(), label)
        drawText(start, topLeft = Offset(left, size.height - start.size.height))
        drawText(end, topLeft = Offset(right - end.size.width, size.height - end.size.height))

        val points = weights.map { Offset(x(it.date), y(it.kg)) }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        points.last().let {
            drawCircle(surface, 9.dp.toPx(), it)
            drawCircle(line, 6.dp.toPx(), it)
        }
    }
}
