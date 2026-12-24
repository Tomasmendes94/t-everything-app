package io.github.tomasmendes94.everything.core.files

import java.io.File

/** How a file is getting on, from 0 to 1. */
typealias OnProgress = (Float) -> Unit

/**
 * T's files in your Google Cloud: what is too large for Firestore. Paths are "<module>/<name>", such as
 * "books/1f3c...e9". Every call throws [java.io.IOException] with a message that can be shown.
 */
interface FileCloud {
    /** Goes on where it stopped when it was interrupted. Does nothing when the file is already there. */
    suspend fun upload(path: String, file: File, onProgress: OnProgress = {})

    /** [to] only exists once all of it is there. */
    suspend fun download(path: String, to: File, onProgress: OnProgress = {})

    /** Returns when it is queued: it happens once there is a connection, before any later upload to [path]. Fine when it is not there. */
    suspend fun delete(path: String)
}
