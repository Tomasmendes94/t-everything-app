package io.github.tomasmendes94.everything.feature.audiobooks.organise

import io.github.tomasmendes94.everything.feature.audiobooks.library.FileInfo
import io.github.tomasmendes94.everything.feature.audiobooks.library.bookFolder
import io.github.tomasmendes94.everything.feature.audiobooks.library.naturalOrder
import io.github.tomasmendes94.everything.feature.audiobooks.library.objects
import io.github.tomasmendes94.everything.feature.audiobooks.library.text
import org.json.JSONArray
import org.json.JSONObject

/** A book as it should be: [files] are the paths of now, in playing order. */
internal data class Wanted(val author: String?, val title: String, val files: List<String>)

private const val MOST_FILES = 500

/** The function takes 300,000 characters; the names of the fields and what JSON escapes are not counted here. */
private const val MOST_TEXT = 150_000

/**
 * The files in portions for the AI. A folder stays together, unless it is too large by itself, because the files of a book help
 * to recognise each other. Neighbours stay near each other too: the AI then names the same author the same way.
 */
internal fun portions(infos: Map<String, FileInfo>): List<List<String>> {
    val portions = mutableListOf(mutableListOf<String>())
    var text = 0
    infos.keys.sortedWith(naturalOrder).groupBy { bookFolder(it).orEmpty() }.toSortedMap(naturalOrder).values.flatMap { it.chunked(MOST_FILES) }.forEach { folder ->
        val more = folder.sumOf { path -> path.length + infos.getValue(path).run { listOf(title, album, author) }.sumOf { it.orEmpty().length } }
        if (portions.last().isNotEmpty() && (portions.last().size + folder.size > MOST_FILES || text + more > MOST_TEXT)) {
            portions += mutableListOf<String>()
            text = 0
        }
        portions.last() += folder
        text += more
    }
    return portions.filter { it.isNotEmpty() }
}

private val FileInfo.author get() = albumArtist ?: artist

/** What the AI gets about each file: never the audio itself. */
internal fun question(portion: List<String>, infos: Map<String, FileInfo>): JSONObject = JSONObject().put(
    "files",
    JSONArray(
        portion.mapIndexed { id, path ->
            val info = infos.getValue(path)
            JSONObject().put("id", id).put("path", path).put("minutes", (info.durationMs + 30_000) / 60_000)
                .put("title", info.title).put("album", info.album).put("artist", info.author).put("track", info.track)
        },
    ),
)

/** The books in the AI's answer about [portion]. Files that it left out are in none of them. */
internal fun wantedFrom(answer: JSONObject, portion: List<String>): List<Wanted> {
    val left = portion.indices.toMutableSet()
    return answer.getJSONArray("books").objects().mapNotNull { book ->
        val ids = book.getJSONArray("files").let { ids -> List(ids.length()) { ids.getInt(it) } }.filter { left.remove(it) }
        if (ids.isEmpty()) null else Wanted(book.text("author"), book.getString("title"), ids.map { portion[it] })
    }
}
