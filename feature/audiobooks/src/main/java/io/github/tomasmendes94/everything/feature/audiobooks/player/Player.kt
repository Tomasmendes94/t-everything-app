package io.github.tomasmendes94.everything.feature.audiobooks.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player.DISCONTINUITY_REASON_AUTO_TRANSITION
import androidx.media3.common.Player.DISCONTINUITY_REASON_INTERNAL
import androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK
import androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
import androidx.media3.common.Player.Listener
import androidx.media3.common.Player.PLAYBACK_SUPPRESSION_REASON_NONE
import androidx.media3.common.Player.PositionInfo
import androidx.media3.common.Player.STATE_BUFFERING
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Player.STATE_READY
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Library
import io.github.tomasmendes94.everything.feature.audiobooks.library.LibraryState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The Application implements this, so that [PlaybackService] can reach the player. */
interface AudiobooksHost {
    val audiobookPlayer: Player
}

val Context.audiobookPlayer: Player get() = (applicationContext as AudiobooksHost).audiobookPlayer

data class PlayerState(
    /** What is loaded, playing or not. */
    val book: Audiobook? = null,
    val playing: Boolean = false,
    val sleep: Sleep? = null,
    val problem: Problem? = null,
)

/** Why the book [bookId] does not play. */
data class Problem(val bookId: String, val text: String)

/**
 * Plays one book at a time and keeps the progress of all of them. The screens and [PlaybackService] both use this one, in the
 * same process. You can call it from any thread; the work is done on the main thread, where ExoPlayer has to be.
 */
@OptIn(UnstableApi::class)
class Player(private val context: Context, private val library: Library, scope: CoroutineScope) {
    private val main = scope + Dispatchers.Main.immediate

    // One at a time, so that an older position never comes after a newer one.
    private val files = scope + Dispatchers.IO.limitedParallelism(1)
    private val store = ProgressStore(File(context.filesDir, "audiobook-progress"))

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, BookProgress>?>(null)

    /** By book ID, up to date to the second for the book that plays. Null until it was read. */
    val progress: StateFlow<Map<String, BookProgress>?> = _progress.asStateFlow()

    private val reading = files.launch { _progress.value = store.read() }

    private var exo: ExoPlayer? = null
    private var ticking: Job? = null
    private var savedAt = 0L
    private var sleepSetAt = 0L

    /** The player moves by itself now, not because you jumped. */
    private var quiet = false

    internal var serviceRuns = false

    // What the screens can ask for.

    fun play(bookId: String) = act { if (load(bookId)) resume() }

    /** For a play and pause button. */
    fun toggle(bookId: String) = act { if (state.value.run { playing && book?.id == bookId }) exo?.pause() else if (load(bookId)) resume() }

    fun pause() = act { exo?.pause() }

    /** The book you were in, for a button that is not on a screen of T. Right after T starts, it is still finding the books. */
    fun toggleLast() = act {
        val found = withTimeoutOrNull(10_000) { library.state.first { it is LibraryState.Ready && (it.books.isNotEmpty() || !it.scanning) } }
        val last = state.value.book ?: (found as? LibraryState.Ready)?.books.orEmpty().lastPlayed(_progress.value.orEmpty()) ?: return@act
        toggle(last.id)
    }

    fun seek(bookId: String, bookMs: Long) = act { move(bookId, bookMs, byYou = true) }

    fun skip(bookId: String, ms: Long) = act { move(bookId, position(bookId) + ms, byYou = true) }

    /** To where you were before the last jump. */
    fun jumpBack(bookId: String) = act {
        val origin = progressOf(bookId).jump?.origin ?: return@act
        update(bookId) { copy(jump = null) }
        move(bookId, origin, byYou = false)
    }

    fun forgetJump(bookId: String) = act { update(bookId) { copy(jump = null) } }

    fun setSpeed(bookId: String, speed: Float) = act {
        // Until here it was the old speed.
        if (loaded(bookId) != null) tick()
        update(bookId) { copy(speed = speed) }
        if (loaded(bookId) != null) exo?.setPlaybackSpeed(speed)
    }

