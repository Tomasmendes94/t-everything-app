package io.github.tomasmendes94.everything.feature.audiobooks.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.Player.COMMAND_SEEK_BACK
import androidx.media3.common.Player.COMMAND_SEEK_FORWARD
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.tomasmendes94.everything.feature.audiobooks.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps [Player] playing when T is not on the screen, and connects it to the lock screen, the notification and headsets. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        audiobookPlayer.serviceRuns = true
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_headphones) })
        val open = packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        session = MediaSession.Builder(this, SessionPlayer(audiobookPlayer))
            .setSessionActivity(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setMediaButtonPreferences(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15).setPlayerCommand(COMMAND_SEEK_BACK)
                        .setDisplayName("Back 15 seconds").setSlots(CommandButton.SLOT_BACK).build(),
                    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setPlayerCommand(COMMAND_SEEK_FORWARD)
                        .setDisplayName("Forward 30 seconds").setSlots(CommandButton.SLOT_FORWARD).build(),
                ),
            )
            .setCallback(Resume())
            .build()
            // Media3 waits for a controller of its own otherwise, and T has none: it uses Player directly.
            .also(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        scope.cancel()
        session?.release()
        session = null
        audiobookPlayer.serviceRuns = false
        audiobookPlayer.release()
        super.onDestroy()
    }

    /** You pressed play on a headset, and nothing is loaded because T was not running. */
    private inner class Resume : MediaSession.Callback {
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val answer = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                val player = audiobookPlayer
                val place = if (player.loadLast()) player.place() else null
                if (place != null) {
                    answer.set(MediaItemsWithStartPosition(player.items(), place.file, place.ms))
                } else {
                    answer.setException(UnsupportedOperationException("No book to go on with"))
                    if (isForPlayback) giveUp()
                }
            }
            return answer
        }
    }

    /** Android closes T with an error when a service that a headset started never shows a notification. */
    private fun giveUp() {
        val channel = NotificationChannel(CHANNEL, "Audiobooks", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_headphones).setContentTitle("No audiobook to go on with").build()
        try {
            ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: IllegalStateException) {
            // Not started by a headset, so Android does not wait for a notification and does not allow one.
        }
        stopSelf()
    }

    private companion object {
        const val CHANNEL = "audiobooks"
    }
}

/** Gets the play button of a headset while T is not running. */
@OptIn(UnstableApi::class)
class HeadsetReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean = context.audiobookPlayer.hasProgress()
}
