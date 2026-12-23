package io.github.tomasmendes94.everything

import io.github.tomasmendes94.everything.update.fetchVerified
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class FetchVerifiedTest {
    @get:Rule
    val folder = TemporaryFolder()

    // SHA-256 of "hello"
    private val hello = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
    private val target get() = File(folder.root, "updates/T.apk")

    @Test
    fun `keeps a download with the right checksum`() {
        fetchVerified(target, hello.uppercase()) { it.writeText("hello") }
        assertEquals("hello", target.readText())
    }

    @Test
    fun `does not download the same file twice`() {
        fetchVerified(target, hello) { it.writeText("hello") }
        fetchVerified(target, hello) { error("downloaded again") }
    }

    @Test
    fun `removes a download with the wrong checksum`() {
        assertThrows(IOException::class.java) { fetchVerified(target, hello) { it.writeText("hacked") } }
        assertFalse(target.exists())
    }

    @Test
    fun `clears older downloads`() {
        val old = File(target.parentFile, "old.apk").apply { parentFile!!.mkdirs(); writeText("old") }
        fetchVerified(target, hello) { it.writeText("hello") }
        assertFalse(old.exists())
    }
}
