package io.github.tomasmendes94.everything.feature.books.store

import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Fields

// What is synced, and how it is written in Firestore. The ID of a book is the SHA-256 of its file.
//   modules/books/books/<id>   the details, whether the file and the cover are in the cloud yet, and
//                              places.<device>: where that device is. Each device writes only its own place.
// The files are in Cloud Storage: books/<id>, and its cover books/<id>.jpg.

internal data class SyncedBook(
    val title: String,
    val author: String?,
    val format: BookFormat,
    val size: Long,
    val added: Long,
    /** The name of the device that added it. */
    val from: String?,
    val fileInCloud: Boolean,
    val coverInCloud: Boolean,
    val places: List<SavedPlace>,
) {
    companion object {
        const val TITLE = "title"
        const val FILE_IN_CLOUD = "uploaded"
        const val COVER_IN_CLOUD = "cover"
        const val PLACES = "places"

        /** Null for what is not a complete book, such as a place saved after the other device deleted the book. */
        fun from(fields: Fields): SyncedBook? {
            return SyncedBook(
                title = fields[TITLE] as? String ?: return null,
                author = fields["author"] as? String,
                format = BookFormat.entries.firstOrNull { it.name == fields["format"] } ?: return null,
                size = fields["size"].long() ?: return null,
                added = fields["added"].long() ?: 0,
                from = fields["from"] as? String,
                fileInCloud = fields[FILE_IN_CLOUD] == true,
                coverInCloud = fields[COVER_IN_CLOUD] == true,
                places = (fields[PLACES] as? Map<*, *>).orEmpty()
                    .mapNotNull { (device, place) -> SavedPlace.from(device as String, place as? Map<*, *> ?: return@mapNotNull null) },
            )
        }

        fun fields(details: BookDetails, size: Long, fileName: String, device: String, now: Long): Fields = mapOf(
            TITLE to details.title,
            "author" to details.author,
            "format" to details.format.name,
            "size" to size,
            "added" to now,
            "from" to device,
            "fileName" to fileName,
            // Left over from before, if the book was deleted and is added again.
            FILE_IN_CLOUD to null,
            COVER_IN_CLOUD to null,
        )
    }
}

/** An answer of the cloud, read. */
internal class Shelf(val answer: Answer) {
    val books: Map<String, SyncedBook> =
        answer.documents.mapNotNull { (id, fields) -> SyncedBook.from(fields)?.let { id to it } }.toMap()

    /** The books the cloud has. */
    val confirmed: Set<String> = confirmedBooks(answer)
}

// Only a book without its title is gone: one that this version of T can't read may come from a newer version.
private fun Answer.has(id: String) = documents[id]?.get(SyncedBook.TITLE) != null

/**
 * Which of the [known] books were deleted. This decides which files are removed from this device, so what the device
 * remembers does not count: that is empty after a sign-in, and can be old without a connection. [known] are books that
 * the cloud once had, so one that was only just added here is never taken for a deleted one.
 */
internal fun deletedBooks(known: Set<String>, answer: Answer): Set<String> =
    if (answer.fromServer) known.filterNotTo(HashSet()) { answer.has(it) } else emptySet()

internal fun confirmedBooks(answer: Answer): Set<String> =
    if (answer.fromServer) answer.documents.keys.filterTo(HashSet()) { answer.has(it) && it !in answer.unsent } else emptySet()

internal fun Any?.long(): Long? = (this as? Number)?.toLong()
