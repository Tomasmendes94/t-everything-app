package io.github.tomasmendes94.everything.core.vault

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.util.Bytes
import com.google.crypto.tink.util.SecretBytes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException

private const val PASSWORD = "correct horse battery"

@OptIn(ExperimentalCoroutinesApi::class)
class ToPcTest {
    @get:Rule val folder = TemporaryFolder()

    /** Made by the page's own code; see `made` in the file. The key pair is the published one of RFC 9180, A.3.1. */
    private val vector = JSONObject(File("../../backend/share/vector.json").readText())
    private val text = vector.getString("code")
    private val code = checkNotNull(PcCode.read(text))
    private val login = vector.getJSONObject("login").texts()

    private fun JSONObject.texts() = keys().asSequence().associateWith { get(it).toString() }

    /** What the page does. Null when it does not open. */
    private fun openOnPage(sealed: String, id: String = code.id): Map<String, String>? {
        HybridConfig.register()
        val public = HpkePublicKey.create(PcCode.PARAMETERS, Bytes.copyFrom(text.substringAfterLast('.').unbase64()), null)
        val private = HpkePrivateKey.create(public, SecretBytes.copyFrom(vector.getString("privateKey").unbase64(), InsecureSecretKeyAccess.get()))
        val keys = KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(private).withRandomId().makePrimary()).build()
        return try {
            JSONObject(keys.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java).decrypt(sealed.unbase64(), PcCode.info(id)).decodeToString()).texts()
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    @Test
    fun whatThePagesOwnLibraryEncryptsOpensHere() {
        val sealed = vector.getString("sealedByPage")
        assertEquals(login, openOnPage(sealed))
        assertNull(openOnPage(sealed, id = code.id.reversed()))
    }

    @Test
    fun whatTEncryptsIsForOneCodeOnly() {
        val plain = checkNotNull(padded(login.getValue("title"), login.getValue("username"), login.getValue("password")))
        val sealed = code.encrypt(plain)
        assertEquals(login, openOnPage(sealed))
        assertNull(openOnPage(sealed, id = code.id.reversed()))
        assertNotEquals(sealed, code.encrypt(plain))
        // How the vector for the page was made.
        if (System.getenv("T_NEW_VECTOR") != null) println("sealedByT: $sealed")
    }

    @Test
    fun theLengthTellsNothing() {
        assertEquals(padded("", "", "")?.size, padded("Bänk", "ana@example.com", "\"\\é".repeat(40))?.size)
        assertNull(padded("Bank", "ana@example.com", "x".repeat(2048)))
        assertNotNull(padded("x".repeat(5000), "ana@example.com", "short"))
    }

    @Test
    fun aRefusalLooksLikeALoginFromOutside() = runTest {
        val (vault, saved) = with(harbour)
        val no = code.refusal().text
        assertEquals((vault.sealForPc(saved, "Harbour", code, PASSWORD) as ForPc.Sealed).text.length, no.length)
        assertEquals(mapOf("refused" to "true"), openOnPage(no))
    }

    @Test
    fun onlyACodeOfThePageIsRead() {
        val (id, key) = text.split(".").drop(1)
        assertEquals("PcCode", "$code")
        listOf(
            "", "https://example.com", "T2.$id.$key", "t1.$id.$key", "T1.$id", "T1.$id.$key.", " $text", "$text\n", "T1.$key.$id",
            "T1.${id.dropLast(1)}.$key", "T1.$id.${key.dropLast(1)}", "T1.$id=.$key", "T1.+${id.drop(1)}.$key",
            // The same bytes, written in another way.
            "T1.${id.dropLast(1)}${id.last() + 1}.$key",
            // Not a point on the curve.
            "T1.$id.${key.take(20)}${if (key[20] == 'A') 'B' else 'A'}${key.drop(21)}",
        ).forEach { assertNull(it, PcCode.read(it)) }
    }

    // Out of the vault

    private fun TestScope.vault(link: FakeServer.Link = FakeServer().link(), device: String = "phone"): Vault =
        Vault(
            VaultFile(File(folder.root, "$device.json")), link, FakeFingerprint(), device, backgroundScope, StandardTestDispatcher(testScheduler),
            { 1_000_000 }, { testScheduler.currentTime },
        ).also { link.look(); runCurrent() }

    private suspend fun TestScope.with(login: Login): Pair<Vault, Saved> {
        val vault = vault()
        assertEquals(VaultResult.DONE, vault.create(PASSWORD, RecoveryCode.random()))
        assertEquals(VaultResult.DONE, vault.save(null, login))
        runCurrent()
        return vault to vault.logins.value.single()
    }

    private val harbour = Login(title = "Harbour", username = "ana@example.com", password = "Kite-1", note = "A secret note", oldPasswords = listOf(OldPassword("Old-1", 1)))

    @Test
    fun aLoginGoesOutAfterTheMasterPasswordOrAFinger() = runTest {
        val (vault, saved) = with(harbour)
        val sent = vault.sealForPc(saved, "Harbour", code, PASSWORD) as ForPc.Sealed
        // Nothing else of it.
        assertEquals(mapOf("title" to "Harbour", "username" to "ana@example.com", "password" to "Kite-1"), openOnPage(sent.text))

        assertEquals(VaultResult.DONE, vault.addFingerprint(checkNotNull(vault.cipherToAddFingerprint())))
        val cipher = checkNotNull(vault.cipherToOpen())
        assertNotNull(openOnPage((vault.sealForPc(saved, "Harbour", code, cipher) as ForPc.Sealed).text))
    }

