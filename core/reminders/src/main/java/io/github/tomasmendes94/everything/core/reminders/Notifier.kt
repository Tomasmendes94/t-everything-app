package io.github.tomasmendes94.everything.core.reminders

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.core.module.ReminderReply

/** Posts reminders as notifications, tagged with the reminder's ID. */
internal class Notifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels(channels: List<ReminderChannel>) = manager.createNotificationChannels(
        channels.map {
            val importance = when (it.priority) {
                Priority.LOW -> NotificationManager.IMPORTANCE_LOW
                Priority.NORMAL -> NotificationManager.IMPORTANCE_DEFAULT
                Priority.HIGH, Priority.ALARM -> NotificationManager.IMPORTANCE_HIGH
            }
            NotificationChannel(it.id, it.name, importance).apply {
                description = it.description
                if (it.priority == Priority.ALARM) {
                    // Played as an alarm, so at the volume of alarms and also on silent.
                    val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    setSound(Settings.System.DEFAULT_ALARM_ALERT_URI, alarm)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
                }
            }
        },
    )

    /** Returns false if notifications are blocked. [reply] is what it says after you typed in it. Without [ring] an alarm makes no sound. */
    @SuppressLint("MissingPermission") // checked via notificationsAllowed()
    fun show(reminder: Reminder, reply: ReminderReply? = null, ring: Boolean = true): Boolean {
        if (!SystemAccess.notificationsAllowed(context)) return false
        val open = openIntent(reminder)
        val alarm = reminder.channel.priority == Priority.ALARM
        val builder = NotificationCompat.Builder(context, reminder.channel.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(if (alarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setContentTitle(reminder.title)
            .setContentText(reply?.text ?: reminder.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reply?.text ?: reminder.text))
            .setOnlyAlertOnce(true)
            // A group of its own. Without it Android bundles all of T's, and then only the first one makes a sound.
            .setGroup(reminder.id)
        if (reply?.accepted == true) {
            // Android waits for a new version of the notification after you typed in it. This one leaves by itself.
            builder.setTimeoutAfter(8_000).addExtras(bundleOf(ANSWERED to true))
        } else {
            reminder.input?.let { input ->
                val field = RemoteInput.Builder(INPUT).setLabel(input.hint).build()
                builder.addAction(NotificationCompat.Action.Builder(0, input.button, answerIntent(reminder)).addRemoteInput(field).build())
            }
            reminder.action?.let { builder.addAction(0, it, open) }
            builder.addAction(0, if (alarm) "Stop" else "Dismiss", dismissIntent(reminder))
        }
        loadPicture(reminder.pictureUri)?.let(builder::setLargeIcon)
        if (alarm && ring) builder.setFullScreenIntent(alarmScreen(reminder), true) else if (alarm) builder.setSilent(true)
        val notification = builder.build()
        // Repeats the sound until you do something with the notification.
        if (alarm && ring) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        manager.notify(reminder.id, 0, notification)
        return true
    }

    fun isShown(id: String) = manager.activeNotifications.any { it.tag == id }

    /** Takes down reminders that no longer apply. */
    fun cancelExcept(ids: Set<String>) {
        manager.activeNotifications.forEach { shown ->
            val answered = shown.notification.extras.getBoolean(ANSWERED)
            shown.tag?.let { if (it !in ids && !answered) manager.cancel(it, shown.id) }
        }
    }

    fun routeFrom(intent: Intent?): String? {
        val route = intent?.getStringExtra(ROUTE) ?: return null
        // A notification's button doesn't close it, so do it here.
        intent.getStringExtra(TAG)?.let { manager.cancel(it, 0) }
        return route
    }

    private fun openIntent(reminder: Reminder): PendingIntent {
        val main = context.packageManager.getLaunchIntentForPackage(context.packageName)!!.component
        val intent = Intent().setComponent(main)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ROUTE, reminder.route)
            .putExtra(TAG, reminder.id)
        // A distinct request code per reminder keeps each PendingIntent's extras separate.
        return PendingIntent.getActivity(context, reminder.id.hashCode(), intent, FLAGS)
    }

    /** Android opens this by itself when the phone is locked. While you use the phone, the notification pops up instead. */
    private fun alarmScreen(reminder: Reminder): PendingIntent {
        val intent = Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(TAG, reminder.id).putExtra(AlarmActivity.TITLE, reminder.title).putExtra(AlarmActivity.TEXT, reminder.text)
            .putExtra(AlarmActivity.OPEN, openIntent(reminder))
        return PendingIntent.getActivity(context, reminder.id.hashCode(), intent, FLAGS)
    }

    private fun dismissIntent(reminder: Reminder): PendingIntent {
        val intent = Intent(context, DismissReceiver::class.java).putExtra(TAG, reminder.id)
        return PendingIntent.getBroadcast(context, reminder.id.hashCode(), intent, FLAGS)
    }

    private fun answerIntent(reminder: Reminder): PendingIntent {
        val intent = Intent(context, AnswerReceiver::class.java).putExtra(TAG, reminder.id)
        // Mutable, because Android adds what you typed.
        return PendingIntent.getBroadcast(
            context, reminder.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    fun cancel(id: String) = manager.cancel(id, 0)

    private fun loadPicture(uri: String?): Bitmap? = uri?.let {
        runCatching { context.contentResolver.openInputStream(it.toUri())?.use(BitmapFactory::decodeStream) }.getOrNull()
    }

    companion object {
        const val TAG = "reminder_id"
        const val INPUT = "typed"
        private const val ANSWERED = "answered"
        private const val ROUTE = "reminder_route"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}
