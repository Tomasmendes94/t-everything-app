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

    fun createChannels(channels: List<ReminderChannel>) {
        // Up to 0.17 Android played the sound of an alarm. That cannot be changed in a channel, so there is a new one.
        channels.filter { it.priority == Priority.ALARM }.forEach { manager.deleteNotificationChannel(it.id) }
        manager.createNotificationChannels(channels.map(::androidChannel))
    }

    private fun androidChannel(it: ReminderChannel): NotificationChannel {
        val importance = when (it.priority) {
            Priority.LOW -> NotificationManager.IMPORTANCE_LOW
            Priority.NORMAL -> NotificationManager.IMPORTANCE_DEFAULT
            Priority.HIGH, Priority.ALARM -> NotificationManager.IMPORTANCE_HIGH
        }
        return NotificationChannel(it.androidId, it.name, importance).apply {
            description = it.description
            // Ringer plays it.
            if (it.priority == Priority.ALARM) setSound(null, null)
        }
    }

    private val ReminderChannel.androidId get() = if (priority == Priority.ALARM) "${id}_rings" else id

    /** Returns false if notifications are blocked. [reply] is what it says after you typed in it. Without [ring] an alarm makes no sound. */
    @SuppressLint("MissingPermission") // checked via notificationsAllowed()
    fun show(reminder: Reminder, reply: ReminderReply? = null, ring: Boolean = true): Boolean {
        if (!SystemAccess.notificationsAllowed(context)) return false
        val quiet = build(reminder, reply, ring = false)
        // Switched off in Android's settings: then it does not ring either.
        val blocked = manager.getNotificationChannel(reminder.channel.androidId)?.importance == NotificationManager.IMPORTANCE_NONE
        if (reminder.channel.priority == Priority.ALARM && ring && !blocked) {
            Ringer.start(context, Ring(reminder.id, build(reminder, reply, ring = true), quiet))
        } else {
            Ringer.stop(context, reminder.id)
            manager.notify(reminder.id, 0, quiet)
        }
        return true
    }

    private fun build(reminder: Reminder, reply: ReminderReply?, ring: Boolean): Notification {
        val open = openIntent(reminder)
        val alarm = reminder.channel.priority == Priority.ALARM
        val builder = NotificationCompat.Builder(context, reminder.channel.androidId)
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
        if (alarm && ring) {
            builder.setFullScreenIntent(alarmScreen(reminder), true)
                .setDeleteIntent(dismissIntent(reminder)) // swiped away
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        } else if (alarm) {
            builder.setSilent(true)
        }
        return builder.build()
    }

    fun isShown(id: String) = Ringer.isRinging(id) || manager.activeNotifications.any { it.tag == id }

    /** Takes down reminders that no longer apply. */
    fun cancelExcept(ids: Set<String>) {
        Ringer.ringing()?.let { if (it !in ids) cancel(it) }
        manager.activeNotifications.forEach { shown ->
            val answered = shown.notification.extras.getBoolean(ANSWERED)
            shown.tag?.let { if (it !in ids && !answered) manager.cancel(it, shown.id) }
        }
    }

    fun routeFrom(intent: Intent?): String? {
        val route = intent?.getStringExtra(ROUTE) ?: return null
        // A notification's button doesn't close it, so do it here.
        intent.getStringExtra(TAG)?.let(::cancel)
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

    fun cancel(id: String) {
        Ringer.stop(context, id)
        manager.cancel(id, 0)
    }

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
