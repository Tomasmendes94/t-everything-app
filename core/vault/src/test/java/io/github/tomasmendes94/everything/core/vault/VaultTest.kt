package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.vault.VaultResult.CHANGED_MEANWHILE
import io.github.tomasmendes94.everything.core.vault.VaultResult.DONE
import io.github.tomasmendes94.everything.core.vault.VaultResult.LOCKED
import io.github.tomasmendes94.everything.core.vault.VaultResult.NO_CONNECTION
import io.github.tomasmendes94.everything.core.vault.VaultResult.SIGN_IN_FIRST
import io.github.tomasmendes94.everything.core.vault.VaultResult.WRONG_SECRET
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.AccessDeniedException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PASSWORD = "correct horse battery"

@OptIn(ExperimentalCoroutinesApi::class)
class VaultTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private val code = RecoveryCode.random()

    /** On Windows, a virus scanner can hold on to a file for a moment. */
    private class PatientFile(file: File, val writing: () -> Unit) : VaultFile(file) {
        override fun write(own: Own) {
            writing()
            repeat(50) {
                try {
                    return super.write(own)
                } catch (_: AccessDeniedException) {
                    Thread.sleep(20)
                }
            }
            super.write(own)
        }
    }

    /** One device with T on it. */
    private inner class Phone(val test: TestScope, val name: String) {
        /** Called whenever the vault writes its file. */
        var whileWriting = {}

        val link = server.link()
        val finger = FakeFingerprint()
        val file = File(folder.root, "$name.json")
        private var scope = CoroutineScope(Job())
        lateinit var vault: Vault

        /** How long the device slept, with the clock of T standing still. */
        var slept = 0L

        init {
            start()
        }

        /** T is killed and started again. */
        fun start() {
            scope.cancel()
            scope = CoroutineScope(test.backgroundScope.coroutineContext + Job(test.backgroundScope.coroutineContext[Job]))
            val dispatcher = StandardTestDispatcher(test.testScheduler)
            vault = Vault(PatientFile(file) { whileWriting() }, link, finger, name, scope, dispatcher, { 1_000_000 + test.testScheduler.currentTime }, { test.testScheduler.currentTime + slept })
            link.look()
            test.runCurrent()
        }

        val state get() = test.runCurrent().let { vault.state.value }
        val warnings get() = test.runCurrent().let { vault.warnings.value }
        val saved get() = test.runCurrent().let { vault.logins.value }
        val passwords get() = saved.associate { it.id to it.versions.map { version -> version.login?.password } }.values.toSet()
        val only get() = saved.single()

        suspend fun open(password: String = PASSWORD) = assertEquals(DONE, vault.open(password)).also { test.runCurrent() }
        suspend fun add(password: String) = assertEquals(DONE, vault.save(null, Login(title = password, password = password))).also { test.runCurrent() }
        suspend fun change(password: String) =
            assertEquals(DONE, vault.save(only, checkNotNull(only.versions.single().login).copy(password = password))).also { test.runCurrent() }
        suspend fun addFingerprint() = assertEquals(DONE, vault.addFingerprint(checkNotNull(vault.cipherToAddFingerprint())))
    }

    private fun one(vararg passwords: String?) = setOf(passwords.toList())

    private suspend fun TestScope.newVault() = Phone(this, "phone").also {
        assertEquals(VaultState.None, it.state)
        assertEquals(DONE, it.vault.create(PASSWORD, code))
    }

    private suspend fun TestScope.second(name: String = "tablet") = Phone(this, name).also {
        assertEquals(VaultState.Locked(false), it.state)
        it.open()
    }

    /** What somebody who took over the server does, and then everybody hears of it. */
    private fun TestScope.attack(does: FakeServer.() -> Unit) {
        runCurrent()
        server.does()
        server.tell()
        runCurrent()
    }

    // Everyday use

    @Test
    fun aVaultOnTwoDevices() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        assertEquals(one("one"), tablet.passwords)
        tablet.change("two")
        assertEquals(one("two"), phone.passwords)
        assertEquals(listOf("one"), phone.only.versions.single().login?.oldPasswords?.map { it.password })
        // The replaced one is gone everywhere.
        assertEquals(1, server.versions.size)
        assertEquals(setOf("phone", "tablet"), phone.vault.devices.value.map { it.name }.toSet())
        assertEquals("phone", phone.vault.devices.value.single { it.thisOne }.name)
        assertEquals(emptySet<Warning>(), phone.warnings + tablet.warnings)
        assertEquals(VaultState.Open(checked = true, needsPassword = false, unreadable = 0), tablet.state)
        assertEquals(WRONG_SECRET, tablet.also { it.vault.lock() }.vault.open("something else"))
    }

    @Test
    fun nothingReadableLeavesTheDevice() = runTest {
        val phone = newVault()
        phone.vault.save(null, Login(title = "Shop-title", username = "ana-user", password = "pass-word", note = "a-note"))
        runCurrent()
        val outside = "${server.keys}${server.collections}${phone.file.readText()}"
        listOf("Shop-title", "ana-user", "pass-word", "a-note", "\"phone\"", PASSWORD, code.text).forEach { assertFalse(it, it in outside) }
        assertFalse("pass-word" in "${phone.saved}${phone.state}${phone.saved.first().versions}")
    }

    @Test
    fun itWorksWithoutAConnectionAndSendsLater() = runTest {
        val phone = newVault()
        phone.add("one")
        phone.link.online = false
        phone.start()
        assertEquals(VaultState.Locked(false), phone.state)
        phone.open()
        phone.change("two")
        phone.start()
        phone.open()
        assertEquals(one("two"), phone.passwords)
        phone.link.online = true
        assertEquals(one("two"), second().passwords)
        assertEquals(emptySet<Warning>(), phone.warnings)
    }

    @Test
    fun onlyOneVaultIsMade() = runTest {
        val phone = Phone(this, "phone")
        val offline = Phone(this, "offline").also { it.link.online = false }
        offline.start()
        assertEquals(VaultState.Looking, offline.state)
        assertEquals(CHANGED_MEANWHILE, offline.vault.create(PASSWORD, code))
        phone.link.cut = Cut.BEFORE
        assertEquals(NO_CONNECTION, phone.vault.create(PASSWORD, code))
        assertEquals(VaultState.None, phone.state)
        // It has not heard yet that somebody was faster.
        server.keys = KeyDocument.new(VaultKey.random(), "x".toByteArray(), "x".toByteArray()).fields()
        assertEquals(CHANGED_MEANWHILE, phone.vault.create(PASSWORD, code))
    }

    @Test
    fun aVaultMadeJustBeforeTheConnectionBrokeOpens() = runTest {
        val phone = Phone(this, "phone")
        phone.link.cut = Cut.AFTER
        assertEquals(NO_CONNECTION, phone.vault.create(PASSWORD, code))
        phone.start()
        phone.open()
    }

    @Test
    fun oldPasswordsAreKeptAndUnknownFieldsToo() = runTest {
        val phone = newVault()
        phone.add("p0")
        // A newer T adds a field.
        val content = phone.only.versions.single().content
        val key = keyOf(server.keys)
        val newer = Content.make(content.record, mapOf("newer" to 1L) + content.seen, "newer", 5, content.login, content.json?.put("colour", "red"))
        attack { versions += doc(Sealed.make(newer, key, KeyDocument.read(checkNotNull(keys))!!)) }
        (1..12).forEach { phone.change("p$it") }
        val login = phone.only.versions.single()
        assertEquals((11 downTo 2).map { "p$it" }, login.login?.oldPasswords?.map { it.password })
        assertEquals("red", login.content.json?.getString("colour"))
        // What the caller says about old passwords does not count.
        assertEquals(DONE, phone.vault.save(phone.only, Login(password = "p12")))
        runCurrent()
        assertEquals(10, phone.only.versions.single().login?.oldPasswords?.size)
    }

    @Test
    fun manyAtOnce() = runTest {
        val phone = newVault()
        assertEquals(DONE, phone.vault.add(List(700) { Login(title = "t$it") }))
        assertEquals(700, second().saved.size)
    }

    // Changed apart

    @Test
    fun twoDevicesChangeTheSameLoginOffline() = runTest {
        val phone = newVault()
        phone.add("start")
        val tablet = second()
        tablet.link.online = false
        phone.change("from phone")
        advanceTimeBy(1000)
        tablet.change("from tablet")
        tablet.link.online = true
        for (device in listOf(phone, tablet)) assertEquals(one("from tablet", "from phone"), device.passwords)
        // Saving over a choice that has to be made is not possible.
        assertTrue(runCatching { phone.vault.save(phone.only, Login()) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(DONE, phone.vault.choose(phone.only, phone.only.versions.last()))
        for (device in listOf(phone, tablet)) {
            assertEquals(one("from phone"), device.passwords)
            assertEquals(setOf("from tablet", "start"), device.only.versions.single().login?.oldPasswords?.map { it.password }?.toSet())
        }
        assertEquals(1, server.versions.size)
        assertEquals(emptySet<Warning>(), phone.warnings + tablet.warnings)
    }

    @Test
    fun threeDevices() = runTest {
        val phone = newVault()
        phone.add("start")
        val others = listOf(second("b"), second("c"))
        val all = others + phone
        all.forEach { it.link.online = false }
        all.forEach { it.change("from ${it.name}") }
        all.forEach { it.link.online = true }
        all.forEach { assertEquals(3, it.only.versions.size) }
        assertEquals(DONE, others[0].vault.choose(others[0].only, others[0].only.versions.first()))
        all.forEach { assertEquals(1, it.only.versions.size) }
        // One that was away sees the end of it, without a choice that others already made.
        others[1].link.online = false
        phone.change("x")
        others[0].change("y")
        others[1].link.online = true
        assertEquals(one("y"), others[1].passwords)
        assertEquals(1, server.versions.size)
        assertEquals(emptySet<Warning>(), all.flatMap { it.warnings }.toSet())
    }

    @Test
    fun deletedHereAndChangedThere() = runTest {
        val phone = newVault()
        phone.add("start")
        val tablet = second()
        tablet.link.online = false
        assertEquals(DONE, phone.vault.delete(phone.only))
        assertEquals(emptyList<Saved>(), phone.saved)
        tablet.change("new")
        tablet.link.online = true
        for (device in listOf(phone, tablet)) assertEquals(setOf(null, "new"), device.passwords.single().toSet())
        phone.vault.choose(phone.only, phone.only.versions.single { it.login == null })
        for (device in listOf(phone, tablet)) assertEquals(emptyList<Saved>(), device.saved)
    }

    @Test
    fun theSameChangeOnBothIsNoChoice() = runTest {
        val phone = newVault()
        phone.add("start")
        val tablet = second()
        tablet.link.online = false
        phone.change("same")
        advanceTimeBy(5000)
        tablet.change("same")
        tablet.link.online = true
        for (device in listOf(phone, tablet)) assertEquals(one("same"), device.passwords)
        val writes = phone.link.writes + tablet.link.writes
        server.tell()
        runCurrent()
        assertEquals("The devices do not keep each other busy", writes, phone.link.writes + tablet.link.writes)
        phone.change("next")
        for (device in listOf(phone, tablet)) assertEquals(one("next"), device.passwords)
        assertEquals(1, server.versions.size)
    }

    @Test
    fun aChangeThatNobodySawIsNotOverwritten() = runTest {
        val phone = newVault()
        phone.add("start")
        val seen = phone.only
        second().change("from tablet")
        assertEquals(one("from tablet"), phone.passwords)
        assertEquals(CHANGED_MEANWHILE, phone.vault.save(seen, Login(password = "mine")))
        assertEquals(CHANGED_MEANWHILE, phone.vault.delete(seen))
        assertEquals(one("from tablet"), phone.passwords)
    }

    @Test
    fun choosingKeepsThePasskeysOfBoth() = runTest {
        fun passkey(id: String) = Passkey(id, "example.com", "", "", "", "k", 0)
        val phone = newVault()
        phone.add("start")
        val tablet = second()
        tablet.link.online = false
        for (device in listOf(phone, tablet)) device.vault.save(device.only, device.only.versions.single().login!!.copy(passkeys = listOf(passkey(device.name))))
        tablet.link.online = true
        phone.saved
        phone.vault.choose(phone.only, phone.only.versions.first())
        assertEquals(setOf("phone", "tablet"), tablet.only.versions.single().login?.passkeys?.map { it.credentialId }?.toSet())
    }

    // A cloud that misbehaves

    @Test
    fun whatTheServerLosesIsPutBack() = runTest {
        val phone = newVault()
        phone.add("one")
        phone.add("two")
        val before = server.versions.toMap()
        attack { versions.clear() }
        assertEquals(before, server.versions)
        assertEquals(setOf(Warning.CLOUD_WENT_BACK), phone.warnings)
        assertEquals(2, phone.saved.size)
        // Also after a restart, until the owner has seen it.
        phone.start()
        assertEquals(setOf(Warning.CLOUD_WENT_BACK), phone.warnings)
        phone.vault.dismiss(Warning.CLOUD_WENT_BACK)
        assertEquals(emptySet<Warning>(), phone.warnings)
        // Also when it happens while the vault is locked.
        attack { versions.clear() }
        assertEquals(0, server.versions.size)
        phone.open()
        assertEquals(before, server.versions)
        assertEquals(setOf(Warning.CLOUD_WENT_BACK), phone.warnings)
    }

    @Test
    fun aServerThatKeepsLosingThingsDoesNotKeepTBusy() = runTest {
        val phone = newVault()
        phone.add("one")
        val writes = phone.link.writes
        repeat(50) { attack { versions.clear() } }
        assertTrue(phone.link.writes <= writes + 2)
        // It does try again, also when nothing happens.
        advanceTimeBy(121_000)
        assertEquals(1, server.versions.size)
    }

    @Test
    fun whatWasNeverConfirmedIsPutBackWithoutAWarning() = runTest {
        val phone = newVault()
        phone.link.online = false
        phone.add("one")
        phone.start()
        phone.open()
        phone.link.online = true
        server.versions.clear()
        phone.file.writeText(phone.file.readText().replace("\"confirmed\":true", "\"confirmed\":false"))
        phone.start()
        phone.open()
        assertEquals(1, server.versions.size)
        assertEquals(emptySet<Warning>(), phone.warnings)
    }

    @Test
    fun anOldVersionIsNeverUsed() = runTest {
        val phone = newVault()
        phone.add("old")
        runCurrent()
        val old = server.versions.toMap()
        val tablet = second()
        phone.change("new")
        val new = server.versions.toMap()
        // Next to the new one, and in its place.
        attack { versions += old }
        for (device in listOf(phone, tablet)) {
            assertEquals(one("new"), device.passwords)
            assertEquals(setOf(Warning.OLD_VERSION_CAME_BACK), device.warnings)
            device.vault.dismiss(Warning.OLD_VERSION_CAME_BACK)
        }
        // The same one is not deleted again at once.
        advanceTimeBy(2.minutes)
        runCurrent()
        assertEquals(new, server.versions)
        attack {
            versions.clear()
            versions += old
        }
        for (device in listOf(phone, tablet)) {
            assertEquals(one("new"), device.passwords)
            assertTrue(Warning.OLD_VERSION_CAME_BACK in device.warnings)
        }
        advanceTimeBy(2.minutes)
        runCurrent()
        assertEquals(new, server.versions)
    }

    @Test
    fun aDeletedLoginDoesNotComeBack() = runTest {
        val phone = newVault()
        phone.add("old")
        runCurrent()
        val old = server.versions.toMap()
        phone.vault.delete(phone.only)
        attack {
            versions.clear()
            versions += old
        }
        assertEquals(emptyList<Saved>(), phone.saved)
        assertEquals(setOf(Warning.CLOUD_WENT_BACK, Warning.OLD_VERSION_CAME_BACK), phone.warnings)
        assertEquals(emptyList<Saved>(), second().saved)
    }

    @Test
    fun aDeviceThatWasAwayTakesTheNewOneWithoutAWarning() = runTest {
        val phone = newVault()
        phone.add("a")
        val tablet = second()
        tablet.link.online = false
        phone.change("b")
        phone.change("c")
        tablet.link.online = true
        assertEquals(one("c"), tablet.passwords)
        assertEquals(emptySet<Warning>(), tablet.warnings + phone.warnings)
    }

    @Test
    fun swappedAndAlteredDocumentsAreNotUsed() = runTest {
        val phone = newVault()
        phone.add("one")
        phone.add("two")
        runCurrent()
        val good = server.versions.toMap()
        val (a, b) = good.keys.toList()
        attack {
            versions[a] = good.getValue(b)
            versions[b] = good.getValue(a)
        }
        assertEquals(good, server.versions)
        assertEquals(setOf(listOf("one"), listOf("two")), phone.passwords)
        assertEquals(setOf(Warning.CLOUD_WENT_BACK), phone.warnings)

        // The same under a name that T does not know yet: not used, counted, and left alone.
        attack {
            versions["copy"] = good.getValue(a)
            versions["other record"] = good.getValue(a) + ("record" to good.getValue(b)["record"])
            versions["nonsense"] = mapOf("data" to 5L)
            versions["empty"] = emptyMap()
        }
        assertEquals(4, (phone.state as VaultState.Open).unreadable)
        assertEquals(setOf(listOf("one"), listOf("two")), phone.passwords)
        assertEquals(6, server.versions.size)
    }

    @Test
    fun aKeyDocumentThatIsGoneAlteredOrOldIsPutBack() = runTest {
        val phone = newVault()
        phone.add("one")
        runCurrent()
        val first = checkNotNull(server.keys)
        assertEquals(DONE, phone.vault.changePassword(PASSWORD, "another password"))
        runCurrent()
        val good = checkNotNull(server.keys)
        val weak = good + ("password" to (good["password"] as Fields) + ("memoryKb" to 8L))
        val bad = listOf(null, first, weak, good + ("signInsAfter" to 1L), good + ("extra" to 1L), emptyMap(), good + ("change" to 99L))
        for (locked in listOf(false, true)) for (keys in bad) {
            advanceTimeBy(61_000)
            if (locked) phone.vault.lock() else phone.vault.used()
            attack { this.keys = keys }
            // A document that says it is newer can only be judged with the vault open.
            if (locked) phone.open("another password")
            assertEquals("$locked ${bad.indexOf(keys)}", good, server.keys)
            assertEquals(setOf(Warning.CLOUD_WENT_BACK), phone.warnings)
            phone.vault.dismiss(Warning.CLOUD_WENT_BACK)
            assertEquals(one("one"), phone.passwords)
        }
    }

    @Test
    fun aNewDeviceDoesNotOpenAnAlteredKeyDocument() = runTest {
        val phone = newVault()
        runCurrent()
        phone.link.online = false
        val good = checkNotNull(server.keys)
        val password = good["password"] as Fields
        for (bad in listOf(good + ("password" to password + ("passes" to 1L)), good + ("password" to password + ("memoryKb" to (1L shl 40))), good + ("signInsAfter" to 7L))) {
            attack { keys = bad }
            val tablet = Phone(this, "tablet")
            assertEquals(WRONG_SECRET, tablet.vault.open(PASSWORD))
        }
    }

    @Test
    fun aForgedNewerKeyStopsTheSyncButTakesNothingAway() = runTest {
        val phone = newVault()
        phone.add("one")
        val forged = KeyDocument.new(VaultKey.random(), passwordBytes("the attacker's"), "x".toByteArray())
        val vaultId = checkNotNull(server.keys)["vaultId"] as String
        attack {
            keys = forged.copy(vaultId = vaultId, keyId = 9).fields()
            versions.clear()
        }
        assertEquals(setOf(Warning.NEWER_KEYS), phone.warnings)
        phone.vault.lock()
        phone.open()
        phone.change("two")
        assertEquals(one("two"), phone.passwords)
        assertEquals(0, server.versions.size)
        assertFalse(phone.vault.syncNow(1.seconds))
        attack { keys = forged.fields() }
        assertTrue(Warning.OTHER_VAULT in phone.warnings)
        assertEquals(forged.fields(), server.keys)
        attack { keys = checkNotNull(keys) + ("format" to 2L) }
        assertTrue(Warning.KEYS_UNREADABLE in phone.warnings)
    }

    @Test
    fun anAnswerFromMemoryTakesNothingAway() = runTest {
        val phone = newVault()
        phone.add("one")
        phone.link.online = false
        phone.add("two")
        phone.start()
        phone.open()
        assertEquals(2, phone.saved.size)
        assertEquals(emptySet<Warning>(), phone.warnings)
        assertFalse((phone.state as VaultState.Open).checked)
    }

    // From the review of 2026-12-27

    @Test
    fun whatWasSavedOfflineIsNotSentUnderAnOldKey() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        tablet.link.online = false
        tablet.change("two")
        phone.link.signIn()
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        runCurrent()
        // It signed in at the last moment, so the rules let it in, but it does not know the new key yet.
        tablet.vault.lock()
        tablet.link.online = true
        tablet.link.signIn()
        runCurrent()
        assertEquals(setOf(2L), server.versions.values.map { it["keyId"] }.toSet())
        tablet.open()
        assertEquals(one("two"), tablet.passwords)
        assertEquals(one("two"), phone.passwords)
        assertEquals(emptySet<Warning>(), phone.warnings + tablet.warnings)
    }

    @Test
    fun nothingGoesIntoAnotherVaultAndItIsSentOnceThatIsOver() = runTest {
        val phone = newVault()
        phone.add("one")
        val good = server.keys
        attack { keys = KeyDocument.new(VaultKey.random(), passwordBytes("the attacker's"), "x".toByteArray()).fields() }
        val before = server.versions.keys.toSet()
        phone.change("two")
        assertEquals(before, server.versions.keys)
        assertFalse(phone.vault.syncNow(1.seconds))
        attack { keys = good }
        runCurrent()
        assertEquals(1, server.versions.size)
        assertTrue(server.versions.keys.none { it in before })
        assertTrue(phone.vault.syncNow(1.seconds))
    }

    @Test
    fun whatWasSavedOfflineIsSentWhileLocked() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        phone.link.online = false
        phone.change("two")
        phone.vault.lock()
        phone.link.online = true
        assertEquals(one("two"), tablet.passwords)
        // Replaced before the phone knew that it had arrived: it does not send the old one again.
        phone.link.online = false
        phone.open()
        phone.change("three")
        phone.vault.lock()
        tablet.change("four")
        phone.link.online = true
        assertEquals(one("four"), tablet.passwords)
        phone.open()
        assertEquals(setOf("three", "four"), phone.passwords.single().toSet())
        assertEquals(emptySet<Warning>(), phone.warnings + tablet.warnings)
    }

    @Test
    fun aKeyDocumentThatComesLateIsNotUpToDate() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        assertTrue(tablet.vault.syncNow(1.seconds))
        tablet.link.signIn()
        tablet.link.slowKeys = true
        phone.link.signIn()
        tablet.link.signIn()
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        phone.change("two")
        assertFalse(tablet.vault.syncNow(1.seconds))
        assertEquals(emptySet<Warning>(), tablet.warnings)
    }

    @Test
    fun aLoginThatIsSavedWhileTheOthersAreTakenOutIsNotLeftBehind() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        phone.link.signIn()
        phone.link.justBefore = { tablet.add("two") }
        assertEquals(CHANGED_MEANWHILE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        runCurrent()
        assertEquals(setOf(2L), server.versions.values.map { it["keyId"] }.toSet())
        assertEquals(one("one") + one("two"), phone.passwords)
    }

    @Test
    fun theNewestAnswerCountsWhileSomethingElseIsGoingOn() = runTest {
        val phone = newVault()
        phone.add("one")
        phone.link.signIn()
        // Two changes come in one after the other while the phone is busy.
        phone.link.whileSigningIn = {
            repeat(2) {
                server.last = mapOf("change" to "$it")
                server.tell()
                delay(100)
            }
        }
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        runCurrent()
        assertEquals(VaultState.Open(checked = true, needsPassword = false, unreadable = 0), phone.state)
    }


    @Test
    fun aServerThatDoesNotDeleteDoesNotKeepTBusy() = runTest {
        val phone = newVault()
        phone.add("one")
        val before = server.versions.toMap()
        phone.change("two")
        runCurrent()
        val writes = phone.link.writes
        repeat(20) { attack { versions.putAll(before) } }
        assertTrue(phone.link.writes - writes <= 2)
    }


    @Test
    fun whatWasNotDeletedYetIsNotForgotten() = runTest {
        val phone = newVault()
        phone.add("one")
        runCurrent()
        val before = server.versions.toMap()
        phone.change("two")
        advanceTimeBy(2.minutes)
        phone.link.stuck = true
        attack { versions.putAll(before) }
        phone.vault.dismiss(Warning.OLD_VERSION_CAME_BACK)
        assertEquals(emptySet<Warning>(), phone.warnings)
        // The phone asked to delete it, and that never arrived: seeing it again is no news.
        phone.link.loseWaiting()
        phone.link.stuck = false
        assertEquals(emptySet<Warning>(), phone.warnings)
        advanceTimeBy(2.minutes)
        assertEquals(one("two"), phone.passwords)
        assertEquals(1, server.versions.size)
    }

    @Test
    fun theClockOfAVaultThatWasLockedDoesNotLockTheNext() = runTest {
        val phone = newVault()
        val tablet = second()
        advanceTimeBy(5.minutes - 1.seconds)
        tablet.vault.lock()
        phone.vault.used()
        assertEquals(DONE, phone.vault.changePassword(PASSWORD, "another password"))
        runCurrent()
        // Checking the password takes a while.
        tablet.whileWriting = { testScheduler.advanceTimeBy(2_000) }
        tablet.open("another password")
        assertTrue(tablet.state is VaultState.Open)
    }

    @Test
    fun aVaultThatGotItsNewKeyOfflineGoesOnSyncing() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        tablet.vault.lock()
        phone.link.signIn()
        tablet.link.signIn()
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        runCurrent()
        // It has heard everything, but cannot ask any more.
        tablet.link.online = false
        tablet.open()
        tablet.change("two")
        tablet.link.online = true
        assertEquals(one("two"), phone.passwords)
        assertEquals(VaultState.Open(checked = true, needsPassword = false, unreadable = 0), tablet.state)
        assertTrue(tablet.vault.syncNow(1.seconds))
        assertEquals(emptySet<Warning>(), phone.warnings + tablet.warnings)
        assertEquals(1, server.versions.size)
    }

    @Test
    fun nothingIsSentWhileLockedUnderAKeyThatWasReplaced() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        phone.link.signIn()
        tablet.link.signIn()
        tablet.link.online = false
        runCurrent()
        tablet.add("new")
        tablet.vault.lock()
        // The tablet hears of the versions first. What it last heard about the keys was good.
        tablet.link.slowKeys = true
        assertEquals(DONE, phone.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        tablet.link.online = true
        runCurrent()
        assertEquals(setOf(2L), server.versions.values.map { it["keyId"] }.toSet())
        tablet.link.slowKeys = false
        server.tell()
        runCurrent()
        tablet.open()
        assertEquals(one("one") + one("new"), phone.passwords)
        assertEquals(0, (phone.state as VaultState.Open).unreadable)
    }

    @Test
    fun aConnectionThatBreaksWhileAskingIsNoCrash() = runTest {
        val phone = newVault()
        phone.add("one")
        assertTrue(phone.vault.syncNow(1.seconds))
        phone.link.cutKeys = true
        assertFalse(phone.vault.syncNow(1.seconds))
    }

    // Locking

    @Test
    fun itLocksByItselfAndCatchesUpLater() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        advanceTimeBy(4.minutes)
        phone.vault.used()
        advanceTimeBy(4.minutes)
        assertTrue(phone.state is VaultState.Open)
        assertEquals(VaultState.Locked(false), tablet.state)
        assertEquals(emptyList<Saved>(), tablet.saved)
        assertEquals(emptyList<Device>(), tablet.vault.devices.value)
        assertEquals(LOCKED, tablet.vault.save(null, Login()))
        phone.change("two")
        tablet.open()
        assertEquals(one("two"), tablet.passwords)
        phone.vault.lock()
        assertEquals(emptyList<Saved>(), phone.saved)
        assertEquals(LOCKED, phone.vault.changePassword(PASSWORD, "another password"))
        assertNull(phone.vault.cipherToAddFingerprint())
    }

    @Test
    fun aLockWhileItOpensCounts() = runTest {
        newVault().add("one")
        val tablet = Phone(this, "tablet")
        tablet.whileWriting = { tablet.vault.lock() }
        assertEquals(LOCKED, tablet.vault.open(PASSWORD))
        assertEquals(VaultState.Locked(false), tablet.state)
        assertEquals(emptyList<Saved>(), tablet.saved)
        tablet.whileWriting = {}
        tablet.open()
        assertEquals(one("one"), tablet.passwords)
    }

    @Test
    fun aFingerprintOpensUntilItsKeyIsGone() = runTest {
        val phone = newVault()
        phone.add("one")
        assertNull(phone.vault.cipherToOpen())
        phone.addFingerprint()
        phone.start()
        assertEquals(VaultState.Locked(fingerprint = true), phone.state)
        assertEquals(DONE, phone.vault.open(checkNotNull(phone.vault.cipherToOpen())))
        assertEquals(one("one"), phone.passwords)
        // Somebody added a fingerprint.
        phone.vault.lock()
        phone.finger.delete()
        assertNull(phone.vault.cipherToOpen())
        assertEquals(VaultState.Locked(fingerprint = false), phone.state)
        phone.open()
    }

    @Test
    fun aKeyFromAnotherFingerprintKeyDoesNotOpen() = runTest {
        val phone = newVault()
        phone.addFingerprint()
        phone.vault.lock()
        assertEquals(WRONG_SECRET, phone.vault.open(FakeFingerprint().toEncrypt()))
        assertEquals(VaultState.Locked(fingerprint = true), phone.state)
    }

    // Keys

    @Test
    fun aNewMasterPassword() = runTest {
        val phone = newVault()
        phone.add("one")
        val tablet = second()
        assertEquals(WRONG_SECRET, phone.vault.changePassword("not the password", "another password"))
        assertEquals(WRONG_SECRET, phone.vault.changePassword(null, "another password"))
        assertEquals(DONE, phone.vault.changePassword(PASSWORD, "another password"))
        assertEquals(emptySet<Warning>(), tablet.warnings)
        tablet.change("two")
        for (device in listOf(phone, tablet)) {
            assertEquals(one("two"), device.passwords)
            device.vault.lock()
            assertEquals(WRONG_SECRET, device.vault.open(PASSWORD))
            device.open("another password")
        }
        phone.link.online = false
        assertEquals(NO_CONNECTION, phone.vault.changePassword("another password", PASSWORD))
        phone.vault.lock()
        phone.open("another password")
    }

    @Test
    fun aNewMasterPasswordWhoseAnswerGotLost() = runTest {
        val phone = newVault()
        phone.link.cut = Cut.AFTER
        assertEquals(NO_CONNECTION, phone.vault.changePassword(PASSWORD, "another password"))
        phone.start()
        phone.open("another password")
        assertEquals(emptySet<Warning>(), phone.warnings)
    }

    @Test
    fun theRecoverySheet() = runTest {
        val phone = newVault()
        phone.add("one")
        val new = Phone(this, "new")
        assertEquals(WRONG_SECRET, new.vault.open(RecoveryCode.random()))
        assertEquals(DONE, new.vault.open(checkNotNull(RecoveryCode.read(code.text))))
        assertEquals(one("one"), new.passwords)
        assertTrue((new.state as VaultState.Open).needsPassword)
        assertEquals(DONE, new.vault.changePassword(null, "a third password"))
        assertFalse((new.state as VaultState.Open).needsPassword)
        assertEquals(WRONG_SECRET, new.vault.changePassword(null, "a fourth password"))
        val sheet = RecoveryCode.random()
        assertEquals(WRONG_SECRET, new.vault.changeRecoveryCode(PASSWORD, sheet))
        assertEquals(DONE, new.vault.changeRecoveryCode("a third password", sheet))
        new.vault.lock()
        assertEquals(WRONG_SECRET, new.vault.open(code))
        assertEquals(DONE, new.vault.open(sheet))
    }

    // A lost device

    @Test
    fun takingOutALostPhone() = runTest {
        val tablet = newVault()
        tablet.add("one")
        val lost = second("lost")
        lost.addFingerprint()
        val away = second("away")
        away.link.online = false
        away.add("not sent yet")
        away.change2("one", "changed apart")
        val sheet = RecoveryCode.random()

        advanceTimeBy(1000)
        server.clock += 3600
        assertEquals(SIGN_IN_FIRST, tablet.vault.takeOutOthers(PASSWORD, sheet))
        tablet.link.signIn()
        assertEquals(WRONG_SECRET, tablet.vault.takeOutOthers("not the password", sheet))
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, sheet))
        assertEquals(one("one"), tablet.passwords)
        assertEquals(emptySet<Warning>(), tablet.warnings)
        assertTrue(server.versions.values.all { it["keyId"] == 2L })
        assertEquals(listOf("phone"), tablet.vault.devices.value.map { it.name })

        // The lost one is locked and needs the master password, but it still has the vault.
        assertEquals(VaultState.Locked(fingerprint = false), lost.state)
        assertFalse(lost.finger.exists)
        lost.open()
        assertEquals(one("one"), lost.passwords)

        // The other one signs in again. What it had not sent comes along.
        away.link.online = true
        assertEquals(VaultState.Locked(fingerprint = false), away.state)
        away.link.signIn()
        runCurrent()
        away.open()
        for (device in listOf(away, tablet)) {
            assertEquals(setOf(listOf("not sent yet"), listOf("changed apart")), device.passwords)
            assertEquals(emptySet<Warning>(), device.warnings)
            assertEquals(0, (device.state as VaultState.Open).unreadable)
        }
        assertEquals(2, server.versions.size)
        assertTrue(server.versions.values.all { it["keyId"] == 2L })
        tablet.vault.lock()
        assertEquals(WRONG_SECRET, tablet.vault.open(code))
        assertEquals(DONE, tablet.vault.open(sheet))
    }

    private suspend fun Phone.change2(from: String, to: String) {
        val seen = saved.single { it.versions.single().login?.password == from }
        assertEquals(DONE, vault.save(seen, seen.versions.single().login!!.copy(password = to)))
        runCurrentOf(this)
    }

    private fun runCurrentOf(phone: Phone) = phone.test.runCurrent()

    @Test
    fun whatTheLostPhoneKnowsIsOfNoUseAfterwards() = runTest {
        val tablet = newVault()
        tablet.add("one")
        val old = keyOf(server.keys)
        val oldKeys = KeyDocument.read(server.keys!!)!!
        val content = tablet.only.versions.single().content
        tablet.link.signIn()
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, code))
        val forged = Content.make(content.record, content.seen + ("evil" to 5L), "evil", 5, Login(password = "evil"), null)
        attack { versions += doc(Sealed.make(forged, old, oldKeys)) }
        assertEquals(one("one"), tablet.passwords)
        assertEquals(1, (tablet.state as VaultState.Open).unreadable)
        // Back to before: not even with the whole old state.
        advanceTimeBy(61_000)
        attack { keys = oldKeys.fields() }
        assertEquals(2L, server.keys?.get("keyId"))
        assertTrue(Warning.CLOUD_WENT_BACK in tablet.warnings)
    }

    @Test
    fun cutOffBeforeTheServerDidIt() = runTest {
        val tablet = newVault()
        tablet.add("one")
        val other = second()
        val before = server.keys to server.versions.toMap()
        tablet.link.signIn()
        tablet.link.cut = Cut.BEFORE
        assertEquals(NO_CONNECTION, tablet.vault.takeOutOthers(PASSWORD, RecoveryCode.random()))
        tablet.start()
        tablet.open()
        assertEquals(before, server.keys to server.versions.toMap())
        assertEquals(one("one"), tablet.passwords)
        assertEquals(one("one"), other.passwords)
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, code))
        assertEquals(one("one"), tablet.passwords)
    }

    @Test
    fun anAnswerThatGetsLostIsAskedForAgain() = runTest {
        val tablet = newVault()
        tablet.add("one")
        tablet.link.signIn()
        tablet.link.cut = Cut.ANSWER
        val sheet = RecoveryCode.random()
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, sheet))
        assertEquals(one("one"), tablet.passwords)
        assertEquals(emptySet<Warning>(), tablet.warnings)
        tablet.link.cut = Cut.ANSWER
        assertEquals(DONE, tablet.vault.changePassword(PASSWORD, "another password"))
        assertEquals(DONE, Phone(this, "new").vault.open(sheet))
    }

    @Test
    fun cutOffAfterTheServerDidIt() = runTest {
        for (restarted in listOf(true, false)) {
            server.keys = null
            server.collections.clear()
            folder.root.listFiles()?.forEach { it.delete() }
            val tablet = newVault()
            tablet.add("one")
            tablet.addFingerprint()
            tablet.link.signIn()
            tablet.link.cut = Cut.AFTER
            val sheet = RecoveryCode.random()
            assertEquals(NO_CONNECTION, tablet.vault.takeOutOthers(PASSWORD, sheet))
            // Not sent, because the cloud already has another key.
            server.tell()
            runCurrent()
            tablet.add("two")
            if (restarted) tablet.start() else assertTrue(Warning.NEWER_KEYS in tablet.warnings)
            tablet.vault.lock()
            tablet.open()
            assertEquals(setOf(listOf("one"), listOf("two")), tablet.passwords)
            assertEquals(emptySet<Warning>(), tablet.warnings)
            assertEquals(2, server.versions.size)
            assertTrue(server.versions.values.all { it["keyId"] == 2L })
            assertNull(tablet.vault.cipherToOpen())
            assertEquals(setOf(listOf("one"), listOf("two")), second().passwords)
            tablet.vault.lock()
            assertEquals(DONE, tablet.vault.open(sheet))
        }
    }

    @Test
    fun cutOffBeforeTheOldOnesWereDeleted() = runTest {
        val tablet = newVault()
        tablet.add("one")
        runCurrent()
        val old = server.versions.toMap()
        tablet.link.signIn()
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, code))
        // The file of this device still has them on its list; as if it had been killed before it could delete them.
        val file = org.json.JSONObject(tablet.file.readText())
        old.forEach { (id, fields) -> file.getJSONObject("old").put(id, fields["record"]) }
        tablet.file.writeText(file.toString())
        server.versions += old
        tablet.start()
        tablet.open()
        assertEquals(one("one"), tablet.passwords)
        assertEquals(1, server.versions.size)
        assertEquals(emptySet<Warning>(), tablet.warnings)
    }

    @Test
    fun aDeviceThatMayStayHearsOfTheNewKey() = runTest {
        val tablet = newVault()
        tablet.add("one")
        val phone = second("other")
        phone.addFingerprint()
        tablet.link.signIn()
        // It signed in even later, so the rules let it in, but it does not have the new key.
        phone.link.signIn()
        phone.link.slow = true
        assertEquals(DONE, tablet.vault.takeOutOthers(PASSWORD, code))
        assertEquals(setOf(Warning.NEWER_KEYS), phone.warnings)
        assertTrue(server.versions.values.all { it["keyId"] == 2L })
        phone.add("two")
        phone.vault.lock()
        phone.open()
        phone.link.slow = false
        server.tell()
        assertEquals(emptySet<Warning>(), phone.warnings)
        for (device in listOf(phone, tablet)) assertEquals(setOf(listOf("one"), listOf("two")), device.passwords)
        assertEquals("Each only once", 2, server.versions.size)
        assertFalse(phone.finger.exists)
    }

    @Test
    fun aDeviceThatMissedAChangeOfPasswordAndANewKey() = runTest {
        val tablet = newVault()
        tablet.add("one")
        val away = second("away")
        away.link.online = false
        away.add("not sent yet")
        assertEquals(DONE, tablet.vault.changePassword(PASSWORD, "another password"))
        repeat(2) {
            tablet.link.signIn()
            assertEquals(DONE, tablet.vault.takeOutOthers("another password", code))
        }
        away.link.online = true
        runCurrent()
        away.link.signIn()
        runCurrent()
        // The old one still opens what is here, and says that it is not enough.
        away.open(PASSWORD)
        assertEquals(setOf(Warning.NEWER_KEYS), away.warnings)
        away.vault.lock()
        away.open("another password")
        for (device in listOf(away, tablet)) assertEquals(setOf(listOf("one"), listOf("not sent yet")), device.passwords)
        assertEquals(3L, server.keys?.get("keyId"))
    }

    // The rest

    @Test
    fun askingTheServerBeforeFillingIn() = runTest {
        val phone = newVault()
        phone.add("one")
        assertTrue(phone.vault.syncNow(2.seconds))
        val key = keyOf(server.keys)
        val content = phone.only.versions.single().content
        val newer = Content.make(content.record, content.seen + ("b" to 1L), "b", 5, Login(password = "two"), null)
        server.versions += doc(Sealed.make(newer, key, KeyDocument.read(server.keys!!)!!))
        server.last = mapOf("change" to "x")
        launch {
            delay(1500)
            server.tell()
        }
        assertFalse("The live answer is not there yet, and T says so", phone.vault.syncNow(1.seconds))
        assertEquals(one("one"), phone.passwords)
        assertTrue(phone.vault.syncNow(2.seconds))
        assertEquals(one("two"), phone.passwords)
        phone.link.online = false
        assertFalse(phone.vault.syncNow(2.seconds))
        phone.vault.lock()
        phone.link.online = true
        assertFalse(phone.vault.syncNow(2.seconds))
    }

    @Test
    fun askingTheServerLocksAVaultThatIsOverdue() = runTest {
        val phone = newVault()
        phone.add("one")
        assertTrue(phone.state is VaultState.Open)
        phone.link.silent = true
        phone.slept = 5.minutes.inWholeMilliseconds
        assertFalse(phone.vault.syncNow(2.seconds))
        assertTrue(phone.state is VaultState.Locked)
        assertEquals(emptySet<Any>(), phone.passwords)
    }

    @Test
    fun whenTheLastBackupWasMade() = runTest {
        val phone = newVault()
        val tablet = second()
        advanceTimeBy(1000)
        assertEquals(DONE, phone.vault.backupMade())
        runCurrent()
        assertTrue(phone.vault.backupAt.value > 0)
        assertEquals(phone.vault.backupAt.value, tablet.vault.backupAt.value)
        tablet.vault.lock()
        assertEquals(phone.vault.backupAt.value, tablet.vault.backupAt.value)
    }

    @Test
    fun signedOutTheVaultStillOpens() = runTest {
        val phone = newVault()
        phone.add("one")
        runCurrent()
        server.keys = server.keys!! + ("signInsAfter" to Long.MAX_VALUE)
        server.tell()
        assertEquals(VaultState.Locked(false), phone.state)
        phone.start()
        phone.open()
        phone.change("two")
        assertEquals(one("two"), phone.passwords)
        val never = Phone(this, "never")
        assertEquals(VaultState.SignedOut, never.state)
    }

    /** The vault key, as somebody has it who knows the master password. */
    private fun keyOf(keys: Fields?): VaultKey = KeyDocument.read(checkNotNull(keys))?.open(Secret.PASSWORD, passwordBytes(PASSWORD)).also(::assertNotNull)!!

    private fun doc(sealed: Sealed) = sealed.id to sealed.toSave().fields!!.mapKeys { it.key.single() }
}
