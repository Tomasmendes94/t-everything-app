package io.github.tomasmendes94.everything.feature.audiobooks.player

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** The progress of every book, one small file each in [folder]. A book that is not in the library now keeps its file. */
class ProgressStore(private val folder: File) {
    /** By book ID. A file that cannot be read is left out, so that it does not take the other books with it. */
    fun read(): Map<String, BookProgress> = folder.listFiles { file -> file.extension == "json" }.orEmpty()
        .mapNotNull { file -> runCatching { JSONObject(file.readText()).let { it.getString("id") to it.toProgress().closed() } }.getOrNull() }
        .toMap()

    fun isEmpty(): Boolean = folder.list().isNullOrEmpty()

    /** Goes to another file first, so that there is always a whole one, also when T is killed halfway. */
    fun write(id: String, progress: BookProgress) {
        folder.mkdirs()
        val name = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val new = File(folder, "$name.new")
        FileOutputStream(new).use {
            it.write(progress.toJson().put("id", id).toString().toByteArray())
            it.fd.sync()
        }
        Files.move(new.toPath(), File(folder, "$name.json").toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
}

private fun BookProgress.toJson() = JSONObject()
    .put("position", positionMs).put("speed", speed.toDouble()).put("playedAt", playedAt).put("finished", finished)
    .put("heard", JSONArray(heard.map { JSONArray(listOf(it.from, it.to)) }))
    .put("stretches", JSONArray(stretches.map { it.toJson() }))
    .putOpt("running", running?.toJson())
    .putOpt("jump", jump?.let { JSONArray(listOf(it.origin, it.landed, it.at, it.listenedMs)) })

private fun Stretch.toJson() = JSONArray(listOf(at, from, to))

private fun JSONObject.toProgress() = BookProgress(
    positionMs = getLong("position"), speed = getDouble("speed").toFloat(), playedAt = getLong("playedAt"), finished = getBoolean("finished"),
    heard = getJSONArray("heard").arrays().map { Span(it.getLong(0), it.getLong(1)) },
    stretches = getJSONArray("stretches").arrays().map { it.toStretch() },
    running = optJSONArray("running")?.toStretch(),
    jump = optJSONArray("jump")?.let { Jump(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3)) },
)

private fun JSONArray.arrays() = List(length()) { getJSONArray(it) }

private fun JSONArray.toStretch() = Stretch(getLong(0), getLong(1), getLong(2))
