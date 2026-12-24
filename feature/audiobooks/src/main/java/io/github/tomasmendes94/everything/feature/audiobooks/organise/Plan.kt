package io.github.tomasmendes94.everything.feature.audiobooks.organise

import io.github.tomasmendes94.everything.feature.audiobooks.library.Entry
import io.github.tomasmendes94.everything.feature.audiobooks.library.FileInfo
import io.github.tomasmendes94.everything.feature.audiobooks.library.Move
import io.github.tomasmendes94.everything.feature.audiobooks.library.Named
import io.github.tomasmendes94.everything.feature.audiobooks.library.bookFolder
import io.github.tomasmendes94.everything.feature.audiobooks.library.byPath
import io.github.tomasmendes94.everything.feature.audiobooks.library.fileName
import io.github.tomasmendes94.everything.feature.audiobooks.library.join
import io.github.tomasmendes94.everything.feature.audiobooks.library.key
import io.github.tomasmendes94.everything.feature.audiobooks.library.naturalOrder
import io.github.tomasmendes94.everything.feature.audiobooks.library.numbering
import io.github.tomasmendes94.everything.feature.audiobooks.library.parentOf
import io.github.tomasmendes94.everything.feature.audiobooks.library.partNumber
import io.github.tomasmendes94.everything.feature.audiobooks.library.playingOrder

/** What happens to one book. */
internal class PlannedBook(
    val folder: String,
    val named: Named,
    /** Its files as they are now, in playing order. */
    val files: List<String>,
    /** Never empty: a book that is in place is not planned. */
    val moves: List<Move>,
    /** The names get a number in front, because otherwise the order would be wrong or two would be the same. */
    val numbered: Boolean,
    /** The places in the list of wanted books that went into it. */
    val from: List<Int>,
)

/**
 * How to get from the folder as it is to the [wanted] books, each in "Author/Title". Null stands for a book you leave alone.
 * Two with the same author and title become one.
 */
internal fun planMoves(wanted: List<Wanted?>, entries: List<Entry>, infos: Map<String, FileInfo>): List<PlannedBook> {
    val here = byPath(entries)
    val taken = entries.filter { !it.folder }.mapTo(HashSet()) { key(it.path) }
    val audioIn = infos.keys.flatMap { path -> foldersAround(path).map { it to path } }.groupBy({ it.first }, { it.second })
    val loose = entries.filter { !it.folder && !it.audio && it.size < SMALL }
    return wanted.withIndex().filter { it.value != null }
        .groupBy { (_, book) -> key(folderFor(book!!)) }
        .values.mapNotNull { same ->
            val parts = same.sortedWith(compareBy(naturalOrder) { it.value!!.files.first() })
            val first = parts.first().value!!
            val folder = folderFor(first)
            val files = parts.flatMap { it.value!!.files }
            val (names, numbered) = names(folder, files, infos, taken)
            val audio = files.zip(names) { from, to -> from to to }
            audio.forEach { (_, to) -> taken += key(to) }
            val others = companions(folder, files, loose, audioIn, taken)
            val moves = (audio + others).filter { (from, to) -> key(from) != key(to) }.map { (from, to) -> Move(from, to, here.getValue(key(from)).size) }
            if (moves.isEmpty()) null
            else PlannedBook(folder, Named(first.title.trim(), first.author?.trim()?.ifEmpty { null }), files, moves, numbered, parts.map { it.index })
        }
}

private fun folderFor(book: Wanted) = join(book.author?.takeIf { it.isNotBlank() }?.let(::safeName).orEmpty(), titleFolder(book.title))

/** A folder called "Part 2" would be taken for a piece of the folder around it. */
private fun titleFolder(title: String) = safeName(title).let { if (partNumber(it) != null) "Book - $it" else it }

/** A name that Android's storage takes as it is, and that is not hidden. */
internal fun safeName(text: String): String {
    val plain = text.replace(Regex(""":\s"""), " - ").replace(Regex("""["*/:<>?\\|\p{Cntrl}]"""), " ").replace(Regex("""\s+"""), " ")
    return shorten(plain.trim(' ', '.'), 120).trim(' ', '.').ifEmpty { "Unknown" }
}

/** The storage counts bytes, not letters. */
private fun shorten(text: String, bytes: Int): String {
    var short = text
    while (short.toByteArray().size > bytes) short = short.dropLast(if (short.last().isLowSurrogate()) 2 else 1)
    return short
}

/** Where the files go, in the same order, and whether they had to be numbered. */
private fun names(folder: String, files: List<String>, infos: Map<String, FileInfo>, taken: Set<String>): Pair<List<String>, Boolean> {
    fun plays(paths: List<String>): Boolean {
        val order = playingOrder(paths.indices.toList(), { paths[it] }, { infos.getValue(files[it]) })
        return order == paths.indices.toList()
    }
    // Already together, perhaps with a folder per disc.
    if (files.all { bookFolder(it)?.let(::key) == key(folder) } && plays(files)) return files to false

    val own = files.mapTo(HashSet(), ::key)
    fun free(path: String) = key(path) !in taken || key(path) in own
    val asTheyAre = files.map { join(folder, fileName(it)) }
    if (asTheyAre.distinctBy(::key).size == files.size && asTheyAre.all(::free) && plays(asTheyAre) && asTheyAre == asTheyAre.sortedWith(naturalOrder)) return asTheyAre to false

    // Numbers from another order go, unless they are all that tells two files apart.
    val bare = files.map { fileName(it).replace(numbering, "") }.takeIf { names -> names.distinctBy(::key).size == files.size } ?: files.map(::fileName)
    val digits = files.size.toString().length.coerceAtLeast(2)
    return bare.mapIndexed { index, name ->
        val end = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val start = "${(index + 1).toString().padStart(digits, '0')} - ${shorten(name.removeSuffix(end), 200)}"
        firstFree(join(folder, start), end, ::free)
    } to true
}

private fun firstFree(start: String, end: String, free: (String) -> Boolean): String =
    generateSequence(1) { it + 1 }.map { if (it == 1) "$start$end" else "$start ($it)$end" }.first(free)

private const val SMALL = 50_000_000L

/** Covers, booklets and so on, from folders that hold nothing but this book. */
private fun companions(folder: String, files: List<String>, loose: List<Entry>, audioIn: Map<String, List<String>>, taken: MutableSet<String>): List<Pair<String, String>> {
    val own = files.toSet()
    val whole = files.mapNotNullTo(LinkedHashSet(), ::bookFolder).filter { source -> key(source) != key(folder) && audioIn.getValue(source).all { it in own } }
    if (whole.isEmpty()) return emptyList()
    return loose.mapNotNull { file ->
        val source = whole.firstOrNull { file.path.startsWith("$it/") }
        if (source == null || key(file.path).startsWith(key(folder) + "/")) return@mapNotNull null
        // "CD1" disappears, but a folder with scans stays a folder.
        val inside = parentOf(file.path.removePrefix("$source/")).split('/').filter { it.isNotEmpty() && partNumber(it, fileName(source)) == null }
        val name = file.path.substringAfterLast('/')
        val end = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val to = firstFree(join((listOf(folder) + inside).joinToString("/"), name.removeSuffix(end)), end) { key(it) !in taken }
        taken += key(to)
        file.path to to
    }
}

/** "A" and "A/B" for "A/B/1.mp3". */
private fun foldersAround(path: String) = generateSequence(parentOf(path)) { parentOf(it) }.takeWhile { it.isNotEmpty() }
