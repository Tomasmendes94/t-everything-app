package io.github.tomasmendes94.everything.core.reminders

import android.annotation.SuppressLint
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
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.core.module.ReminderReply

/** Posts reminders as notifications, tagged with the reminder's ID. */
internal class Notifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels(channels: List<ReminderChannel>) = manager.createNotificationChannels(
        channels.map {
            val importance = if (it.urgent) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            NotificationChannel(it.id, it.name, importance).apply { description = it.description }
        },
    )

    /** Returns false if notifications are blocked. [reply] is what it says after you typed in it. */
    @SuppressLint("MissingPermission") // checked via notificationsAllowed()
    fun show(reminder: Reminder, reply: ReminderReply? = null): Boolean {
        if (!SystemAccess.notificationsAllowed(context)) return false
        val open = openIntent(reminder)
        val builder = NotificationCompat.Builder(context, reminder.channel.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setContentTitle(reminder.title)
            .setContentText(reply?.text ?: reminder.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reply?.text ?: reminder.text))
            .setOnlyAlertOnce(true)
        if (reply?.accepted == true) {
            // Android waits for a new version of the notification after you typed in it. This one leaves by itself.
            builder.setTimeoutAfter(8_000).addExtras(bundleOf(ANSWERED to true))
        } else {
            reminder.input?.let { input ->
                val field = RemoteInput.Builder(INPUT).setLabel(input.hint).build()
                builder.addAction(NotificationCompat.Action.Builder(0, input.button, answerIntent(reminder)).addRemoteInput(field).build())
            }
            reminder.action?.let { builder.addAction(0, it, open) }
            builder.addAction(0, "Dismiss", dismissIntent(reminder))
        }
        loadPicture(reminder.pictureUri)?.let(builder::setLargeIcon)
        manager.notify(reminder.id, 0, builder.build())
        return true
    }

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
