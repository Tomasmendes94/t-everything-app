package io.github.tomasmendes94.everything.core.reminders

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat

/** An alarm's notification while it rings, and the one it leaves behind when another alarm takes over. */
internal class Ring(val id: String, val loud: Notification, val quiet: Notification)

/**
 * Plays an alarm until [stop]. T does it itself, because Android plays nothing at all for a notification
 * when the phone has no alarm sound. One alarm at a time: a new one takes over.
 */
internal object Ringer {
    private const val TAG = "Ringer"
    private var current: Ring? = null
    private var last: Ring? = null
    private var number = 0
    private var sound: AlarmSound? = null

    /** False from asking Android to start [RingService] until it runs. Stopping it in between would crash T. */
    private var running = false

    @Synchronized
    fun isRinging(id: String) = current?.id == id

    @Synchronized
    fun ringing(): String? = current?.id

    /** Shows [ring] and plays the sound. */
    @Synchronized
    fun start(context: Context, ring: Ring) {
        current?.takeIf { it.id != ring.id }?.let { post(context, it.id, it.quiet) }
        current = ring
        last = ring
        number++
        running = false
        sound?.stop()
        sound = AlarmSound(context.applicationContext).apply { start() }
        if (!startService(context)) {
            // Android allows it after a push message or an exact alarm, but not always in the hourly check. Without the
            // service it soon pauses T, and the sound with it. So T sets an exact alarm for right now, and asks again then.
            post(context, ring.id, ring.loud)
            context.reminders.wakeNow(RingAgainReceiver::class.java)
        }
    }

    @Synchronized
    fun startAgain(context: Context) {
        if (current != null && !running) startService(context)
    }

    private fun startService(context: Context) = try {
        context.startForegroundService(Intent(context, RingService::class.java))
        true
    } catch (e: IllegalStateException) {
        Log.w(TAG, "No service yet", e)
        false
    }

    /** Ends the sound and takes the notification down. Does nothing if [id] does not ring. */
    @Synchronized
    fun stop(context: Context, id: String) {
        if (current?.id != id) return
        current = null
        sound?.stop()
        sound = null
        if (running) context.stopService(Intent(context, RingService::class.java))
        running = false
    }

    /** Android wants the notification within seconds of the start, also when the alarm was stopped before that. */
    @Synchronized
    fun attach(service: Service) {
        val ring = last
        if (ring == null) {
            service.stopSelf()
            return
        }
        try {
            // A number of its own for each alarm, or Android takes the second one for an update of the first and stays quiet.
            ServiceCompat.startForeground(service, number, ring.loud, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Rings without a service", e)
            if (current != null) post(service, ring.id, ring.loud)
            service.stopSelf()
            return
        }
        NotificationManagerCompat.from(service).cancel(ring.id, 0) // from before the service
        if (current == null) service.stopSelf() else running = true
    }

    @Suppress("MissingPermission") // Notifier checked it
    private fun post(context: Context, id: String, notification: Notification) =
        NotificationManagerCompat.from(context).notify(id, 0, notification)
}

/** Keeps T running while an alarm rings. Its notification is the alarm. */
class RingService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Ringer.attach(this)
        return START_NOT_STICKY
    }
}

/** Sound and vibration, over and over, at the volume of alarms. */
private class AlarmSound(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
    private val vibrator = vibrator()
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null

    fun start() {
        audio.requestAudioFocus(focus) // pauses music
        player = SOUNDS.firstNotNullOfOrNull(::play)
        if (player == null) tone = beep()
        vibrate()
    }

    fun stop() {
        player?.release()
        tone?.release()
        vibrator.cancel()
        audio.abandonAudioFocusRequest(focus)
    }

    /** The phone's own sound of this [type], or null if it has none or cannot play it. */
    private fun play(type: Int): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            if (RingtoneManager.getActualDefaultRingtoneUri(context, type) == null) error("not set")
            player.setAudioAttributes(attributes)
            // The setting and not the file behind it, which T may not be allowed to read.
            player.setDataSource(context, RingtoneManager.getDefaultUri(type))
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            player.isLooping = true
            player.prepare()
            if (inCall()) player.setVolume(IN_CALL_VOLUME, IN_CALL_VOLUME)
            player.start()
            player
        } catch (e: Exception) {
            Log.w("Ringer", "No sound of type $type", e)
            player.release()
            null
        }
    }

    /** Android makes this one itself, so it needs no file. */
    private fun beep(): ToneGenerator? = try {
        val volume = if (inCall()) (ToneGenerator.MAX_VOLUME * IN_CALL_VOLUME).toInt() else ToneGenerator.MAX_VOLUME
        ToneGenerator(AudioManager.STREAM_ALARM, volume).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) }
    } catch (e: RuntimeException) {
        Log.w("Ringer", "No beep", e)
        null
    }

    /** Not at full volume in your ear. */
    private fun inCall() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION

    private fun vibrate() {
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attributes)
        }
    }

    private fun vibrator(): Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    private companion object {
        val SOUNDS = listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE)
        const val IN_CALL_VOLUME = 0.15f
    }
}
