package io.github.tomasmendes94.everything.feature.audiobooks.player

import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook

/** The sleep timer. It only runs while you listen. */
sealed interface Sleep {
    data class After(val leftMs: Long) : Sleep

    /** [endMs] is in book time. */
    data class EndOfChapter(val endMs: Long) : Sleep
}

/** How long it still takes until the player has to stop. */
fun Sleep.leftMs(progress: BookProgress): Long = when (this) {
    is Sleep.After -> leftMs
    is Sleep.EndOfChapter -> ((endMs - progress.positionMs) / progress.speed).toLong()
}

fun Audiobook.endOfChapter(bookMs: Long) = Sleep.EndOfChapter(parts().nextFrom(bookMs) ?: durationMs)

/** The last seconds before the timer ends become softer and softer. */
fun fade(leftMs: Long): Float = (leftMs.toFloat() / FADE_MS).coerceIn(0f, 1f)

const val FADE_MS = 15_000L
