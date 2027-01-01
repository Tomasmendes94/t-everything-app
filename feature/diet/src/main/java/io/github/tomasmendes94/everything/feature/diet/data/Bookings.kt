package io.github.tomasmendes94.everything.feature.diet.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import io.github.tomasmendes94.everything.feature.diet.domain.bookedClass
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The classes you booked: those that Urban Sports Club put in the calendar of this device. T only reads it, and nothing of it
 * leaves the device. Until when you can cancel is not in the calendar, so T asks the site once for each class.
 */
internal class Bookings(private val context: Context, private val urbanSports: UrbanSports) {
    private val cancelling = context.getSharedPreferences("diet_bookings", Context.MODE_PRIVATE)
    private val asked = context.getSharedPreferences("diet_calendar", Context.MODE_PRIVATE)
    private val found = MutableStateFlow(emptyList<PlannedClass>())

    /** From some days ago on, the first one first. Empty when T may not read the calendar. */
    val classes: StateFlow<List<PlannedClass>> = found.asStateFlow()

    val isAllowed: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Whether Today asked you to allow it. */
    var wasAsked: Boolean
        get() = asked.getBoolean("asked", false)
        set(value) = asked.edit { putBoolean("asked", value) }

    /** Only looks on this device. */
    suspend fun read(): List<PlannedClass> = withContext(Dispatchers.IO) {
        (if (isAllowed) inCalendar() else emptyList()).map(::withCancelling).also { found.value = it }
    }

    /** Also asks the site what T does not know yet. */
    suspend fun refresh() {
        val today = LocalDate.now()
        val booked = read()
        booked.filter { it.date >= today && !cancelling.contains(it.id) }.forEach { sport ->
            try {
                val details = urbanSports.details(sport.id)
                cancelling.edit { putString(sport.id, "${details.cancelBy ?: ""}|${details.fee.orEmpty()}") }
            } catch (e: ClassesException) {
                Log.i("Bookings", "Not known yet until when you can cancel", e)
            }
        }
        if (isAllowed) cancelling.edit { (cancelling.all.keys - booked.mapTo(HashSet()) { it.id }).forEach(::remove) }
        read()
    }

    private fun withCancelling(sport: PlannedClass): PlannedClass {
        val (by, fee) = cancelling.getString(sport.id, null)?.split('|', limit = 2) ?: return sport
        return sport.copy(cancelBy = by.ifEmpty { null }?.let(LocalDateTime::parse), fee = fee.ifEmpty { null })
    }

    private fun inCalendar(): List<PlannedClass> {
        val today = LocalDate.now().atStartOfDay(LISBON)
        val days = "${today.minusDays(DAYS_BACK).toInstant().toEpochMilli()}/${today.plusDays(DAYS_AHEAD).toInstant().toEpochMilli()}"
        val booked = ArrayList<PlannedClass>()
        context.contentResolver.query(
            Instances.CONTENT_URI.buildUpon().appendEncodedPath(days).build(),
            arrayOf(Instances.TITLE, Instances.DESCRIPTION, Instances.BEGIN, Instances.STATUS),
            "${Instances.DESCRIPTION} LIKE ?", arrayOf("%urbansportsclub.com%"), Instances.BEGIN,
        )?.use { row ->
            while (row.moveToNext()) {
                if (!row.isNull(3) && row.getInt(3) == Events.STATUS_CANCELED) continue
                val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(row.getLong(2)), LISBON)
                bookedClass(row.getString(0).orEmpty(), row.getString(1).orEmpty(), start)?.let(booked::add)
            }
        }
        return booked.distinctBy { it.id }
    }

    private companion object {
        /** The times of the site are those of Lisbon, also while you are somewhere else. */
        val LISBON: ZoneId = ZoneId.of("Europe/Lisbon")
        const val DAYS_BACK = 14L
        const val DAYS_AHEAD = 60L
    }
}
