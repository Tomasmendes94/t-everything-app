package io.github.tomasmendes94.everything.wear

import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.types.argb
import java.text.NumberFormat
import java.time.LocalDate

/** Orange for eaten, as on the phone, on the black of a watch. */
val TileColors = ColorScheme(
    primary = 0xFFFFB596.argb,
    onPrimary = 0xFF4A1700.argb,
    primaryDim = 0xFFF97B45.argb,
    primaryContainer = 0xFF6B2406.argb,
    onPrimaryContainer = 0xFFFFE1D3.argb,
)

fun kcal(amount: Int): String = NumberFormat.getIntegerInstance().format(amount)

/** The line under the calories. */
fun Diary.note(today: LocalDate): String {
    val day = day ?: return "Open T on your phone"
    val burned = day.burned.takeIf { day.date == today } ?: return "kcal"
    return "of ${if (day.burnedEstimated) "about " else ""}${kcal(burned)} burned"
}
