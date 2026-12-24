package io.github.tomasmendes94.everything.feature.audiobooks.player

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player.COMMAND_SEEK_BACK
import androidx.media3.common.Player.COMMAND_SEEK_FORWARD
import androidx.media3.common.Player.COMMAND_SEEK_TO_DEFAULT_POSITION
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** What the lock screen, the notification and a headset control. Their "next" would be the next file; here it skips some seconds. */
@OptIn(UnstableApi::class)
internal class SessionPlayer(private val player: Player) : ForwardingSimpleBasePlayer(player.exo()) {
    override fun getState(): State = super.getState().run {
        val commands = availableCommands.buildUpon()
            .addAll(COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS)
            .build()
        buildUpon().setAvailableCommands(commands).setSeekBackIncrementMs(-SKIP_BACK_MS).setSeekForwardIncrementMs(SKIP_FORWARD_MS).build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        player.playWhenReady(playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            COMMAND_SEEK_BACK, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> player.skipLoaded(SKIP_BACK_MS)
            COMMAND_SEEK_FORWARD, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> player.skipLoaded(SKIP_FORWARD_MS)
            // Media3 asks for this when you press play after the end. Player knows where to begin.
            COMMAND_SEEK_TO_DEFAULT_POSITION -> Unit
            else -> return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        }
        return Futures.immediateVoidFuture()
    }

    /** Only the speed. It is kept for the book. */
    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        player.setLoadedSpeed(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    /** Only [Player] loads books. Media3 comes here with what [Player.loadLast] just loaded. */
    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> =
        Futures.immediateVoidFuture()
}
