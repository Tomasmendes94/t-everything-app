package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Either the old or the new text is there afterwards, never half of it. */
internal fun writeSafely(file: File, text: String) {
    file.parentFile?.mkdirs()
    val next = File(file.path + ".new")
    FileOutputStream(next).use {
        it.write(text.toByteArray())
        it.fd.sync()
    }
    Files.move(next.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
}

internal fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

internal fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

private fun <T> array(items: List<T>, json: (T) -> JSONObject) = JSONArray(items.map(json))

internal fun Named.toJson(): JSONObject = JSONObject().put("title", title).put("author", author)

internal fun named(json: JSONObject) = Named(json.getString("title"), json.text("author"))

internal fun KnownBook.toJson(): JSONObject = JSONObject().put("id", id).put("named", named?.toJson())
    .put("files", array(files) { JSONObject().put("path", it.path).put("size", it.size) })

internal fun knownBook(json: JSONObject) = KnownBook(
    json.getString("id"), json.getJSONArray("files").objects().map { KnownFile(it.getString("path"), it.getLong("size")) }, json.optJSONObject("named")?.let(::named),
)

private fun Chapter.toJson() = JSONObject().put("title", title).put("start", startMs)

private fun chapters(json: JSONObject) = json.getJSONArray("chapters").objects().map { Chapter(it.getString("title"), it.getLong("start")) }

private fun Audiobook.toJson() = JSONObject().put("id", id).put("title", title).put("author", author).put("cover", cover)
    .put("files", array(files) { JSONObject().put("path", it.path).put("uri", it.uri).put("size", it.size).put("ms", it.durationMs).put("title", it.title) })
    .put("chapters", array(chapters) { it.toJson() })

private fun audiobook(json: JSONObject) = Audiobook(
    json.getString("id"), json.getString("title"), json.text("author"),
    json.getJSONArray("files").objects().map { AudioFile(it.getString("path"), it.getString("uri"), it.getLong("size"), it.getLong("ms"), it.text("title")) },
    chapters(json), json.text("cover"),
)

internal fun Index.toJson(): JSONObject = JSONObject().put("folder", folder).put("folderName", folderName).put("settled", settled)
    .put("known", array(known) { it.toJson() })
    .put("books", array(books) { it.toJson() })
    .put("joined", array(joined) { join -> JSONObject().put("into", join.into).put("parts", array(join.parts) { JSONObject().put("id", it.first).put("start", it.second) }) })

internal fun index(json: JSONObject) = Index(
    json.getString("folder"), json.getString("folderName"), json.getJSONArray("known").objects().map(::knownBook), json.getJSONArray("books").objects().map(::audiobook),
    json.getJSONArray("joined").objects().map { join -> Joined(join.getString("into"), join.getJSONArray("parts").objects().map { it.getString("id") to it.getLong("start") }) },
    json.text("settled"),
)

internal fun FileInfo.toJson(): JSONObject = JSONObject().put("ms", durationMs).put("title", title).put("album", album).put("artist", artist)
    .put("albumArtist", albumArtist).put("track", track).put("disc", disc).put("picture", picture).put("chapters", array(chapters) { it.toJson() })

internal fun fileInfo(json: JSONObject) = FileInfo(
    json.getLong("ms"), json.text("title"), json.text("album"), json.text("artist"), json.text("albumArtist"), json.text("track"), json.text("disc"),
    chapters(json), json.getBoolean("picture"),
)
