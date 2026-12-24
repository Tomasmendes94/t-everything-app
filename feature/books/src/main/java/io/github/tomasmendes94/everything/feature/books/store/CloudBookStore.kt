package io.github.tomasmendes94.everything.feature.books.store

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.data.ModuleStore
import io.github.tomasmendes94.everything.core.files.FileCloud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Your books, the same on every device: details and places through Firestore, files through [files]. */
class CloudBookStore(
    private val context: Context,
    private val cloud: ModuleStore,
    private val files: FileCloud,
    private val inspector: BookInspector,
    private val scope: CoroutineScope,
) : BookStore {
    private val prefs = context.getSharedPreferences("books", Context.MODE_PRIVATE)
    private val deviceId by lazy {
        prefs.getString(DEVICE, null) ?: UUID.randomUUID().toString().replace("-", "").also { prefs.edit { putString(DEVICE, it) } }
    }
    private val deviceName = if (context.resources.configuration.smallestScreenWidthDp >= 600) "Tablet" else "Phone"

    private val local by lazy { LocalBooks(File(context.filesDir, "books")) }

    private val shelf: StateFlow<Shelf?> =
        cloud.answers(BOOKS).map { it?.let(::Shelf) }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Goes up when a file on this device came or went. */
    private val disk = MutableStateFlow(0)
    private val uploading = MutableStateFlow<Map<String, Float?>>(emptyMap())
    private val downloading = MutableStateFlow<Map<String, Float?>>(emptyMap())
    private val uploads = ConcurrentHashMap<String, Job>()
    private val downloads = ConcurrentHashMap<String, Deferred<Result<File>>>()

    /** Transfers not to start again by themselves before the next connection. */
    private val tried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val adding = Mutex()

    /** For every change of which books are on this device. */
    private val changing = Mutex()

    init {
        scope.launch(Dispatchers.IO) {
            var connected = false
            shelf.collect { shelf ->
                val nowConnected = shelf?.answer?.fromServer == true
                if (nowConnected && !connected) tried.clear()
                connected = nowConnected
                if (shelf != null) changing.withLock { follow(shelf) }
            }
        }
    }

    override val books: Flow<List<Book>?> = combine(shelf, disk, uploading, downloading) { shelf, _, up, down ->
        shelf?.books?.map { (id, book) -> book.toBook(id, up, down) }?.sortedByDescending { it.lastUsed }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun SyncedBook.toBook(id: String, up: Map<String, Float?>, down: Map<String, Float?>): Book {
        val newest = places.newest()?.place
        return Book(
            id, title, author, format, size,
            cover = local.cover(id)?.path,
            file = when {
                local.file(id) == null -> if (id in down) FileState.Downloading(down[id]) else FileState.InCloud
                local.isUnsent(id) -> FileState.Uploading(up[id])
                else -> FileState.Here
            },
            progress = newest?.progress,
            lastUsed = newest?.at ?: added,
        )
    }

    /** Brings the files on this device in line with what the cloud says. */
    private suspend fun follow(shelf: Shelf) {
        val known = prefs.getStringSet(KNOWN, null).orEmpty()
        val deleted = deletedBooks(known, shelf.answer)
        deleted.forEach { id ->
            // It was deleted while this device was still sending it.
            val sending = local.isUnsent(id)
            forget(id)
            if (sending) deleteInCloud(id)
        }
        val nowKnown = known + shelf.confirmed - deleted
        if (nowKnown != known) prefs.edit { putStringSet(KNOWN, nowKnown) }

        shelf.books.forEach { (id, book) ->
            if (local.isUnsent(id)) {
                // Not before the cloud has it in writing, or the other device would never hear of it.
                if (book.fileInCloud && id in shelf.confirmed) {
                    local.setUnsent(id, false)
                    disk.update { it + 1 }
                } else if (id !in tried) {
                    upload(id)
                }
            }
            if (shelf.answer.fromServer && book.coverInCloud && local.cover(id) == null && tried.add(coverName(id))) fetchCover(id)
        }
    }

    override suspend fun add(uri: Uri): Book = withContext(Dispatchers.IO) {
        adding.withLock {
            loaded()
            val folder = File(context.cacheDir, "adding-book")
            try {
                folder.deleteRecursively()
                folder.mkdirs()
                // The inspector uses the name when the file itself has no title.
                val name = fileName(uri)
                val file = File(folder, name)
                val id = (context.contentResolver.openInputStream(uri) ?: throw IOException("Nothing to open"))
                    .use { from -> file.outputStream().use { to -> copyAndHash(from, to) } }
                val book = loaded().books[id]
                if (book != null) addCopy(id, book, file) else addNew(id, file, inspector.inspect(file), name)
            } catch (e: IOException) {
                throw BookException("T could not copy this file. Check that there is enough space, and try again.", e)
            } catch (e: SecurityException) {
                throw BookException("T has no access to this file. Choose it again.", e)
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    /** The same file is one book. The copy still helps when this device did not have it, and more so when the cloud doesn't. */
    private suspend fun addCopy(id: String, book: SyncedBook, file: File): Book {
        changing.withLock {
            if (local.file(id) == null) {
                local.put(id, book.format, file)
                if (book.fileInCloud) local.setUnsent(id, false) else upload(id)
                disk.update { it + 1 }
            }
        }
        return book.toBook(id, uploading.value, downloading.value)
    }

    private suspend fun addNew(id: String, file: File, details: BookDetails, name: String): Book {
        val fields = SyncedBook.fields(details, file.length(), name, deviceName, System.currentTimeMillis())
        val cover = details.cover?.let(::smallCover)
        changing.withLock {
            local.put(id, details.format, file)
            if (cover != null) local.coverPath(id).writeBytes(cover)
            cloud.save(BOOKS, id, fields.mapKeys { listOf(it.key) })
            disk.update { it + 1 }
        }
        // Firestore shows its own changes at once. Not uploading before that: the end of the upload is only noted for a book on the shelf.
        withTimeoutOrNull(LOADING) { shelf.first { it?.books?.containsKey(id) == true } }
        changing.withLock { upload(id) }
        return checkNotNull(SyncedBook.from(fields)).toBook(id, uploading.value, downloading.value)
    }

    override suspend fun open(id: String): File = withContext(Dispatchers.IO) {
        local.file(id)?.let { return@withContext it }
        val book = loaded().books[id] ?: throw BookException(DELETED)
        if (!book.fileInCloud) throw BookException("Not uploaded yet from your ${(book.from ?: "other device").lowercase()}. Open T there while it is online.")
        // In the scope of T, so the download goes on when you leave the screen.
        val download = downloads.computeIfAbsent(id) { scope.async(Dispatchers.IO) { download(id, book.format) } }
        try {
            download.await().getOrThrow()
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw BookException(DELETED, e)
        }
    }

    private suspend fun download(id: String, format: BookFormat): Result<File> = try {
        downloading.update { it + (id to null) }
        val file = local.path(id, format)
        files.download(cloudName(id), file) { progress -> downloading.update { if (id in it) it + (id to progress) else it } }
        Result.success(file)
    } catch (e: IOException) {
        Result.failure(BookException(e.message ?: "The book could not be downloaded.", e))
    } finally {
        downloading.update { it - id }
        disk.update { it + 1 }
        downloads.remove(id)
    }

    /** The job itself also goes on when T is closed; this follows it, and tells the other device when it is done. */
    private fun upload(id: String) {
        if (uploads[id]?.isActive == true) return
        val file = local.file(id) ?: return
        uploading.update { it + (id to null) }
        uploads[id] = scope.launch(Dispatchers.IO) {
            try {
                // First the cover: it is small, and the other device can show it before the book is there.
                local.cover(id)?.let {
                    files.upload(coverName(id), it)
                    markInCloud(id, SyncedBook.COVER_IN_CLOUD)
                }
                files.upload(cloudName(id), file) { progress -> uploading.update { if (id in it) it + (id to progress) else it } }
                markInCloud(id, SyncedBook.FILE_IN_CLOUD)
            } catch (e: IOException) {
                Log.w(TAG, "Not uploaded", e)
            } finally {
                tried += id
                uploading.update { it - id }
            }
        }
    }

    private fun markInCloud(id: String, field: String) {
        if (shelf.value?.books?.containsKey(id) == true) cloud.save(BOOKS, id, mapOf(listOf(field) to true))
    }

    private fun fetchCover(id: String) {
        scope.launch(Dispatchers.IO) {
            try {
                files.download(coverName(id), local.coverPath(id))
                disk.update { it + 1 }
            } catch (e: IOException) {
                Log.i(TAG, "No cover", e)
            }
        }
    }

    override suspend fun opening(id: String): Opening {
        withTimeoutOrNull(2_000) { cloud.sync(BOOKS) }
        // Asked again, because [shelf] can be a moment behind what was just fetched.
        val places = cloud.documents(BOOKS).first()?.get(id)?.let(SyncedBook::from)?.places.orEmpty()
        // Until [shelf] has them too, [otherPlace] would take them for news and [savePlace] would not know them.
        withTimeoutOrNull(2_000) { shelf.first { it?.books?.get(id)?.places.orEmpty().include(places) } }
        return opening(places, deviceId)
    }

    override fun otherPlace(id: String): Flow<Place> = shelf.filterNotNull()
        .map { it.books[id]?.places.orEmpty().ofOthers(deviceId).newest()?.place }
        .distinctUntilChanged().drop(1).filterNotNull()

    override fun savePlace(id: String, locator: String, progress: Double) {
        val book = shelf.value?.books?.get(id) ?: return
        val place = nextPlace(book.places, deviceId, deviceName, locator, progress, System.currentTimeMillis()) ?: return
        cloud.save(BOOKS, id, mapOf(listOf(SyncedBook.PLACES, deviceId) to place.fields()))
    }

    override suspend fun removeFromDevice(id: String) = withContext(Dispatchers.IO) {
        val shelf = loaded()
        changing.withLock {
            if (local.isUnsent(id) || shelf.books[id]?.fileInCloud != true) {
                throw BookException("This book is not in the cloud yet, so this is the only copy. Try again when it is uploaded.")
            }
            local.deleteFile(id)
            disk.update { it + 1 }
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        loaded()
        changing.withLock {
            cloud.delete(BOOKS, id)
            forget(id)
            prefs.edit { putStringSet(KNOWN, prefs.getStringSet(KNOWN, null).orEmpty() - id) }
            deleteInCloud(id)
        }
    }

    private fun forget(id: String) {
        uploads.remove(id)?.cancel()
        downloads.remove(id)?.cancel()
        uploading.update { it - id }
        downloading.update { it - id }
        local.deleteAll(id)
        disk.update { it + 1 }
    }

    /** Within [changing], so that the upload of the same book added again comes after it. */
    private suspend fun deleteInCloud(id: String) {
        listOf(cloudName(id), coverName(id)).forEach { name ->
            try {
                files.delete(name)
            } catch (e: IOException) {
                Log.w(TAG, "Still in the cloud: a deleted file", e)
            }
        }
    }

    /** Without a connection and with nothing on the device yet, Firestore needs about ten seconds to give up. */
    private suspend fun loaded(): Shelf = withTimeoutOrNull(LOADING) { shelf.filterNotNull().first() }
        ?: throw BookException("Your books are not loaded. Check that you are signed in to T.")

    private fun fileName(uri: Uri): String {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment
        return name?.substringAfterLast('/')?.takeLast(100)?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "Book"
    }

    private fun cloudName(id: String) = "books/$id"

    private fun coverName(id: String) = "books/$id.jpg"

    private companion object {
        const val TAG = "Books"
        const val BOOKS = "books"
        const val DEVICE = "device"

        /** Books that the cloud had when this device last heard from it. */
        const val KNOWN = "known"
        const val LOADING = 12_000L
        const val DELETED = "This book was deleted."
    }
}
