package io.github.tomasmendes94.everything.feature.passwords.passkeys

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.feature.passwords.autofill.AppAsker
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The answers are checked here as a site does it, by the steps of WebAuthn, and with nothing of the code that made them. scripts/passkey-test.sh does it with a known library. */
class WebAuthnTest {
    private val browser = Verdict.Good("example.com", "https://login.example.com", null)
    private val app = AppAsker("Quay", AppSignature("com.example.quay", "ab".repeat(32)), setOf("ab".repeat(32)))
    private val native = Verdict.Good("example.com", "android:apk-key-hash:" + bytes(32, 0xAB).text(), app)
    private val user = bytes(16, 7)

    private fun bytes(size: Int, value: Int) = ByteArray(size) { value.toByte() }
    private fun ByteArray.text() = Base64.getUrlEncoder().withoutPadding().encodeToString(this)
    private fun String.bytes(): ByteArray = Base64.getUrlDecoder().decode(this)
    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun create(kinds: String = """[{"type":"public-key","alg":-8},{"type":"public-key","alg":-7}]""", more: String = "") =
        CreateOptions.read("""{"rp":{"id":"example.com","name":"Example"},"user":{"id":"${user.text()}","name":"ana@example.com","displayName":"Ana"},"challenge":"Y2hhbGxlbmdlLTE","pubKeyCredParams":$kinds$more}""")

    private fun get(allow: String = "") = GetOptions.read("""{"rpId":"example.com","challenge":"Y2hhbGxlbmdlLTI"$allow}""")!!

    /** The other half of [cbor], written by RFC 8949 and only as far as needed. Everything has to be read to the end. */
    private class Cbor(private val all: ByteArray) {
        var at = 0

        private fun number(bytes: Int) = (1..bytes).fold(0L) { sum, _ -> sum * 256 + (all[at++].toLong() and 0xFF) }

        fun read(): Any {
            val first = all[at++].toInt() and 0xFF
            val value = when (val small = first and 31) {
                in 0..23 -> small.toLong()
                24 -> number(1)
                25 -> number(2)
                26 -> number(4)
                else -> error("Not expected")
            }
            return when (first shr 5) {
                0 -> value
                1 -> -1 - value
                2 -> all.copyOfRange(at, at + value.toInt()).also { at += value.toInt() }
                3 -> String(all, at, value.toInt()).also { at += value.toInt() }
                5 -> (1..value).associate { read() to read() }
                else -> error("Not expected")
            }
        }

        fun readAll() = read().also { assertEquals(all.size, at) }
    }

    private class Registered(val id: ByteArray, val key: PublicKey)

