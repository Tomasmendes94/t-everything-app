package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.core.module.ReminderInput
import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import java.time.LocalDate
import java.util.Locale

private val CHANNEL = ReminderChannel("weight", "Weight reminders", "On the mornings you chose", Priority.NORMAL)

/** "80,4", "80.4" or "80.4 kg". Null when it cannot be a person's weight. */
internal fun parseKg(text: String): Double? =
    text.trim().lowercase(Locale.ROOT).removeSuffix("kg").trim().replace(',', '.').toDoubleOrNull()
        ?.takeIf { it in 25.0..350.0 }
        ?.let { Math.round(it * 10) / 10.0 }

internal fun formatKg(kg: Double): String = String.format(Locale.getDefault(), "%.1f kg", kg)

/** One reminder on each chosen day, except when you weighed yourself that day or in the two days before. */
internal fun weightReminders(
    settings: DietSettings,
    weights: List<Weight>,
    from: LocalDate,
    to: LocalDate,
    route: String,
): List<Reminder> {
    val weighed = weights.mapTo(HashSet()) { it.date }
    return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }
        .filter { day -> day.dayOfWeek in settings.weightDays && (0L..2L).none { day.minusDays(it) in weighed } }
        .map { day ->
            Reminder(
                id = "weight-$day",
                at = day.atTime(settings.weightTime),
                until = day.plusDays(1).atStartOfDay(),
                title = "Time to weigh yourself",
                text = weights.filter { it.date < day }.maxByOrNull { it.date }?.let { "Last time: ${formatKg(it.kg)}" }
                    ?: "Type the number here, or tap to open T.",
                channel = CHANNEL,
                route = route,
                input = ReminderInput("Enter weight", hint = "Weight in kg"),
            )
        }.toList()
}
