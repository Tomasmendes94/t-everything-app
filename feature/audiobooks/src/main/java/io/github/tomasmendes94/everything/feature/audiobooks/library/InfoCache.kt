package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** What was read from each file, so that looking again is quick. Losing it only costs time. */
internal class InfoCache(private val file: File) {
    private class Read(val size: Long, val modified: Long, val info: FileInfo)

    private val read: MutableMap<String, Read> = try {
        val json = JSONObject(file.readText())
        json.keys().asSequence().associateWithTo(mutableMapOf()) { path ->
            json.getJSONObject(path).let { Read(it.getLong("size"), it.getLong("modified"), fileInfo(it)) }
        }
    } catch (_: IOException) {
        mutableMapOf()
    } catch (_: JSONException) {
        mutableMapOf()
    }
    private var changed = false

    /** [before] is where the file was, when T moved it. */
    @Synchronized
    fun get(file: Entry, before: String? = null): FileInfo? =
        listOfNotNull(file.path, before).firstNotNullOfOrNull { path -> read[path]?.takeIf { it.size == file.size && it.modified == file.modified } }?.info

    @Synchronized
    fun put(file: Entry, info: FileInfo) {
        read[file.path] = Read(file.size, file.modified, info)
        changed = true
    }

    @Synchronized
    fun keepOnly(paths: Set<String>) {
        if (read.keys.retainAll(paths)) changed = true
    }

    @Synchronized
    fun save() {
        if (!changed) return
        val json = JSONObject()
        read.forEach { (path, read) -> json.put(path, read.info.toJson().put("size", read.size).put("modified", read.modified)) }
        writeSafely(file, json.toString())
        changed = false
    }
}
