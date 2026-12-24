package io.github.tomasmendes94.everything.feature.audiobooks.library

internal data class KnownFile(val path: String, val size: Long)

/** A book T has seen, and where its files were. It is kept when they are gone: they may be back tomorrow. */
internal data class KnownBook(val id: String, val files: List<KnownFile>, val named: Named? = null)

/**
 * Several books turned out to be parts of one. Each part is a book ID, with where that part starts in the time of the new book. The place and what you heard of the parts belong to [into] now.
 */
data class Joined(val into: String, val parts: List<Pair<String, Long>>)

/** What T has to remember about the folder. The IDs in it are what your place in every book hangs on. */
internal data class Index(
    val folder: String,
    val folderName: String,
    val known: List<KnownBook> = emptyList(),
    /** The books as they were shown last. */
    val books: List<Audiobook> = emptyList(),
    /** Not yet carried over by the player. */
    val joined: List<Joined> = emptyList(),
    /** The last run of the organiser of which the moves are in here, see [MoveRun.key]. */
    val settled: String? = null,
) {
    /** The paths meant places in another folder, so from now on only a file's name and size say something. */
    fun inFolder(uri: String, name: String) = if (uri == folder) this else Index(
        uri, name, known.map { book -> book.copy(files = book.files.map { it.copy(path = "?/" + it.path.removePrefix("?/")) }) }, emptyList(), joined, settled,
    )
}

/** Which ID each group gets, and what the index has to remember from now on. */
internal class Matched(val ids: List<String>, val known: List<KnownBook>, val joined: List<Joined>)

/**
 * Recognises the books in [groups]. A file is the one T knew when it has the same path and size, else the same name and size
 * somewhere else, else just the same path (you changed its tags). [moved] says where T itself put files: old path to new path.
 */
internal fun matchBooks(
    groups: List<Group>, known: List<KnownBook>, moved: Map<String, String>, duration: (Entry) -> Long, newId: () -> String,
): Matched {
    class Slot(val book: KnownBook, val order: Int, val path: String, val size: Long)

    val slots = known.flatMap { book -> book.files.mapIndexed { index, file -> Slot(book, index, moved[key(file.path)] ?: file.path, file.size) } }
    val files = groups.flatMap { it.files }
    val found = HashMap<Entry, Slot>()
    val used = HashSet<Slot>()
    fun match(ofSlot: (Slot) -> Any, ofFile: (Entry) -> Any) {
        val free = slots.filter { it !in used }.groupByTo(HashMap(), ofSlot)
        for (file in files) {
            if (file in found) continue
            val slot = free[ofFile(file)]?.removeFirstOrNull() ?: continue
            found[file] = slot
            used += slot
        }
    }
    match({ key(it.path) to it.size }, { key(it.path) to it.size })
    match({ key(fileName(it.path)) to it.size }, { key(it.name) to it.size })
    match({ bareName(it.path) to it.size }, { bareName(it.path) to it.size })
    match({ key(it.path) }, { key(it.path) })

    // Every known book lives on in one group: where most of its files are.
    class Home(val book: KnownBook, val firstFile: Int)
    val homes = HashMap<Int, MutableList<Home>>()
    groups.flatMapIndexed { index, group -> group.files.mapIndexedNotNull { at, file -> found[file]?.let { Triple(it, index, at) } } }
        .groupBy { it.first.book }
        .forEach { (book, places) ->
            val (group, here) = places.groupBy { it.second }.entries.maxWith(compareBy({ it.value.size }, { -it.value.minOf { place -> place.first.order } }))
            homes.getOrPut(group) { mutableListOf() } += Home(book, here.minBy { it.first.order }.third)
        }

    val joined = mutableListOf<Joined>()
    val now = groups.mapIndexed { index, group ->
        val own = homes[index].orEmpty().sortedBy { it.firstFile }
        val first = own.firstOrNull()?.book
        // Parts that became one get a new ID, so that the progress of each part is still there after an undo.
        val id = first?.id?.takeIf { own.size == 1 } ?: newId()
        if (own.size > 1) joined += Joined(id, own.map { home -> home.book.id to group.files.take(home.firstFile).sumOf(duration) })
        KnownBook(id, group.files.map { KnownFile(it.path, it.size) }, first?.named)
    }
    val seen = homes.values.flatten().map { it.book.id }.toSet()
    return Matched(now.map { it.id }, now + known.filter { it.id !in seen }, joined)
}

/** Without a number that the organiser put in front, or took away. */
private fun bareName(path: String) = key(fileName(path).replace(numbering, ""))

/** What one look at the folder makes of it. */
internal fun nextIndex(index: Index, groups: List<Group>, run: MoveRun?, info: (Entry) -> FileInfo, cover: (Group) -> String?, newId: () -> String): Index {
    val files = groups.flatMap { it.files }
    val here = byPath(files)
    val moved = run?.let { it.moves.mapNotNull { move -> whereNow(move, here)?.let { now -> key(move.from) to now } }.toMap() }.orEmpty()
    // After an undo the books are again what they were before, also those that had become one.
    val known = if (run?.state == MoveRun.State.UNDOING) run.before + index.known.filter { book -> run.before.none { it.id == book.id } } else index.known
    val matched = matchBooks(groups, known, moved, { info(it).durationMs }, newId)
    val named = if (run?.state == MoveRun.State.MOVING) run.names else emptyMap()
    val now = matched.known.mapIndexed { at, book -> groups.getOrNull(at)?.folder?.let { named[key(it)] }?.let { book.copy(named = it) } ?: book }
    val books = groups.mapIndexed { at, group -> bookOf(now[at].id, group, now[at].named, cover(group), info) }
    return index.copy(
        known = now, books = books.sortedWith(compareBy(naturalOrder) { it.title }), joined = index.joined + matched.joined, settled = run?.key ?: index.settled,
    )
}
