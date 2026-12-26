package io.github.tomasmendes94.everything.core.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** goAsync() tells Android the receiver still works after onReceive returns. It allows about 10 s. */
private fun BroadcastReceiver.inBackground(work: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            work()
        } finally {
            pending.finish()
        }
    }
}

private fun BroadcastReceiver.refreshReminders(context: Context) =
    inBackground { context.reminders.refreshAndSync(patienceMillis = 4_000) }

/** Target of the single exact alarm. Not exported: only our own PendingIntent can trigger it. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refreshReminders(context)
}

/**
 * System events that cancel or invalidate alarms: reboot (alarms are cleared), app update,
 * clock/timezone change (wall-clock times move), exact-alarm permission change.
 */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
            -> refreshReminders(context)
        }
    }
}

/** Handles a reminder's "Dismiss" button, and an alarm's "Stop". */
class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra(Notifier.TAG)?.let(Notifier(context)::cancel)
    }
}

/** See [Ringer.start]. */
class RingAgainReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Ringer.startAgain(context)
}

/** An alarm has rung long enough. */
class StopRingingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Notifier.TAG) ?: return
        inBackground { context.reminders.stopRinging(id) }
    }
}

/** Gets what you typed in a reminder's notification. */
class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Notifier.TAG) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.INPUT)?.toString() ?: return
        inBackground { context.reminders.answer(id, text) }
    }
}

/**
 * About once an hour: picks up what you changed on the other device while T was closed here, sends
 * what is still waiting, and re-arms the alarm as a safety net.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.reminders.refreshAndSync(patienceMillis = 30_000)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "refresh",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS).build(),
            )
        }
    }
}
