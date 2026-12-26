package io.github.tomasmendes94.everything.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The Application implements this, so that receivers and workers can reach [Reminders]. */
interface RemindersHost {
    val reminders: Reminders
}

val Context.reminders: Reminders get() = (applicationContext as RemindersHost).reminders

/**
 * One alarm for all modules. Every [sync] shows reminders that are due but not yet shown (this also
 * catches up after the device was off), then arms a single exact alarm for the next one. It runs on
 * alarm, boot, time change, app update, when T opens and whenever a module's reminders change.
 */
class Reminders(
    private val context: Context,
    private val scope: CoroutineScope,
    private val modules: List<FeatureModule>,
) {
    private val mutex = Mutex()

    /** Apart from [mutex], which a sync holds while it waits for the modules: a pushed alarm cannot wait for that. */
    private val showing = Mutex()

    /** Pushed while a sync was asking the modules, so it may not know them yet. Only used within [showing]. */
    private val pushedMeanwhile = HashSet<String>()
    private val notifier = Notifier(context)
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    /** Reminder ID -> epoch day it was shown. Stays on this device: each one shows its own reminders. */
    private val shown = context.getSharedPreferences("reminders_shown", Context.MODE_PRIVATE)

    // Off by default on a tablet, so that a reminder does not arrive twice.
    private val _enabled = MutableStateFlow(
        prefs.getBoolean(ENABLED, context.resources.configuration.smallestScreenWidthDp < 600),
    )

    /** "This device sends reminders". Not synced. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(on: Boolean) {
        prefs.edit { putBoolean(ENABLED, on) }
        _enabled.value = on
        requestSync()
    }

    fun start() {
        RefreshWorker.schedule(context)
        scope.launch {
            // One change often comes as several; conflate + delay turns them into one sync.
            modules.map { it.remindersChanged }.merge().conflate().collect {
                delay(300)
                sync()
            }
        }
    }

    fun requestSync() {
        scope.launch { sync() }
    }

    fun requestRefresh() {
        scope.launch { refreshAndSync(15_000) }
    }

    /** Looks for news first, for at most [patienceMillis], so a birthday marked as sent on the other device stays quiet. */
    internal suspend fun refreshAndSync(patienceMillis: Long) {
        withTimeoutOrNull(patienceMillis) {
            coroutineScope { modules.map { async { it.refresh() } }.awaitAll() }
        }
        sync()
    }

    internal suspend fun sync() = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!enabled.value) {
                notifier.cancelExcept(emptySet())
                armAlarm(null)
                return@withContext
            }
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            showing.withLock { pushedMeanwhile.clear() }
            val planned = modules.flatMap { planned(it, today) }
            showing.withLock {
                // Marked as sent, rescheduled or hidden since, maybe on the other device.
                notifier.cancelExcept(planned.mapTo(HashSet(pushedMeanwhile)) { it.id })
                showDue(planned, now)
            }
            armAlarm(nextAlarm(planned, now))
        }
    }

    /**
     * For news that was pushed to this device: shows the ones of [reminders] that are due, without asking any module.
     * The module [moduleId] has to give them in its own [FeatureModule.reminders] too, or the next sync takes them down.
     */
    suspend fun showNow(moduleId: String, reminders: List<Reminder>) = showing.withLock {
        withContext(Dispatchers.IO) {
            if (!enabled.value) return@withContext
            val news = reminders.map { it.of(moduleId) }
            pushedMeanwhile += news.map { it.id }
            showDue(news, LocalDateTime.now())
        }
    }

    private fun showDue(planned: List<Reminder>, now: LocalDateTime) {
        notifier.createChannels(planned.map { it.channel }.distinct())
        val today = now.toLocalDate()
        val due = dueNow(planned, now, shown.all.keys)
        for (reminder in due) {
            // Blocked notifications are tried again on the next sync.
            if (!notifier.show(reminder)) continue
            shown.edit(commit = true) { putLong(reminder.id, today.toEpochDay()) }
            if (reminder.channel.priority == Priority.ALARM) stopRingingLater(reminder.id)
        }
        if (due.isNotEmpty()) forgetShownBefore(today.minusDays(2 * CATCH_UP_DAYS))
    }

    private fun stopRingingLater(id: String) {
        val intent = Intent(context, StopRingingReceiver::class.java).putExtra(Notifier.TAG, id)
        val pending = PendingIntent.getBroadcast(context, id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        wakeAt(System.currentTimeMillis() + RING_MILLIS, pending)
    }

    /** Nobody stopped the alarm [id]: from now on it is a notification like any other. */
    internal suspend fun stopRinging(id: String) = mutex.withLock {
        val module = modules.firstOrNull { id.startsWith("${it.id}|") } ?: return@withLock
        if (!notifier.isShown(id)) return@withLock
        val reminder = planned(module, LocalDate.now()).firstOrNull { it.id == id }
        if (reminder != null) notifier.show(reminder, ring = false) else notifier.cancel(id)
    }

    /** Back far enough for reminders that can still be shown late, ahead far enough for the next one. */
    private suspend fun planned(module: FeatureModule, today: LocalDate): List<Reminder> =
        module.reminders(today.minusDays(CATCH_UP_DAYS), today.plusYears(1)).map { it.of(module.id) }

    private fun Reminder.of(moduleId: String) = copy(id = "$moduleId|$id")

    /** Hands what you typed in the notification [id] to its module, and shows the module's reply there. */
    internal suspend fun answer(id: String, text: String) {
        val module = modules.firstOrNull { id.startsWith("${it.id}|") } ?: return
        mutex.withLock {
            // Asked before the answer is saved, because after it the reminder no longer applies.
            val reminder = planned(module, LocalDate.now()).firstOrNull { it.id == id }
            val reply = try {
                module.answer(id.substringAfter('|'), text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Reminders", "Answer not saved", e)
                ReminderReply("That was not saved. Open T and try it there.", accepted = false)
            }
            if (reminder != null) notifier.show(reminder, reply) else notifier.cancel(id)
        }
        refreshAndSync(patienceMillis = 4_000) // sends it
    }

    /** The screen a tapped reminder asks for, if [intent] comes from one. */
    fun routeFrom(intent: Intent?): String? = notifier.routeFrom(intent)

    private fun forgetShownBefore(day: LocalDate) = shown.edit {
        shown.all.forEach { (id, shownOn) -> if ((shownOn as Long) < day.toEpochDay()) remove(id) }
    }

    private fun armAlarm(at: LocalDateTime?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 0, Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) {
            alarmManager.cancel(pending)
            return
        }
        wakeAt(at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pending)
    }

    /** Runs [receiver] at once, with what Android only allows after an exact alarm. */
    internal fun wakeNow(receiver: Class<out BroadcastReceiver>) = wakeAt(
        System.currentTimeMillis(),
        PendingIntent.getBroadcast(context, 0, Intent(context, receiver), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
    )

    private fun wakeAt(triggerAt: Long, pending: PendingIntent) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        // RTC_WAKEUP = wall-clock time, wakes the device. "AllowWhileIdle" = also fires in Doze.
        try {
            if (SystemAccess.canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        } catch (_: SecurityException) {
            // Exact-alarm access revoked between the check and the call: fall back to inexact.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    private companion object {
        const val ENABLED = "this_device_sends_reminders"
        const val CATCH_UP_DAYS = 14L
        const val RING_MILLIS = 5 * 60_000L
    }
}