    /** Null turns the timer off. */
    fun sleepAfter(minutes: Int?) = act { setSleep(minutes?.let { Sleep.After(it * 60_000L) }) }

    fun sleepAtEndOfChapter() = act { state.value.book?.let { setSleep(it.endOfChapter(position(it.id))) } }

    fun forgetProblem() = act { _state.update { it.copy(problem = null) } }

    /** Lets go of the files. Returns when the progress is on disk. */
    suspend fun stop() {
        withContext(Dispatchers.Main) {
            reading.join()
            unload()
            context.stopService(Intent(context, PlaybackService::class.java))
        }
        // The writer does one thing at a time, so everything before this is done after it.
        files.launch {}.join()
    }

    /**
     * Several books became the book [into]: the ID of each of them, and where it now begins in that book. The old
     * progress stays on disk, for when you undo it. Returns when the new progress is on disk.
     */
    suspend fun joined(into: String, parts: List<Pair<String, Long>>) {
        withContext(Dispatchers.Main) {
            reading.join()
            join(into, parts)
        }
        files.launch {}.join()
    }

    private fun join(into: String, parts: List<Pair<String, Long>>) {
        val all = _progress.value.orEmpty()
        val own = if (parts.any { it.first == into }) emptyList() else listOf(into to 0L)
        joinedProgress((parts + own).mapNotNull { (id, offset) -> all[id]?.let { it to offset } })?.let { new -> update(into) { new } }
    }

    // What PlaybackService can ask for.

