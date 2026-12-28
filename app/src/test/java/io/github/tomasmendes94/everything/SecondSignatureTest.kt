package io.github.tomasmendes94.everything

import io.github.tomasmendes94.everything.update.fetchRelease
import io.github.tomasmendes94.everything.update.readSmall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class SecondSignatureTest {
    private fun newKey(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private val owner = newKey()
    private val spare = newKey()
    private val line = { key: KeyPair -> Base64.getEncoder().encodeToString(key.public.encoded) }
    private val json = """{"versionCode":2100,"versionName":"0.21","sha256":"abc123"}""".toByteArray()

    private fun sign(key: KeyPair, data: ByteArray = json): ByteArray = Signature.getInstance("SHA256withECDSA").run {
        initSign(key.private)
        update(data)
        // With the line break that a file ends with.
        (Base64.getEncoder().encodeToString(sign()) + "\n").toByteArray()
    }

    /** What the server has: version.json, and its signature unless [signature] is null. */
    private fun read(keys: String, signature: ByteArray?, file: ByteArray = json) = fetchRelease("u/version.json", keys) { url ->
        if (url.endsWith(".sig")) signature ?: throw FileNotFoundException("404") else file
    }

    private fun refused(message: String, signature: ByteArray?, file: ByteArray = json) {
        val e = assertThrows(IOException::class.java) { read(line(owner), signature, file) }
        assertEquals(message, e.message)
    }

    private val wrong = "The second signature of this update is wrong, so T will not install it"

    @Test
    fun `takes a signed file`() {
        assertEquals("0.21", read(line(owner), sign(owner)).versionName)
    }

    @Test
    fun `refuses a release without a signature`() {
        refused("This update has no second signature, so T will not install it", null)
    }

    @Test
    fun `refuses a damaged signature`() {
        refused(wrong, "not a signature".toByteArray())
        refused(wrong, ByteArray(0))
        refused(wrong, sign(owner).copyOf(40))
    }

    @Test
    fun `refuses another key`() {
        refused(wrong, sign(newKey()))
    }

    @Test
    fun `refuses a file changed by one byte, before reading it`() {
        refused(wrong, sign(owner), json.clone().also { it[it.size - 3] = 'd'.code.toByte() })
        refused(wrong, sign(owner), "not even JSON".toByteArray())
    }

    @Test
    fun `takes the spare key too`() {
        assertEquals("0.21", read("${line(owner)},${line(spare)}", sign(spare)).versionName)
    }

    @Test
    fun `without a key file it does not ask for a signature`() {
        val asked = mutableListOf<String>()
        val release = fetchRelease("u/version.json", "") { asked += it; json }
        assertEquals("0.21", release.versionName)
        assertEquals(listOf("u/version.json"), asked)
    }

    @Test
    fun `reads a small file and refuses a huge one`() {
        assertEquals(3, readSmall(ByteArray(3).inputStream()).size)
        assertThrows(IOException::class.java) { readSmall(ByteArray(1_000_000).inputStream()) }
    }
}
