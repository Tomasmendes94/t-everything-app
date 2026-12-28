package io.github.tomasmendes94.everything.feature.passwords.domain

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.feature.passwords.backup.WrongPasswordException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class BackupTest {
    private val logins = listOf(Login(title = "Library", username = "ana", password = "Kite"))
    private val old = byteArrayOf(1, 2, 3)

    /** Null: the file is gone. */
    private open class Fake(var file: ByteArray?) : Place {
        override fun read() = file
        override fun isEmpty() = file?.isEmpty() == true
        override fun open(): OutputStream {
            file = ByteArray(0)
            return object : ByteArrayOutputStream() {
                override fun close() {
                    file = toByteArray()
                }
            }
        }

        override fun delete() {
            file = null
        }
    }

    @Test
    fun `writes a file that opens again`() {
        val place = Fake(old)
        assertEquals(BackupResult.WRITTEN, writeBackup(place, logins, "test password"))
        assertEquals(logins, readKeePass(place.file!!, "test password").logins)
    }

    @Test
    fun `a locked or empty vault makes no backup, and leaves a file that was there alone`() {
        for ((what, password, why) in listOf(
            Triple(null, "test password", BackupResult.LOCKED), Triple(logins, null, BackupResult.LOCKED), Triple(emptyList(), "test password", BackupResult.NO_LOGINS),
        )) {
            val place = Fake(old)
            assertEquals(why, writeBackup(place, what, password))
            assertArrayEquals(old, place.file)
            val new = Fake(ByteArray(0))
            assertEquals(why, writeBackup(new, what, password))
            assertNull(new.file)
        }
    }

    @Test
    fun `a place that cannot be opened keeps what it has, and half a file goes`() {
        val shut = object : Fake(old) {
            override fun open() = throw IOException()
        }
        assertEquals(BackupResult.FAILED, writeBackup(shut, logins, "test password"))
        assertArrayEquals(old, shut.file)
        val full = object : Fake(old) {
            override fun open(): OutputStream {
                file = ByteArray(0)
                return object : OutputStream() {
                    override fun write(b: Int) = throw IOException()
                }
            }
        }
        assertEquals(BackupResult.FAILED, writeBackup(full, logins, "test password"))
        assertNull(full.file)
    }

    @Test
    fun `nothing is overwritten when the backup cannot be made`() {
        val noMemory = object : AbstractList<Login>() {
            override val size = 1
            override fun get(index: Int): Login = throw OutOfMemoryError()
        }
        val place = Fake(old)
        assertEquals(BackupResult.FAILED, writeBackup(place, noMemory, "test password"))
        assertArrayEquals(old, place.file)
    }

    @Test
    fun `a password with an accent opens however it was typed`() {
        val place = Fake(ByteArray(0))
        writeBackup(place, logins, "cora\u00e7\u00e3o azul")
        assertEquals(logins, readKeePass(place.file!!, "corac\u0327a\u0303o azul").logins)
        assertThrows(WrongPasswordException::class.java) { readKeePass(place.file!!, "corac\u0327ao azul") }
    }
}
