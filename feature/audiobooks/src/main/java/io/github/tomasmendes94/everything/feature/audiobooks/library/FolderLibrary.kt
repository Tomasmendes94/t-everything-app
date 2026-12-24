package io.github.tomasmendes94.everything.feature.audiobooks.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/** Everything one look at the folder gave, for the organiser. [infos] is by path and has only the audio that can be read. */
internal class Look(val entries: List<Entry>, val infos: Map<String, FileInfo>)

/**
 * The folder on disk is the truth. What T keeps itself is an index of which files belong to which book ID, so that a book is
 * still the same one when its files have moved. Nothing but a successful look at the folder changes that index.
 */
class FolderLibrary(context: Context, internal val scope: CoroutineScope) : Library {
    private val resolver = context.contentResolver
    private val dir = File(context.filesDir, "audiobooks")
    private val indexFile = File(dir, "index.json")
    private val reader = FileReader(resolver, File(dir, "covers"))
    private val cache by lazy { InfoCache(File(dir, "files.json")) }
    internal val log = MoveLog(File(dir, "moves"))

    /** One at a time: a look at the folder, or moving files in it. */
    private val lock = Mutex()
    @Volatile private var index: Index? = null
    internal val folderUri get() = index?.folder

    private val _state = MutableStateFlow(if (indexFile.exists()) LibraryState.Ready("", emptyList(), scanning = true) else LibraryState.NoFolder)
    override val state: StateFlow<LibraryState> = _state

    private val _joined = MutableStateFlow(emptyList<Joined>())

    /**
     * Books that became one, oldest first. Kept until [carriedOver], also when T is closed, so that no place gets lost:
     * give each to the player, then call [carriedOver].
     */
    val joined: StateFlow<List<Joined>> = _joined

    private val loading = scope.launch(Dispatchers.IO) {
        lock.withLock {
            index = load()
            show(scanning = false)
        }
    }

    override suspend fun chooseFolder(folder: Uri) = locked {
        try {
            resolver.takePersistableUriPermission(folder, ACCESS)
        } catch (e: SecurityException) {
            Log.w(TAG, "No lasting access to the folder", e)
        }
        val old = index
        try {
            val name = FolderTree(resolver, folder).name()
            save(old?.inFolder(folder.toString(), name) ?: Index(folder.toString(), name))
        } catch (e: IOException) {
            Log.w(TAG, "Cannot use the folder", e)
            _state.value = LibraryState.NoAccess
            return@locked
        }
        if (old != null && old.folder != folder.toString()) {
            try {
                resolver.releasePersistableUriPermission(Uri.parse(old.folder), ACCESS)
            } catch (_: SecurityException) { // it was gone already
            }
        }
        scan()
    }

    override suspend fun rescan() {
        locked { scan() }
    }

    suspend fun carriedOver(join: Joined) = locked { index?.let { save(it.copy(joined = it.joined - join)) } }

    /** For the organiser: what is in the folder now. Null without a folder that can be read. */
    internal suspend fun look(): Look? = locked { scan() }

    /** For the organiser: [block] moves files, and then the index learns where they are, also when it failed halfway. */
    internal suspend fun <T> moveFiles(block: (Index, FolderTree) -> T): T = locked {
        // First finish what an earlier run left, or the index does not know the files that [block] is about.
        scan() ?: throw NoFolderAccess()
        val now = index!!
        show(scanning = true)
        try {
            block(now, FolderTree(resolver, Uri.parse(now.folder)))
        } finally {
            scan()
        }
    }

    /** Goes on when the screen that asked for it is closed. */
    private suspend fun <T> locked(block: suspend () -> T): T {
        loading.join()
        return scope.async(Dispatchers.IO) { lock.withLock { runCatching { block() } } }.await().getOrThrow()
    }

    private fun load(): Index? {
        if (!indexFile.exists()) return null
        return try {
            index(JSONObject(indexFile.readText()))
        } catch (e: Exception) { // JSONException or IOException
            // Should not happen with how it is written. If it does, the file still has the IDs, so it is kept.
            Log.e(TAG, "Index unreadable", e)
            indexFile.renameTo(File(dir, "index-${System.currentTimeMillis()}.bad"))
            null
        }
    }

    private fun save(next: Index) {
        writeSafely(indexFile, next.toJson().toString())
        index = next
        _joined.value = next.joined
    }

    private fun show(scanning: Boolean) {
        val now = index
        _joined.value = now?.joined.orEmpty()
        _state.value = if (now == null) LibraryState.NoFolder else LibraryState.Ready(now.folderName, now.books, scanning)
    }

    /** Returns null, and leaves the index alone, when the folder cannot be reached. */
    private suspend fun scan(): Look? {
        val index = index ?: return null
        if (_state.value is LibraryState.Ready) show(scanning = true)
        return try {
            val entries = FolderTree(resolver, Uri.parse(index.folder)).walk()
            val run = log.latest(index.folder)?.takeIf { it.state != MoveRun.State.SETTLED }
            val infos = read(entries.filter { it.audio }, run)
            val groups = groupBooks(entries.filter { it.path in infos }) { infos.getValue(it.path) }
            val images = entries.filter { !it.folder && isImage(it.name) }.groupBy { bookFolder(it.path) }
            fun cover(group: Group) = reader.cover(group.files.filter { infos.getValue(it.path).picture }, coverImages(group, images[group.folder].orEmpty()))
            val next = nextIndex(index, groups, run?.takeIf { it.key != index.settled }, { infos.getValue(it.path) }, ::cover) { UUID.randomUUID().toString() }
            if (next != index) save(next)
            // Only now that the index is on disk can the run be closed.
            run?.let { log.settle(it, entries, System.currentTimeMillis()) }
            reader.keepOnly(next.books.mapNotNull { it.cover }.toSet())
            show(scanning = false)
            Look(entries, infos)
        } catch (e: NoFolderAccess) {
            Log.w(TAG, "Cannot reach the folder", e)
            _state.value = LibraryState.NoAccess
            null
        } catch (e: IOException) { // T's own files: the storage is full
            Log.e(TAG, "Cannot save the library", e)
            show(scanning = false)
            null
        }
    }

    private suspend fun read(audio: List<Entry>, run: MoveRun?): Map<String, FileInfo> = coroutineScope {
        val here = byPath(audio)
        val before = run?.moves.orEmpty().flatMap { move -> whereNow(move, here)?.let { now -> listOf(now to move.from, now to move.to) }.orEmpty() }
            .filter { (now, old) -> now != old }.toMap()
        val cached = audio.associateWith { cache.get(it, before[it.path]) }
        // The first time takes minutes for a large folder. What is read is kept in between, for when T is closed.
        audio.filter { cached[it] == null }.chunked(40).forEach { some ->
            some.map { file -> async(reading) { reader.info(file)?.let { cache.put(file, it) } } }.awaitAll()
            cache.save()
        }
        cached.forEach { (file, info) -> if (info != null && cache.get(file) == null) cache.put(file, info) }
        cache.keepOnly(audio.map { it.path }.toSet())
        cache.save()
        buildMap { audio.forEach { file -> cache.get(file)?.let { put(file.path, it) } } }
    }

    private companion object {
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** More at once is not faster: Android reads media in one process of its own. */
        val reading = Dispatchers.IO.limitedParallelism(4)
    }
}
