package io.github.tomasmendes94.everything.feature.passwords.domain

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.feature.passwords.backup.KeePassFile
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

/** The file that you chose for a backup. It can be one that was there already. */
internal interface Place {
    /** Null when it cannot be read. */
    fun read(): ByteArray?

    /** Nothing is in it, for sure. */
    fun isEmpty(): Boolean

    /** From here on what was in it is gone. */
    fun open(): OutputStream
    fun delete()
}

internal enum class BackupResult { WRITTEN, LOCKED, NO_LOGINS, FAILED }

/**
 * Writes all [logins] and reads them back. Null for [logins] or [password]: the vault was locked while you chose the place. What was in the [place]
 * before stays there, unless there is a good backup to put in its place.
 */
internal fun writeBackup(place: Place, logins: List<Login>?, password: String?): BackupResult {
    var touched = false
    fun giveUp(why: BackupResult): BackupResult {
        // Android makes the file before T gets to write to it.
        try {
            if (touched || place.isEmpty()) place.delete()
        } catch (_: Exception) { // each app with files fails in its own way
        }
        return why
    }
    if (logins == null || password == null) return giveUp(BackupResult.LOCKED)
    if (logins.isEmpty()) return giveUp(BackupResult.NO_LOGINS)
    val good = try {
        val secret = usual(password).toCharArray()
        val file = ByteArrayOutputStream().also { KeePassFile.write(logins, secret, it) }.toByteArray()
        // Before anything is overwritten.
        if (!KeePassFile.verify(file.inputStream(), secret, logins)) throw IOException()
        place.open().use {
            touched = true
            it.write(file)
        }
        place.read().contentEquals(file)
    } catch (_: Exception) { // as above, and the library has its own errors
        false
    } catch (_: OutOfMemoryError) {
        false
    }
    return if (good) BackupResult.WRITTEN else giveUp(BackupResult.FAILED)
}
