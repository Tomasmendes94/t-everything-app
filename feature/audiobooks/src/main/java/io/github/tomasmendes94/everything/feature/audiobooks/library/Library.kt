package io.github.tomasmendes94.everything.feature.audiobooks.library

import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/** One audio file. [path] is relative to the audiobook folder: "Author/Title/01.mp3". */
data class AudioFile(val path: String, val uri: String, val size: Long, val durationMs: Long, val title: String? = null)

/** [startMs] is in the book's own time. */
data class Chapter(val title: String, val startMs: Long)

/** A place in one of the files. */
data class FilePlace(val file: Int, val ms: Long)

/**
 * "Book time" is the time from the start of the first file, at normal speed. Everything about where you are and
 * what you heard is in book time.
 */
data class Audiobook(
    /** Stays the same when T or you move or rename its files. */
    val id: String,
    val title: String,
    val author: String?,
    /** In the order they are played. Never empty. */
    val files: List<AudioFile>,
    /** In order, the first one at 0. Empty when the book has none. */
    val chapters: List<Chapter>,
    /** A JPEG on this device, at most 1024 px. Null when neither the files nor the folder have a cover. */
    val cover: String?,
) {
    val durationMs: Long get() = files.sumOf { it.durationMs }

    fun bookMs(file: Int, ms: Long): Long = files.take(file).sumOf { it.durationMs } + ms

    fun placeAt(bookMs: Long): FilePlace {
        var left = bookMs.coerceIn(0, durationMs)
        files.forEachIndexed { index, file ->
            if (left < file.durationMs || index == files.lastIndex) return FilePlace(index, left)
            left -= file.durationMs
        }
        error("A book without files")
    }

    fun chapterAt(bookMs: Long): Chapter? = chapters.lastOrNull { it.startMs <= bookMs }
}

sealed interface LibraryState {
    /** You have not chosen the folder yet. */
    data object NoFolder : LibraryState

    /** The folder is gone, or Android no longer lets T in. */
    data object NoAccess : LibraryState

    /** [books] can be from last time while [scanning]. Sorted by title. */
    data class Ready(val folder: String, val books: List<Audiobook>, val scanning: Boolean) : LibraryState
}

/** The audiobooks in the folder you chose. */
interface Library {
    val state: StateFlow<LibraryState>

    /** [folder] comes from Android's folder picker. Keeps the permission and scans. */
    suspend fun chooseFolder(folder: Uri)

    /** Looks for books that were added, moved or removed. Quick when little changed. */
    suspend fun rescan()
}
