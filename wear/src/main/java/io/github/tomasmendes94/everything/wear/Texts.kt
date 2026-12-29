package io.github.tomasmendes94.everything.wear

import io.github.tomasmendes94.everything.core.watch.WatchBill
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun kcal(amount: Int): String = NumberFormat.getIntegerInstance().format(amount)

/** The line under the calories. */
fun Diary.note(today: LocalDate): String {
    val day = day ?: return "Open T on your phone"
    val burned = day.burned.takeIf { day.date == today } ?: return "kcal"
    return "of ${if (day.burnedEstimated) "about " else ""}${kcal(burned)} burned"
}

/** Written as on the phone: 1.234 €, and −12,50 € when not [whole]. */
fun euros(cents: Long, whole: Boolean = true): String {
    val rounded = BigDecimal.valueOf(cents, 2).setScale(if (whole) 0 else 2, RoundingMode.HALF_UP)
    val digits = rounded.abs().toPlainString()
    val units = digits.substringBefore('.').reversed().chunked(3).joinToString(".").reversed()
    return (if (rounded.signum() < 0) "−" else "") + units + (if (whole) "" else "," + digits.substringAfter('.')) + "\u00a0€"
}

fun LocalDate.short(): String = format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))

/** What the Budget tile says. [amount] is null when there is nothing to show, and then [note] says why. */
data class BudgetText(val title: String, val amount: String?, val note: String, /** The date of the figures. */ val asOf: String?, val warn: Boolean)

/** Figures of another month say nothing about this one. */
fun budgetText(money: WatchMoney?, today: LocalDate): BudgetText {
    val left = money?.leftCents
    return when {
        money == null || money.month != YearMonth.from(today) -> BudgetText("Budget", null, "Open T on your phone", null, false)
        left == null -> BudgetText("Budget", null, "Set a monthly limit on your phone", null, false)
        else -> BudgetText(
            when {
                left >= 0 -> "Left to spend"
                money.leftByCash -> "Cash shortfall"
                else -> "Over the limit"
            },
            euros(left),
            money.limitCents?.let { "of ${euros(it)} this month" } ?: "this month",
            money.until?.let { (if (money.old) "Old: as of " else "As of ") + it.short() },
            warn = left < 0,
        )
    }
}

fun WatchBill.due(): String = (if (overdue) "Overdue since " else "Due ") + date.short()