    @Test
    fun anOpenVaultIsNotEnough() = runTest {
        val (vault, saved) = with(harbour)
        assertTrue(vault.state.value is VaultState.Open)
        assertEquals(ForPc.NotOpen(VaultResult.WRONG_SECRET), vault.sealForPc(saved, "Harbour", code, "not this one either"))
    }

    @Test
    fun aLockedVaultStaysLockedAndSendsNothing() = runTest {
        val (vault, saved) = with(harbour)
        assertEquals(VaultResult.DONE, vault.addFingerprint(checkNotNull(vault.cipherToAddFingerprint())))
        val cipher = checkNotNull(vault.cipherToOpen())
        // The screen goes off right after the tap.
        vault.lock()
        assertEquals(ForPc.NotOpen(VaultResult.LOCKED), vault.sealForPc(saved, "Harbour", code, cipher))
        assertEquals(ForPc.NotOpen(VaultResult.LOCKED), vault.sealForPc(saved, "Harbour", code, PASSWORD))
        assertTrue(vault.state.value is VaultState.Locked)
    }

    @Test
    fun askingAgainChangesNothingInTheOpenVault() = runTest {
        val server = FakeServer()
        val link = server.link()
        val recovery = RecoveryCode.random()
        val vault = vault(link)
        vault.create(PASSWORD, recovery)
        vault.save(null, harbour)
        vault.lock()
        // Opened like this, the owner still has to set a new master password.
        assertEquals(VaultResult.DONE, vault.open(recovery))
        runCurrent()
        val before = vault.state.value
        link.online = false
        assertTrue(vault.sealForPc(vault.logins.value.single(), "Harbour", code, PASSWORD) is ForPc.Sealed)
        assertEquals(before, vault.state.value)
    }

    @Test
    fun neverSendToAPc() = runTest {
        val (vault, saved) = with(harbour.copy(neverToPc = true))
        assertEquals(ForPc.Never, vault.sealForPc(saved, "Harbour", code, PASSWORD))
        // The screen can have an older copy, from before it was marked.
        val before = saved.copy(versions = saved.versions.map { Version(it.content.copy(login = harbour)) })
        assertEquals(ForPc.Never, vault.sealForPc(before, "Harbour", code, PASSWORD))
    }

    @Test
    fun aLoginThatChangedMeanwhileIsNotSent() = runTest {
        val (vault, saved) = with(harbour)
        assertEquals(VaultResult.DONE, vault.save(saved, harbour.copy(password = "Kite-2")))
        assertEquals(ForPc.NotOpen(VaultResult.CHANGED_MEANWHILE), vault.sealForPc(saved, "Harbour", code, PASSWORD))
        val now = vault.logins.value.single()
        assertEquals(VaultResult.DONE, vault.delete(now))
        assertEquals(ForPc.NotOpen(VaultResult.CHANGED_MEANWHILE), vault.sealForPc(now, "Harbour", code, PASSWORD))
    }

    @Test
    fun aLoginWithTwoVersionsIsNotSentWithoutAChoice() = runTest {
        val server = FakeServer()
        val (first, second) = server.link() to server.link()
        val phone = vault(first)
        assertEquals(VaultResult.DONE, phone.create(PASSWORD, RecoveryCode.random()))
        assertEquals(VaultResult.DONE, phone.save(null, harbour))
        runCurrent()
        val tablet = vault(second, "tablet")
        assertEquals(VaultResult.DONE, tablet.open(PASSWORD))
        runCurrent()
        second.online = false
        // One of the two says "never", the other does not.
        assertEquals(VaultResult.DONE, tablet.save(tablet.logins.value.single(), harbour.copy(password = "Kite-3", neverToPc = true)))
        assertEquals(VaultResult.DONE, phone.save(phone.logins.value.single(), harbour.copy(password = "Kite-2")))
        runCurrent()
        val seen = phone.logins.value.single()
        assertTrue(phone.sealForPc(seen, "Harbour", code, PASSWORD) is ForPc.Sealed)
        second.online = true
        runCurrent()
        val both = phone.logins.value.single()
        assertEquals(2, both.versions.size)
        assertEquals(ForPc.Never, phone.sealForPc(both, "Harbour", code, PASSWORD))
        assertEquals(VaultResult.DONE, phone.choose(both, both.versions.single { it.login?.neverToPc == false }))
        assertEquals(ForPc.NotOpen(VaultResult.CHANGED_MEANWHILE), phone.sealForPc(both, "Harbour", code, PASSWORD))
        assertTrue(phone.sealForPc(phone.logins.value.single(), "Harbour", code, PASSWORD) is ForPc.Sealed)
    }

    @Test
    fun twoVersionsThatMayBothGoStillNeedAChoice() = runTest {
        val server = FakeServer()
        val (first, second) = server.link() to server.link()
        val phone = vault(first)
        phone.create(PASSWORD, RecoveryCode.random())
        phone.save(null, harbour)
        runCurrent()
        val tablet = vault(second, "tablet")
        tablet.open(PASSWORD)
        runCurrent()
        second.online = false
        tablet.save(tablet.logins.value.single(), harbour.copy(password = "Kite-3"))
        phone.save(phone.logins.value.single(), harbour.copy(password = "Kite-2"))
        second.online = true
        runCurrent()
        val both = phone.logins.value.single()
        assertEquals(2, both.versions.size)
        assertEquals(ForPc.NotOpen(VaultResult.CHANGED_MEANWHILE), phone.sealForPc(both, "Harbour", code, PASSWORD))
    }

    @Test
    fun aLoginThatIsTooLongIsNotCutOff() = runTest {
        val (vault, saved) = with(harbour.copy(password = "x".repeat(3000)))
        assertEquals(ForPc.TooLong, vault.sealForPc(saved, "Harbour", code, PASSWORD))
    }
}