    private fun checkedRegistration(answer: String, good: Verdict.Good, hash: ByteArray?): Registered {
        val json = JSONObject(answer)
        assertEquals("public-key", json.getString("type"))
        assertEquals(json.getString("id"), json.getString("rawId"))
        val response = json.getJSONObject("response")
        if (hash == null) checkClientData(response, "webauthn.create", "Y2hhbGxlbmdlLTE", good.origin)
        val attestation = Cbor(response.getString("attestationObject").bytes()).readAll() as Map<*, *>
        assertEquals(setOf("fmt", "attStmt", "authData"), attestation.keys)
        assertEquals("none", attestation["fmt"])
        assertEquals(emptyMap<Any, Any>(), attestation["attStmt"])
        val data = attestation["authData"] as ByteArray
        assertArrayEquals(response.getString("authenticatorData").bytes(), data)
        assertArrayEquals(sha256("example.com".toByteArray()), data.copyOfRange(0, 32))
        assertEquals("UP, UV, BE, BS, AT", 0x01 + 0x04 + 0x08 + 0x10 + 0x40, data[32].toInt())
        assertArrayEquals("counter", ByteArray(4), data.copyOfRange(33, 37))
        assertArrayEquals("AAGUID", ByteArray(16), data.copyOfRange(37, 53))
        val length = data[53] * 256 + data[54]
        val id = data.copyOfRange(55, 55 + length)
        assertArrayEquals(json.getString("rawId").bytes(), id)
        val key = Cbor(data.copyOfRange(55 + length, data.size)).readAll() as Map<*, *>
        assertEquals(setOf(1L, 3L, -1L, -2L, -3L), key.keys)
        assertEquals(listOf(2L, -7L, 1L), listOf(key[1L], key[3L], key[-1L]))
        val (x, y) = listOf(key[-2L] as ByteArray, key[-3L] as ByteArray).onEach { assertEquals(32, it.size) }.map { BigInteger(1, it) }
        val curve = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
        val public = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), curve))
        assertArrayEquals(public.encoded, response.getString("publicKey").bytes())
        return Registered(id, public)
    }

    private fun checkClientData(response: JSONObject, type: String, challenge: String, origin: String): ByteArray {
        val bytes = response.getString("clientDataJSON").bytes()
        assertEquals("""{"type":"$type","challenge":"$challenge","origin":"$origin","crossOrigin":false}""", String(bytes))
        return sha256(bytes)
    }

    private fun checkSignIn(answer: String, registered: Registered, good: Verdict.Good, hash: ByteArray?): Boolean {
        val json = JSONObject(answer)
        assertArrayEquals(registered.id, json.getString("rawId").bytes())
        val response = json.getJSONObject("response")
        assertArrayEquals(user, response.getString("userHandle").bytes())
        val client = hash ?: checkClientData(response, "webauthn.get", "Y2hhbGxlbmdlLTI", good.origin)
        val data = response.getString("authenticatorData").bytes()
        assertEquals(37, data.size)
        assertArrayEquals(sha256("example.com".toByteArray()), data.copyOfRange(0, 32))
        assertEquals("UP, UV, BE, BS", 0x01 + 0x04 + 0x08 + 0x10, data[32].toInt())
        assertArrayEquals("counter", ByteArray(4), data.copyOfRange(33, 37))
        return Signature.getInstance("SHA256withECDSA").run {
            initVerify(registered.key)
            update(data)
            update(client)
            verify(response.getString("signature").bytes())
        }
    }

    @Test fun `a browser - its own hash is signed`() {
        val (first, second) = bytes(32, 1) to bytes(32, 2)
        // Often enough for a coordinate that starts with a zero.
        repeat(600) {
            val new = create()!!.make("example.com", ClientData.of(ClientData.CREATE, create()!!.challenge, browser, first), 5)
            val registered = checkedRegistration(new.answer, browser, first)
            if (it > 20) return@repeat
            val answer = new.passkey.signIn(ClientData.of(ClientData.GET, get().challenge, browser, second))
            assertTrue(checkSignIn(answer, registered, browser, second))
            assertFalse("Another hash", checkSignIn(answer, registered, browser, first))
        }
    }

    @Test fun `an app - signed is what T says about it, also when it sends a hash of its own`() {
        listOf(null, sha256("""{"type":"webauthn.get","challenge":"Y2hhbGxlbmdlLTI","origin":"https://example.com"}""".toByteArray())).forEach { hash ->
            val new = create()!!.make("example.com", ClientData.of(ClientData.CREATE, create()!!.challenge, native, hash), 5)
            val registered = checkedRegistration(new.answer, native, null)
            assertTrue(checkSignIn(new.passkey.signIn(ClientData.of(ClientData.GET, get().challenge, native, hash)), registered, native, null))
        }
    }

    @Test fun `what goes into the vault`() {
        val passkey = create()!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5).passkey
        assertEquals(listOf("example.com", user.text(), "ana@example.com", "Ana", 5L), listOf(passkey.rpId, passkey.userHandle, passkey.userName, passkey.userDisplayName, passkey.createdAt))
        assertEquals(32, passkey.credentialId.bytes().size)
        assertNotEquals(passkey.credentialId, create()!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5).passkey.credentialId)
    }

    @Test fun `only ES256`() {
        assertTrue(create()!!.es256)
        assertTrue("None named: the usual ones", create("[]")!!.es256)
        assertFalse(create("""[{"type":"public-key","alg":-257},{"type":"public-key","alg":-8}]""")!!.es256)
        assertFalse(create("""[{"type":"something","alg":-7}]""")!!.es256)
    }

    @Test fun `passkeys that the site knows already`() {
        val passkey = create()!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5).passkey
        fun list(id: String) = create(more = ""","excludeCredentials":[{"type":"public-key","id":"$id"}]""")!!
        assertTrue(list(passkey.credentialId).excludes(passkey))
        assertTrue(list(passkey.credentialId + "=").excludes(passkey))
        assertTrue(list(passkey.credentialId).excludes(passkey.copy(credentialId = passkey.credentialId + "=")))
        assertFalse(list(bytes(32, 9).text()).excludes(passkey))
        assertFalse(create()!!.excludes(passkey))
    }

    @Test fun `with and without a list of passkeys that may be used`() {
        val passkey = create()!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5).passkey
        fun list(items: String) = get(""","allowCredentials":[$items]""")
        assertTrue(get().allows(passkey))
        assertTrue(list("").allows(passkey))
        assertTrue(list("""{"type":"public-key","id":"AAAA"},{"type":"public-key","id":"${passkey.credentialId}"}""").allows(passkey))
        assertFalse(list("""{"type":"public-key","id":"AAAA"}""").allows(passkey))
        assertFalse("A list of something else is not an empty list", list("""{"type":"other","id":"${passkey.credentialId}"}""").allows(passkey))
    }

    @Test fun `whether it can be found without its ID is only told on request`() {
        fun extensions(more: String) = JSONObject(create(more = more)!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5).answer).getJSONObject("clientExtensionResults").toString()
        assertEquals("""{"credProps":{"rk":true}}""", extensions(""","extensions":{"credProps":true}"""))
        assertEquals("{}", extensions(""))
    }

    @Test fun `what is not a request`() {
        assertNotNull(create())
        listOf("", "[]", "{}", """{"challenge":"","user":{"id":"AA"}}""", """{"challenge":"AA"}""", """{"challenge":"*","user":{"id":"AA"}}""", """{"challenge":"AA","user":{"id":""}}""",
            """{"challenge":"AA","user":{"id":"${bytes(65, 1).text()}"}}""").forEach { assertNull(it, CreateOptions.read(it)) }
        listOf("", "{}", """{"challenge":""}""", """{"challenge":5.5}""").forEach { assertNull(it, GetOptions.read(it)) }
    }

    @Test fun `CBOR - examples from RFC 8949, appendix A`() {
        fun hex(value: Any) = cbor(value).joinToString("") { "%02x".format(it) }
        mapOf(0 to "00", 23 to "17", 24 to "1818", 100 to "1864", 1000 to "1903e8", 1000000 to "1a000f4240", -1 to "20", -10 to "29", -100 to "3863", -1000 to "3903e7", "" to "60", "IETF" to "6449455446")
            .forEach { (value, bytes) -> assertEquals(bytes, hex(value)) }
        assertEquals("4401020304", hex(byteArrayOf(1, 2, 3, 4)))
        assertEquals("a201020304", hex(linkedMapOf(1 to 2, 3 to 4)))
    }

    @Test fun `nothing shows in a log`() {
        val new = create()!!.make("example.com", ClientData.of(ClientData.CREATE, bytes(1, 1), browser, null), 5)
        listOf(new, new.passkey, create()!!, get()).forEach { assertFalse("$it", "example" in "$it".removePrefix(it.javaClass.name) || "ana" in "$it") }
    }
}
