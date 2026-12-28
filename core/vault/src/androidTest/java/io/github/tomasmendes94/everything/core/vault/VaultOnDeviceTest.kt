package io.github.tomasmendes94.everything.core.vault

import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tomasmendes94.everything.core.data.Cloud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/**
 * The real keystore and the real Firestore library, against the Firebase emulators on the PC (`npm run emulators` in firebase/). Two vaults play
 * two devices. `./gradlew :core:vault:connectedDebugAndroidTest`; the times are in the log under "VaultTest".
 */
@RunWith(AndroidJUnit4::class)
class VaultOnDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val finger = KeystoreFingerprintKey("vault-test")
    private val password = "correct horse battery"

    private companion object {
        /** One per process, as in T. */
        var made: Cloud? = null
    }

    private val cloud get() = made ?: Cloud(context).also { made = it }

    @Before
    fun clean() {
        File(context.noBackupFilesDir, "test").deleteRecursively()
        finger.delete()
    }

    @After
    fun stop() = scope.cancel()

    private fun vault(name: String) = Vault(
        VaultFile(File(context.noBackupFilesDir, "test/$name.json")), FirestoreVaultCloud(cloud), finger, name, scope, Dispatchers.IO,
        System::currentTimeMillis, android.os.SystemClock::elapsedRealtime,
    )

    /** What somebody who owns the server does. */
    private fun server(method: String, path: String, body: String? = null) {
        val connection = URL("http://10.0.2.2:8080/$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("Authorization", "Bearer owner")
        connection.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        assertEquals(200, connection.responseCode)
    }

    private fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).let {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { out -> out.readBytes().decodeToString() }
    }

    private suspend fun Vault.until(what: Vault.() -> Boolean) {
        withTimeoutOrNull(30.seconds) {
            while (!what()) delay(50)
            true
        } ?: throw AssertionError("Still ${state.value} with ${logins.value.size} logins, ${warnings.value}")
    }

    private fun time(what: String, block: () -> Unit) = Log.i("VaultTest", "$what: ${measureTime(block)}").let { }

    private val Vault.passwords get() = logins.value.map { it.versions.map { version -> version.login?.password } }.toSet()

    private fun inCloud() = runBlocking {
        checkNotNull(cloud.module("passwords").answers("versions").first { it == null || it.fromServer }).documents - LAST
    }

    @Test
    fun howLongArgon2idTakes() {
        val salt = randomBytes(16)
        repeat(3) { time("Argon2id") { argon2id("correct horse".toByteArray(), salt, Wrap.MEMORY_KB.toInt(), Wrap.PASSES.toInt(), 1) } }
    }

    @Test
    fun theFingerprintKeyNeedsAFinger() {
        val cipher = finger.toEncrypt()
        assumeTrue("No fingerprint is set up on this device", cipher != null)
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey("vault-test", null) as SecretKey
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java) as KeyInfo
        assertTrue(info.isUserAuthenticationRequired)
        assertEquals(0, info.userAuthenticationValidityDurationSeconds)
        assertEquals(KeyProperties.AUTH_BIOMETRIC_STRONG, info.userAuthenticationType)
        assertTrue(info.isInvalidatedByBiometricEnrollment)
        assertNull(key.encoded)
        assertTrue(runCatching { cipher!!.doFinal(ByteArray(32)) }.isFailure)
    }

    @Test
    fun twoDevicesAndAServerThatMisbehaves() = runBlocking {
        server("DELETE", "emulator/v1/projects/demo-t/databases/(default)/documents")
        cloud.account.signOut()
        val phone = vault("phone")
        phone.state.first { it == VaultState.SignedOut }
        cloud.account.signIn(context)
        withTimeout(30.seconds) { phone.state.first { it == VaultState.None } }
        val code = RecoveryCode.random()
        assertEquals(VaultResult.DONE, phone.create(password, code))
        assertEquals(VaultResult.DONE, phone.add(List(700) { Login(title = "Login $it", password = "p$it", note = "x".repeat(if (it % 3 == 0) 900 else 0)) }))

        val tablet = vault("tablet")
        withTimeout(60.seconds) { tablet.state.first { it is VaultState.Locked } }
        assertEquals(VaultResult.WRONG_SECRET, tablet.open("something else"))
        time("Opening") { runBlocking { assertEquals(VaultResult.DONE, tablet.open(password)) } }
        tablet.until { logins.value.size == 700 }

        val one = tablet.logins.value.single { it.versions.single().login?.title == "Login 1" }
        assertEquals(VaultResult.DONE, tablet.save(one, one.versions.single().login!!.copy(password = "new")))
        phone.until { listOf("new") in passwords }
        repeat(3) { time("Asking the server") { runBlocking { assertTrue(phone.syncNow(5.seconds)) } } }

        // It loses a version.
        phone.until { state.value == VaultState.Open(checked = true, needsPassword = false, unreadable = 0) }
        phone.until { inCloud().size == 700 }
        val lost = inCloud().keys.first()
        delay(2000)
        server("DELETE", "v1/projects/demo-t/databases/(default)/documents/modules/passwords/versions/$lost")
        phone.until { Warning.CLOUD_WENT_BACK in warnings.value }
        phone.until { lost in inCloud() }

        // Without a connection nothing half happens, and T is not stuck.
        shell("cmd connectivity airplane-mode enable")
        delay(1000)
        try {
            time("Changing the password offline") { runBlocking { assertEquals(VaultResult.NO_CONNECTION, phone.changePassword(password, "another password")) } }
            time("Asking the server offline") { runBlocking { assertEquals(false, phone.syncNow(2.seconds)) } }
            phone.used()
            assertEquals(VaultResult.DONE, phone.save(null, Login(title = "Offline", password = "offline")))
        } finally {
            shell("cmd connectivity airplane-mode disable")
        }
        withTimeout(90.seconds) { while (!tablet.syncNow(5.seconds)) delay(500) }
        tablet.until { listOf("offline") in passwords }

        // A lost device. This one has just signed in again.
        cloud.account.signIn(context)
        val sheet = RecoveryCode.random()
        time("Taking out the others") { runBlocking { assertEquals(VaultResult.DONE, phone.takeOutOthers(password, sheet)) } }
        tablet.until { Warning.NEWER_KEYS in warnings.value }
        tablet.lock()
        assertEquals(VaultResult.DONE, tablet.open(password))
        for (device in listOf(phone, tablet)) {
            device.until { state.value == VaultState.Open(checked = true, needsPassword = false, unreadable = 0) }
            assertEquals(701, device.logins.value.size)
        }
        phone.until { inCloud().let { all -> all.size == 701 && all.values.all { it["keyId"] == 2L } } }

        // The rules refuse this device: as if another one had taken it out.
        val database = "projects/demo-t/databases/(default)"
        server(
            "POST", "v1/$database/documents:commit",
            """{"writes": [{"updateMask": {"fieldPaths": ["signInsAfter"]},
                "update": {"name": "$database/documents/modules/passwords", "fields": {"signInsAfter": {"integerValue": "99999999999"}}}}]}""",
        )
        withTimeout(90.seconds) { phone.state.first { it == VaultState.Locked(fingerprint = false) } }
        phone.until { cloud.account.email.value == null }
        assertEquals(VaultResult.DONE, phone.open(sheet))
        assertEquals(701, phone.logins.value.size)
        assertNotNull(phone.logins.value.first().versions.single().login)
    }
}
