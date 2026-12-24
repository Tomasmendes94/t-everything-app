package io.github.tomasmendes94.everything.feature.books.store

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import java.io.File

enum class BookFormat { EPUB, PDF }

/** What a file says about itself. [cover] is a JPEG. */
class BookDetails(val format: BookFormat, val title: String, val author: String?, val cover: ByteArray?)

/** [message] can be shown as it is. */
class BookException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads the details of a book file. Throws [BookException] when T can't read it, such as one with copy protection. */
fun interface BookInspector {
    suspend fun inspect(file: File): BookDetails
}

/** Where the file of a book is. */
sealed interface FileState {
    /** Here and in the cloud. */
    data object Here : FileState

    /** Here, and waiting for a connection or on its way to the cloud. */
    data class Uploading(val progress: Float?) : FileState

    /** Only in the cloud. */
    data object InCloud : FileState
    data class Downloading(val progress: Float?) : FileState
}

data class Book(
    /** The SHA-256 of the file, so the same file added on two devices is one book. */
    val id: String,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val size: Long,
    /** A JPEG on this device. */
    val cover: String?,
    val file: FileState,
    /** From 0 to 1, on the device where you read last. Null when you have not opened it. */
    val progress: Double?,
    /** Milliseconds; when you read it last on any device, or else when you added it. */
    val lastUsed: Long,
)

/** Where one device is in a book. [locator] is Readium's, as JSON; [progress] is from 0 to 1. */
data class Place(val locator: String, val progress: Double, val at: Long, val device: String, val deviceName: String)

/** Where to open a book. */
sealed interface Opening {
    /** [place] is null for a book you have not read yet. */
    data class At(val place: Place?) : Opening

    /** You read on both devices without a connection, so T can't know which one counts. */
    data class Ask(val here: Place, val there: Place) : Opening
}

interface BookStore {
    /** Most recently used first. Null while signed out or loading. */
    val books: Flow<List<Book>?>

    /** Copies the file into T, reads its details and sends it to the cloud. Throws [BookException]. */
    suspend fun add(uri: Uri): Book

    /** The file on this device; fetches it first when it is only in the cloud. Throws [BookException]. */
    suspend fun open(id: String): File

    /** Asks the cloud first, for at most two seconds. */
    suspend fun opening(id: String): Opening

    /** The place of the other device each time it moves while you are reading here. */
    fun otherPlace(id: String): Flow<Place>

    /** Returns at once and works offline. */
    fun savePlace(id: String, locator: String, progress: Double)

    /** From this device only; the book stays in the cloud. */
    suspend fun removeFromDevice(id: String)

    /** Everywhere: the file, the place and the details. */
    suspend fun delete(id: String)
}
