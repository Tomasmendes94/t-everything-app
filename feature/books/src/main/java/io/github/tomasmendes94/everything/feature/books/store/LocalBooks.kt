package io.github.tomasmendes94.everything.feature.books.store

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** The books on this device: <id>.epub or <id>.pdf, <id>.jpg for the cover, and <id>.unsent until the cloud has the file. */
internal class LocalBooks(private val folder: File) {
    init {
        folder.mkdirs()
    }

    fun path(id: String, format: BookFormat) = File(folder, "$id.${format.name.lowercase()}")

    fun coverPath(id: String) = File(folder, "$id.jpg")

    fun file(id: String): File? = BookFormat.entries.map { path(id, it) }.firstOrNull(File::exists)

    fun cover(id: String): File? = coverPath(id).takeIf(File::exists)

    fun isUnsent(id: String) = marker(id).exists()

    fun setUnsent(id: String, unsent: Boolean) {
        if (unsent) marker(id).createNewFile() else marker(id).delete()
    }

    /** Moves [file] in. It counts as unsent before it is there, so that it is never taken for a copy of what the cloud has. */
    fun put(id: String, format: BookFormat, file: File) {
        setUnsent(id, true)
        Files.move(file.toPath(), path(id, format).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun deleteFile(id: String) {
        BookFormat.entries.forEach { path(id, it).delete() }
    }

    fun deleteAll(id: String) {
        folder.listFiles { file -> file.name.startsWith("$id.") }?.forEach(File::delete)
    }

    private fun marker(id: String) = File(folder, "$id.unsent")
}

/** Returns the SHA-256 of what was copied. */
internal fun copyAndHash(from: InputStream, to: OutputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = from.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
        to.write(buffer, 0, count)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