    internal fun exo(): ExoPlayer = exo ?: ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                context,
                // Without these, T cannot jump in audio files that have no table of places.
                DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true).setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING),
            ),
        )
        // As speech: pauses for a spoken direction instead of talking through it.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()
        .also {
            it.addListener(Events())
            exo = it
        }

    /** Play and pause from the lock screen, the notification or a headset. */
    internal fun playWhenReady(on: Boolean) = act { if (on) resume() else exo?.pause() }

    internal fun skipLoaded(ms: Long) = act { state.value.book?.let { move(it.id, position(it.id) + ms, byYou = true) } }

    internal fun setLoadedSpeed(speed: Float) = state.value.book?.let { setSpeed(it.id, speed) }

    /** Loads the book you played last, for the play button of a headset while T is not running. */
    internal suspend fun loadLast(): Boolean = withContext(Dispatchers.Main) {
        reading.join()
        // Android gives a service that a headset started five seconds in all to show a notification.
        withTimeoutOrNull(2_000) { library.state.first { it !is LibraryState.Ready || !it.scanning || it.books.isNotEmpty() } }
        (library.state.value as? LibraryState.Ready)?.books.orEmpty().lastPlayed(_progress.value.orEmpty())?.let { load(it.id) } ?: false
    }

    internal fun hasProgress() = !store.isEmpty()

    internal fun items(): List<MediaItem> = state.value.book?.let { book -> book.files.indices.map { book.item(it, book.bookMs(it, 0)) } }.orEmpty()

    internal fun place() = state.value.book?.let { it.placeAt(position(it.id)) }

    internal fun release() {
        unload()
        exo?.release()
        exo = null
    }

    // The rest is on the main thread, and the progress was read.

    private fun act(work: suspend () -> Unit) {
        main.launch {
            reading.join()
            work()
        }
    }

    private fun progressOf(bookId: String) = _progress.value.orEmpty()[bookId] ?: BookProgress()

    private fun loaded(bookId: String): Audiobook? = state.value.book?.takeIf { it.id == bookId }

    private fun inLibrary(bookId: String): Audiobook? = (library.state.value as? LibraryState.Ready)?.books?.firstOrNull { it.id == bookId }

    /** Where the book is now: to the millisecond when it is loaded. */
    private fun position(bookId: String): Long = loaded(bookId)?.let { here(it) } ?: progressOf(bookId).positionMs

    private fun here(book: Audiobook): Long = exo().let { book.placed(it.currentMediaItemIndex.coerceIn(book.files.indices), it.currentPosition) }

    private fun update(bookId: String, save: Boolean = true, change: BookProgress.() -> BookProgress) {
        val new = progressOf(bookId).change()
        _progress.update { it.orEmpty() + (bookId to new) }
        if (!save) return
        savedAt = System.currentTimeMillis()
        files.launch {
            // The next save tries again.
            try {
                store.write(bookId, new)
            } catch (e: IOException) {
                Log.w("Audiobooks", "Progress not saved", e)
            }
        }
    }

    private fun load(bookId: String): Boolean {
        val book = inLibrary(bookId)
        if (book == null) {
            _state.update { it.copy(problem = Problem(bookId, "This book is not in your audiobook folder any more.")) }
            return false
        }
        val same = loaded(bookId)?.files?.map { it.uri } == book.files.map { it.uri }
        if (same) return true
        val timer = state.value.sleep as? Sleep.After
        unload()
        val progress = progressOf(bookId)
        val place = book.placeAt(progress.positionMs)
        _state.update { it.copy(book = book, sleep = timer, problem = null) }
        exo().run {
            setPlaybackSpeed(progress.speed)
            setMediaItems(items(), place.file, place.ms)
        }
        return true
    }

    private fun unload() {
        exo?.pause()
        // From here on, what ExoPlayer says is not about a book.
        _state.update { it.copy(book = null, playing = false, sleep = null) }
        exo?.run {
            stop()
            clearMediaItems()
            volume = 1f
        }
    }

    private fun resume() {
        val book = state.value.book ?: return
        val exo = exo()
        val now = System.currentTimeMillis()
        if (!wantsToPlay(exo)) {
            // What was left of last night's timer must not stop the book in the morning.
            if (now - maxOf(sleepSetAt, progressOf(book.id).playedAt) > BookProgress.LONG_PAUSE_MS) setSleep(null)
            val start = progressOf(book.id).resumeAt(now)
            if (start != progressOf(book.id).positionMs) move(book.id, start, byYou = false)
        }
        _state.update { it.copy(problem = null) }
        if (exo.playbackState == STATE_IDLE) exo.prepare()
        exo.play()
        // Keeps playing when T is not on the screen, and shows the notification.
        if (!serviceRuns) context.startService(Intent(context, PlaybackService::class.java))
    }

    private fun move(bookId: String, bookMs: Long, byYou: Boolean) {
        val book = loaded(bookId) ?: inLibrary(bookId) ?: return
        val to = bookMs.coerceIn(0, book.durationMs)
        if (loaded(bookId) == null) return update(bookId) { jumped(positionMs, to, System.currentTimeMillis(), byYou) }
        val place = book.placeAt(to)
        // ExoPlayer reports the jump to Events before seekTo returns.
        quiet = !byYou
        exo().seekTo(place.file, place.ms)
        quiet = false
        showChapter(book, to)
    }

    private fun setSleep(sleep: Sleep?) {
        sleepSetAt = System.currentTimeMillis()
        _state.update { it.copy(sleep = sleep) }
        exo?.volume = 1f
    }

    /** Also true while ExoPlayer still loads, or waits until a phone call is over: that does not end a stretch. */
    private fun wantsToPlay(exo: ExoPlayer) = exo.playWhenReady && (exo.playbackState == STATE_BUFFERING || exo.playbackState == STATE_READY)

    private fun tick() {
        val book = state.value.book ?: return
        val now = System.currentTimeMillis()
        val here = here(book)
        update(book.id, save = now - savedAt >= SAVE_EVERY_MS || now < savedAt) { reached(here, now) }
        showChapter(book, here)
    }

    private fun startTicking() {
        if (ticking?.isActive == true) return
        ticking = main.launch {
            while (true) {
                val left = sleepLeft()
                val wait = if (left != null && left <= FADE_MS + TICK_MS) FADE_TICK_MS else TICK_MS
                delay(wait)
                tick()
                if (exo?.isPlaying == true) countDown(wait)
            }
        }
    }

    private fun sleepLeft(): Long? = state.value.run { book?.let { sleep?.leftMs(progressOf(it.id)) } }

    private fun countDown(passedMs: Long) {
        (state.value.sleep as? Sleep.After)?.let { sleep -> _state.update { it.copy(sleep = Sleep.After(sleep.leftMs - passedMs)) } }
        val left = sleepLeft() ?: return
        if (left > 0) {
            exo?.volume = fade(left)
        } else {
            exo?.pause()
            setSleep(null)
        }
    }

    /** Android shows the title and the artist, so the chapter goes in with the artist. */
    private fun Audiobook.item(file: Int, bookMs: Long): MediaItem {
        val chapter = parts().let { it.getOrNull(it.indexAt(bookMs)) }?.title
        val about = MediaMetadata.Builder().setTitle(title).setAlbumTitle(title).setAlbumArtist(author).setSubtitle(chapter)
            .setArtist(listOfNotNull(chapter, author).joinToString(" · ")).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
            .setArtworkUri(cover?.let { Uri.fromFile(File(it)) })
        return MediaItem.Builder().setMediaId("$id/$file").setUri(files[file].uri).setMediaMetadata(about.build()).build()
    }

    /** A new chapter can begin in the middle of a file. The sound goes on when only this changes. */
    private fun showChapter(book: Audiobook, bookMs: Long) {
        val exo = exo()
        val item = book.item(exo.currentMediaItemIndex.coerceIn(book.files.indices), bookMs)
        if (exo.mediaItemCount > 0 && exo.currentMediaItem?.mediaMetadata != item.mediaMetadata) exo.replaceMediaItem(exo.currentMediaItemIndex, item)
    }

    /** Turns what ExoPlayer reports into progress, whoever asked for it: a screen, the notification or a headset. */
    private inner class Events : Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = onPlaying()

        override fun onPlaybackStateChanged(playbackState: Int) = onPlaying()

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = onPlaying()

        private fun onPlaying() {
            val book = state.value.book ?: return
            val exo = exo ?: return
            val now = System.currentTimeMillis()
            val here = here(book)
            val wantsToPlay = wantsToPlay(exo)
            when {
                exo.playbackState == STATE_ENDED -> {
                    update(book.id) { ended(book.durationMs, now) }
                    exo.pause()
                }
                wantsToPlay -> update(book.id) { played(here, now).reached(here, now) }
                progressOf(book.id).running != null -> update(book.id) { paused(here, now) }
            }
            _state.update { it.copy(playing = wantsToPlay && exo.playbackSuppressionReason == PLAYBACK_SUPPRESSION_REASON_NONE) }
            if (wantsToPlay) startTicking() else ticking?.cancel()
        }

        override fun onPositionDiscontinuity(oldPosition: PositionInfo, newPosition: PositionInfo, reason: Int) {
            val book = state.value.book ?: return
            val now = System.currentTimeMillis()
            val from = book.placed(oldPosition.mediaItemIndex, oldPosition.positionMs)
            val to = book.placed(newPosition.mediaItemIndex, newPosition.positionMs)
            when (reason) {
                DISCONTINUITY_REASON_AUTO_TRANSITION -> update(book.id) { reached(to, now) }
                DISCONTINUITY_REASON_SEEK -> {
                    val byYou = !quiet
                    update(book.id) { jumped(from, to, now, byYou) }
                    if (state.value.sleep is Sleep.EndOfChapter) setSleep(book.endOfChapter(to))
                }
                DISCONTINUITY_REASON_SEEK_ADJUSTMENT, DISCONTINUITY_REASON_INTERNAL -> update(book.id) { jumped(from, to, now, byYou = false) }
                // Files that are loaded or let go of. load and unload take care of the progress.
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val book = state.value.book ?: return
            val name = exo?.currentMediaItemIndex?.let(book.files::getOrNull)?.path?.substringAfterLast('/') ?: book.title
            val text = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, PlaybackException.ERROR_CODE_IO_NO_PERMISSION, PlaybackException.ERROR_CODE_IO_UNSPECIFIED ->
                    "T cannot open “$name”. Was it moved or deleted?"
                else -> "T cannot play “$name”. The file may be damaged."
            }
            Log.w("Audiobooks", "Playback stopped", error)
            _state.update { it.copy(problem = Problem(book.id, text)) }
        }
    }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
        const val TICK_MS = 1_000L
        const val FADE_TICK_MS = 250L
    }
}

const val SKIP_BACK_MS = -15_000L
const val SKIP_FORWARD_MS = 30_000L
