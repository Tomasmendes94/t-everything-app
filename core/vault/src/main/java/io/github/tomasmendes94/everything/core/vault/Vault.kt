package io.github.tomasmendes94.everything.core.vault

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.Expected
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.data.SettingsAnswer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

sealed interface VaultState {
    /** And this device has no vault of its own. With one, it works signed out too. */
    data object SignedOut : VaultState

    /** Not known yet whether there is a vault. Without a connection it stays so. */
    data object Looking : VaultState

    /** The server says that there is none. */
    data object None : VaultState

    data class Locked(/** It can be opened with a fingerprint. */ val fingerprint: Boolean) : VaultState

    data class Open(
        /** The logins of the server are in, as far as T could look since the vault was opened. */
        val checked: Boolean,
        /** It was opened with the recovery code: ask for a new master password, see [Vault.changePassword]. */
        val needsPassword: Boolean,
        /** Documents in the cloud that this vault cannot read: altered, of another key, or written by a newer T. */
        val unreadable: Int,
    ) : VaultState
}

enum class VaultResult {
    DONE, WRONG_SECRET, LOCKED, NO_CONNECTION,

    /** Something is not as it was when you asked. Look again, and then ask again. */
    CHANGED_MEANWHILE,

    /** Only a sign-in of the last minutes will do. */
    SIGN_IN_FIRST,

    /** This device could not write its file. Nothing was changed. */
    NOT_WRITTEN,
}

/** One of the versions of a login. */
@ConsistentCopyVisibility
data class Version internal constructor(internal val content: Content) {
    /** Null when it was deleted on that device. */
    val login: Login? get() = content.login
    val device: String get() = content.device
    val at: Long get() = content.at
    override fun toString() = "Version"
}

/** A login in the vault. More than one of [versions], newest first: it was changed on two devices apart, and the owner has to choose. */
@ConsistentCopyVisibility
data class Saved internal constructor(val id: String, val versions: List<Version>, /** Which versions these are: another set after every change. */ val current: Set<String>) {
    override fun toString() = "Saved"
}

data class Device(val name: String, /** When it last opened the vault, give or take a day. */ val at: Long, val thisOne: Boolean, internal val backupAt: Long = 0)

/**
 * The owner's logins. The vault key is only in memory while the vault is open, and the logins only then too. What this device has accepted is in
 * its own [VaultFile]; the cloud brings the devices together, but is never trusted: see [merge].
 */
class Vault internal constructor(
    private val file: VaultFile,
    private val cloud: VaultCloud,
    private val finger: FingerprintKey,
    private val deviceName: String,
    private val scope: CoroutineScope,
    private val work: CoroutineContext,
    private val now: () -> Long,
    private val uptime: () -> Long,
) {
    constructor(context: Context, cloud: Cloud, scope: CoroutineScope) : this(
        // Never in a backup: two devices must not go on from the same file.
        VaultFile(File(context.noBackupFilesDir, "vault.json")), FirestoreVaultCloud(cloud), KeystoreFingerprintKey(),
        Build.MODEL, scope, Dispatchers.IO, System::currentTimeMillis, SystemClock::elapsedRealtime,
    ) {
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = lock()
        }
        context.applicationContext.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    /** An open vault. */
    private class Session(val key: VaultKey, val keyId: Long, var contents: Map<String, Content>, var byCode: Boolean) {
        var checked = false

        /** The last live answer that was taken in. This device can have changed something since, so it does not count twice. */
        var done: Answer? = null
        var unreadable = 0
        var devices = emptyList<Device>()
    }

    private val _state = MutableStateFlow<VaultState>(VaultState.Looking)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    /** Empty while the vault is locked. */
    private val _logins = MutableStateFlow<List<Saved>>(emptyList())
    val logins: StateFlow<List<Saved>> = _logins.asStateFlow()

    private val _warnings = MutableStateFlow<Set<Warning>>(emptySet())
    val warnings: StateFlow<Set<Warning>> = _warnings.asStateFlow()

    /** Empty while the vault is locked. */
    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices: StateFlow<List<Device>> = _devices.asStateFlow()

    /** When a backup was last made on any device, in epoch milliseconds, as far as this device knows; 0 = never. */
    private val _backupAt = MutableStateFlow(0L)
    val backupAt: StateFlow<Long> = _backupAt.asStateFlow()

    /** For everything that changes [own], [session] or what follows. Only [lock] does not wait for it. */
    private val changing = Mutex()

    @Volatile private var own = Own()

    @Volatile private var session: Session? = null

    /** False until this device's file was read, and for good if it cannot be: then nothing may be written over it. */
    @Volatile private var loaded = false

    @Volatile private var signedOut = false
    @Volatile private var keysAnswer: SettingsAnswer? = null
    @Volatile private var versionsAnswer: Answer? = null
    @Volatile private var devicesAnswer: Answer? = null

    /** This device just got a new vault key, and the answer it has can be from before that: then everything seems to be missing. See [isCurrent]. */
    private var unproven = false

    /** The server has the same key document as this device. Only then does anything follow from what it does not have. */
    private var agreed = false

    /** From the cloud and not proven yet: only a secret that opens it, or the vault key, can do that. */
    @Volatile private var newer: KeyDocument? = null

    /** When this device last sent something that should already be in the cloud, so that a server that keeps losing it does not keep T busy. */
    private val sentAgain = HashMap<String, Long>()
    private var later: Job? = null

    /** How often it was locked, and how often it had been when the present [change] began. */
    private var locks = 0
    private var locksBefore = 0

    @Volatile private var lastUse = 0L
    private var locker: Job? = null

    init {
        scope.launch(work) {
            changing.withLock {
                try {
                    own = file.read()
                    loaded = true
                } catch (_: IOException) {
                    return@launch
                }
                publish()
            }
            launch {
                cloud.refused.collect { if (it) onRefused() }
            }
            follow(cloud.keys) {
                keysAnswer = it
                signedOut = it == null
            }
            follow(cloud.answers(VERSIONS)) { versionsAnswer = it }
            follow(cloud.answers(DEVICES)) { devicesAnswer = it }
        }
    }

    private fun <T> CoroutineScope.follow(answers: Flow<T>, keep: (T) -> Unit) = launch {
        // Kept at once, and not in turn: who holds the lock can be waiting for the newest answer.
        answers.onEach { keep(it) }.conflate().collect { changing.withLock { takeIn() } }
    }

    // Opening and locking

    /** Throws IllegalArgumentException for a [password] that is not [longEnough]. [code]: see [RecoveryCode]. */
    suspend fun create(password: String, code: RecoveryCode): VaultResult = change {
        require(longEnough(password))
        if (_state.value != VaultState.None) return@change VaultResult.CHANGED_MEANWHILE
        val key = VaultKey.random()
        val keys = KeyDocument.new(key, passwordBytes(password), code.bytes)
        // Only if the server itself still has none, so that two devices never make one each.
        if (!changeKeys(keys, before = null)) return@change VaultResult.CHANGED_MEANWHILE
        keep(own.copy(keys = keys))
        agreed = true
        start(Session(key, keys.keyId, emptyMap(), byCode = false))
        VaultResult.DONE
    }

    suspend fun open(password: String): VaultResult = change { open(Secret.PASSWORD, passwordBytes(password)) }

    /** After this the owner has to set a new master password. */
    suspend fun open(code: RecoveryCode): VaultResult = change { open(Secret.RECOVERY, code.bytes) }

    private suspend fun open(kind: Secret, secret: ByteArray): VaultResult {
        val theirs = newer
        val key = theirs?.open(kind, secret)
        val before = own.keys?.keyId
        if (key != null && moveTo(theirs, key, byCode = kind == Secret.RECOVERY)) {
            if (before != null && before != theirs.keyId) {
                // The live answer can still be from before the new key. This device would then send everything that another one already sent.
                unproven = !upToDate()
            }
            takeIn()
            return opened()
        }
        val mine = own.keys
        val myKey = mine?.open(kind, secret)
        if (myKey != null) {
            start(Session(myKey, mine.keyId, contents(own, mine, myKey), byCode = kind == Secret.RECOVERY))
            takeIn()
            return opened()
        }
        return VaultResult.WRONG_SECRET
    }

    private fun opened() = if (session == null) VaultResult.LOCKED else VaultResult.DONE

    /** The cipher for a fingerprint prompt, or null when only the master password will do. */
    suspend fun cipherToOpen(): Cipher? = changing.withLock {
        withContext(work) {
            val wrap = own.fingerprint ?: return@withContext null
            finger.toDecrypt(wrap.iv.unbase64()) ?: run {
                quietly { forgetFinger() }
                publish()
                null
            }
        }
    }

    /** With the [cipher] of [cipherToOpen], after the fingerprint. */
    suspend fun open(cipher: Cipher): VaultResult = change {
        val mine = own.keys ?: return@change VaultResult.WRONG_SECRET
        val key = mine.openWith(cipher) ?: return@change VaultResult.WRONG_SECRET
        start(Session(key, mine.keyId, contents(own, mine, key), byCode = false))
        takeIn()
        opened()
    }

    private fun KeyDocument.openWith(cipher: Cipher): VaultKey? {
        val wrap = own.fingerprint ?: return null
        val key = try {
            cipher.updateAAD(fingerLabel(this))
            VaultKey(cipher.doFinal(wrap.key.unbase64()))
        } catch (_: GeneralSecurityException) {
            return null
        } catch (_: RuntimeException) { // a keystore that fails, or a cipher that was used before
            return null
        }
        return key.takeIf(::isSealedBy)
    }

    /**
     * Whether this is the owner, for what is asked each time, also while the vault is open. Unlike [open] it opens nothing: LOCKED when the vault was
     * locked in the meantime.
     */
    suspend fun prove(password: String): VaultResult = prove { it.open(Secret.PASSWORD, passwordBytes(password)) }

    /** With a [cipher] of [cipherToOpen], after the fingerprint. */
    suspend fun prove(cipher: Cipher): VaultResult = prove { it.openWith(cipher) }

    private suspend fun prove(open: (KeyDocument) -> VaultKey?): VaultResult = change {
        if (current() == null) return@change VaultResult.LOCKED
        open(checkNotNull(own.keys)) ?: return@change VaultResult.WRONG_SECRET
        stayOpen()
        // The screen can go off while the password is being checked.
        opened()
    }

    /** The cipher for a fingerprint prompt that switches the fingerprint on. Null when the vault is locked, or this device has no good fingerprint. */
    suspend fun cipherToAddFingerprint(): Cipher? = changing.withLock {
        withContext(work) {
            if (current() == null || !quietly { forgetFinger() }) return@withContext null
            publish()
            finger.toEncrypt()
        }
    }

    /** With the [cipher] of [cipherToAddFingerprint], after the fingerprint. */
    suspend fun addFingerprint(cipher: Cipher): VaultResult = change {
        val session = current() ?: return@change VaultResult.LOCKED
        val wrapped = try {
            cipher.updateAAD(fingerLabel(checkNotNull(own.keys)))
            cipher.doFinal(session.key.bytes)
        } catch (_: GeneralSecurityException) {
            return@change VaultResult.WRONG_SECRET
        } catch (_: RuntimeException) { // a keystore that fails, or a cipher that was used before
            return@change VaultResult.WRONG_SECRET
        }
        keep(own.copy(fingerprint = FingerprintWrap(session.keyId, cipher.iv.base64(), wrapped.base64())))
        VaultResult.DONE
    }

    suspend fun removeFingerprint(): VaultResult = change {
        forgetFinger()
        VaultResult.DONE
    }

    private fun forgetFinger() {
        finger.delete()
        if (own.fingerprint != null) keep(own.copy(fingerprint = null))
    }

    private fun fingerLabel(keys: KeyDocument) = label("T vault 1 fingerprint", keys.vaultId, "${keys.keyId}")

    /** At once, whatever else is going on. */
    fun lock() {
        synchronized(this) {
            locks++
            session = null
            locker?.cancel()
        }
        publish()
    }

    /** Somebody is using the vault: it stays open for another five minutes. */
    fun used() {
        if (current() != null) stayOpen()
    }

    private fun stayOpen() {
        synchronized(this) {
            if (session == null) return
            lastUse = uptime()
            locker?.cancel()
            locker = scope.launch(work) {
                delay(OPEN_FOR)
                lock()
            }
        }
    }

    /** The open vault. Android can stop the clock of [locker] while T is in the background, so this looks at the time itself. */
    private fun current(): Session? {
        if (session != null && uptime() - lastUse >= OPEN_FOR.inWholeMilliseconds) lock()
        return session
    }

    private fun start(new: Session) {
        sentAgain.clear()
        synchronized(this) {
            // The screen can go off while the password is being checked.
            if (locks != locksBefore) return
            lastUse = uptime()
            session = new
        }
        stayOpen()
    }

    // The logins

    /**
     * Saves [login] in the place of [seen], or as a new one. The password that it replaces is kept in the login, whatever [login] says about older ones.
     * [seen] has to be what is in the vault now, with one version: otherwise a change that nobody saw would get lost.
     */
    suspend fun save(seen: Saved?, login: Login): VaultResult = change {
        if (seen == null) return@change write(listOf(New(randomId(), emptySet(), login, null)))
        val before = requireNotNull(seen.versions.single().login)
        write(listOf(New(seen.id, seen.current, login.replacing(before), seen.versions.single().content.json)))
    }

    /** Many new ones at once, for an import. */
    suspend fun add(logins: List<Login>): VaultResult = change { write(logins.map { New(randomId(), emptySet(), it, null) }) }

    suspend fun delete(seen: Saved): VaultResult = change { write(listOf(New(seen.id, seen.current, null, null))) }

    /** Settles a login with several versions. The passwords and passkeys of the others are kept in it, unless you choose the deleted one. */
    suspend fun choose(seen: Saved, version: Version): VaultResult = change {
        val login = version.login?.let { chosen ->
            val others = (seen.versions - version).mapNotNull { other -> other.login?.let { it to other.at } }
            chosen.copy(
                oldPasswords = (others.map { (login, at) -> OldPassword(login.password, at) }.filter { it.password.isNotEmpty() && it.password != chosen.password } +
                    chosen.oldPasswords + others.flatMap { it.first.oldPasswords }).distinctBy { it.password }.take(MOST_OLD_PASSWORDS),
                passkeys = (chosen.passkeys + others.flatMap { it.first.passkeys }).distinctBy { it.credentialId },
            )
        }
        write(listOf(New(seen.id, seen.current, login, version.content.json)))
    }

    private fun Login.replacing(before: Login) = if (password == before.password) copy(oldPasswords = before.oldPasswords) else copy(
        oldPasswords = (listOf(OldPassword(before.password, now())).filter { it.password.isNotEmpty() } + before.oldPasswords).take(MOST_OLD_PASSWORDS),
        passwordAt = now(),
    )

    private class New(val record: String, val replaces: Set<String>, val login: Login?, val before: JSONObject?)

    private fun write(all: List<New>): VaultResult {
        val session = current() ?: return VaultResult.LOCKED
        val keys = checkNotNull(own.keys)
        val versions = HashMap(own.versions)
        val contents = HashMap(session.contents)
        val old = HashMap(own.old)
        val made = all.map { new ->
            val current = session.contents.filterValues { it.record == new.record }
            if (current.keys != new.replaces) return VaultResult.CHANGED_MEANWHILE
            // It has seen all that these have seen, and is one more of this device.
            val seen = HashMap<String, Long>()
            current.values.forEach { it.seen.forEach { (device, count) -> seen.merge(device, count, ::maxOf) } }
            seen.merge(own.device, 1, Long::plus)
            val content = Content.make(new.record, seen, deviceName, now(), new.login, new.before)
            val sealed = Sealed.make(content, session.key, keys)
            require(sealed.data.length <= MOST_DATA) { "This login is too large to sync" }
            current.keys.forEach {
                versions -= it
                contents -= it
                old[it] = new.record
            }
            versions[sealed.id] = Held(sealed, confirmed = false)
            contents[sealed.id] = content
            sealed
        }
        // First here, then in the cloud.
        keep(own.copy(versions = versions, old = old))
        session.contents = contents
        stayOpen()
        // Not while there may be other keys in the cloud: Firestore would send it by itself later, under a key that a lost phone has too.
        // [takeIn] sends it once it is sure.
        if (agreed) send(made.map { it.toSave() }) else session.done = null
        return VaultResult.DONE
    }

    /** [LAST] goes along with every part that arrives by itself, or [takeOutOthers] could miss a part. */
    private fun send(changes: List<Change>) = changes.chunked(MOST_AT_ONCE - 1).forEach { cloud.change(it + newLast()) }

    /**
     * Fetches what other devices changed, so that an old password is not filled in. False when that did not work within the [timeout]: then
     * what is here can be old. Does not count as use.
     */
    suspend fun syncNow(timeout: Duration): Boolean = withTimeoutOrNull(timeout) {
        withContext(work) sync@{
            // Before the server is asked: without an answer, a vault that should have locked by now would look open.
            if (current() == null) return@sync false
            while (!upToDate()) {
                if (signedOut || current() == null) return@sync false
                // Often only a connection that has to be made again.
                delay(ASK_AGAIN_AFTER)
            }
            changing.withLock {
                takeIn()
                try {
                    agreed && current()?.checked == true && cloud.keysNow() == own.keys?.fields()
                } catch (_: IOException) {
                    false
                }
            }
        }
    } ?: false

    /** Waits a while until the live answer has the last change that the server has. */
    private suspend fun upToDate(): Boolean = try {
        val last = cloud.documentNow(VERSIONS, LAST)
        withTimeoutOrNull(LIVE_ANSWER_WITHIN) {
            while (versionsAnswer?.let { it.fromServer && it.documents[LAST] == last } != true) delay(20)
            true
        } ?: false
    } catch (_: IOException) {
        false
    }

    // The keys

    /** [current] can only be null right after opening with the recovery code. */
    suspend fun changePassword(current: String?, new: String): VaultResult = change {
        require(longEnough(new))
        val session = current() ?: return@change VaultResult.LOCKED
        val keys = checkNotNull(own.keys)
        val allowed = if (current == null) session.byCode else keys.open(Secret.PASSWORD, passwordBytes(current)) != null
        if (!allowed) return@change VaultResult.WRONG_SECRET
        val wrap = Wrap.make(Secret.PASSWORD, passwordBytes(new), keys.vaultId, keys.keyId, session.key)
        replaceKeys(session, keys.copy(password = wrap, change = keys.change + 1)).also { if (it == VaultResult.DONE) session.byCode = false }
    }

    /** From here on only [code] works, and the old sheet does not. */
    suspend fun changeRecoveryCode(password: String, code: RecoveryCode): VaultResult = change {
        val session = current() ?: return@change VaultResult.LOCKED
        val keys = checkNotNull(own.keys)
        keys.open(Secret.PASSWORD, passwordBytes(password)) ?: return@change VaultResult.WRONG_SECRET
        val wrap = Wrap.make(Secret.RECOVERY, code.bytes, keys.vaultId, keys.keyId, session.key)
        replaceKeys(session, keys.copy(recovery = wrap, change = keys.change + 1))
    }

    /** False when the cloud has something else than [before] or [expected]. The answer can get lost after the cloud did it: then what it has now tells. */
    private suspend fun changeKeys(keys: KeyDocument, before: Fields?, changes: List<Change> = emptyList(), expected: Expected? = null): Boolean = try {
        cloud.changeNow(keys.fields(), changes, expected) { it == before }
    } catch (e: IOException) {
        var done = false
        quietly { done = cloud.keysNow() == keys.fields() }
        if (!done) throw e
        true
    }

    /** For the same vault key. */
    private suspend fun replaceKeys(session: Session, changed: KeyDocument): VaultResult {
        val before = own.keys?.fields()
        val keys = changed.sealedBy(session.key)
        if (!changeKeys(keys, before)) return VaultResult.CHANGED_MEANWHILE
        keep(own.copy(keys = keys))
        return VaultResult.DONE
    }

    /**
     * Shuts out every other device, for a lost one: the cloud refuses sign-ins from before this one's, and everything gets a new vault key. The
     * owner's other devices sign in again and need the master password once. [code] replaces the recovery code.
     *
     * The cloud changes in one step, so after a cut it has all of the old or all of the new. If the cut came between that step and this device's
     * own file, this device is in the same place as the others: it needs the master password once, and [moveTo] does the rest.
     */
    suspend fun takeOutOthers(password: String, code: RecoveryCode): VaultResult = change {
        val session = current() ?: return@change VaultResult.LOCKED
        val keys = checkNotNull(own.keys)
        val secret = passwordBytes(password)
        keys.open(Secret.PASSWORD, secret) ?: return@change VaultResult.WRONG_SECRET
        val signedIn = cloud.signedIn()
        if (signedIn == null || signedIn.ago > SIGN_IN_GOOD_FOR) return@change VaultResult.SIGN_IN_FIRST
        // What the others sent until now comes along.
        if (!upToDate()) return@change VaultResult.NO_CONNECTION
        val answer = versionsAnswer ?: return@change VaultResult.NO_CONNECTION
        takeInVersions(answer, live = false)
        if (current() !== session) return@change VaultResult.LOCKED
        val others = devicesAnswer?.documents?.keys.orEmpty() - own.device

        val key = VaultKey.random()
        val next = keys.withNewKey(session.key, key, secret, code.bytes, signedIn.at).sealedBy(key)
        val (moved, contents) = encryptAgain(session.contents, key, next)
        val before = keys.fields()
        val changes = moved.versions.values.map { it.sealed.toSave() } + others.map { Change(DEVICES, it, null) } + newLast()
        // A login that another device saved since [answer] would stay behind under the old key.
        if (!changeKeys(next, before, changes, Expected(VERSIONS, LAST, answer.documents[LAST]))) return@change VaultResult.CHANGED_MEANWHILE
        keep(moved)
        finger.delete()
        unproven = true
        // Unless it was locked in the meantime.
        synchronized(this) {
            if (this.session === session) this.session = Session(key, next.keyId, contents, byCode = false)
        }
        sentAgain.clear()
        takeIn()
        VaultResult.DONE
    }

    /** This device's own, with all [contents] under a new key. */
    private fun encryptAgain(contents: Map<String, Content>, key: VaultKey, keys: KeyDocument): Pair<Own, Map<String, Content>> {
        val sealed = contents.values.map { Sealed.make(it, key, keys) to it }
        val moved = own.copy(
            keys = keys,
            versions = own.versions - contents.keys + sealed.associate { (sealed, _) -> sealed.id to Held(sealed, confirmed = false) },
            old = own.old + contents.mapValues { it.value.record },
            fingerprint = null,
        )
        return moved to sealed.associate { (sealed, content) -> sealed.id to content }
    }

    /** Takes over [theirs] from the cloud, which [key] came out of. False when it does not follow on from what this device has. */
    private fun moveTo(theirs: KeyDocument, key: VaultKey, byCode: Boolean): Boolean {
        val mine = own.keys
        val session = when {
            mine == null -> {
                keep(own.copy(keys = theirs))
                Session(key, theirs.keyId, contents(own, theirs, key), byCode)
            }
            mine.keyId == theirs.keyId -> {
                if (!mine.isSealedBy(key)) return false
                keep(own.copy(keys = theirs))
                Session(key, theirs.keyId, contents(own, theirs, key), byCode)
            }
            else -> {
                // Another device made a new vault key. What this one has comes along, also what it had not sent yet.
                val myKey = theirs.olderKey(mine.keyId, key)?.takeIf(mine::isSealedBy) ?: return false
                val (moved, contents) = encryptAgain(contents(own, mine, myKey), key, theirs)
                keep(moved)
                finger.delete()
                Session(key, theirs.keyId, contents, byCode)
            }
        }
        newer = null
        start(session)
        return true
    }

    private fun contents(own: Own, keys: KeyDocument, key: VaultKey): Map<String, Content> = buildMap {
        own.versions.forEach { (id, held) -> held.sealed.open(key, keys.vaultId)?.let { put(id, it) } }
    }

    /** The rules let nobody in with a sign-in from before "Take out other devices". Only the fingerprint goes: a hacked server must not be able to wipe a device. */
    private suspend fun onRefused() {
        lock()
        changing.withLock {
            quietly { forgetFinger() }
            publish()
        }
    }

    // What comes from the cloud

    private suspend fun takeIn() {
        quietly {
            takeInKeys()
            versionsAnswer?.let {
                val live = agreed && it.fromServer && isCurrent(it)
                if (session == null) {
                    if (live) sendWhileLocked(it)
                } else if (it !== session?.done) {
                    takeInVersions(it, live)
                }
            }
            devicesAnswer?.let(::takeInDevices)
        }
        publish()
    }

    private suspend fun isCurrent(answer: Answer): Boolean {
        if (unproven) unproven = LAST in answer.unsent || !quietly { if (cloud.documentNow(VERSIONS, LAST) != answer.documents[LAST]) return false }
        return !unproven
    }

    /** Needs no open vault, except for a newer document. */
    private suspend fun takeInKeys() {
        val answer = keysAnswer
        val mine = own.keys
        agreed = false
        newer = null
        when {
            answer == null -> Unit
            mine == null -> {
                newer = answer.fields?.let(KeyDocument::read)
                if (answer.fields != null && newer == null) warn(Warning.KEYS_UNREADABLE)
            }
            answer.fields == mine.fields() -> agreed = answer.fromServer
            // An answer can be older than a change that this device made since. The server itself knows.
            answer.fromServer -> judge(cloud.keysNow(), mine)
            else -> newer = answer.fields?.let(KeyDocument::read)?.takeIf { it.vaultId == mine.vaultId && it.isAfter(mine) }
        }
        if (agreed) keep(own.copy(warnings = own.warnings - setOf(Warning.NEWER_KEYS, Warning.KEYS_UNREADABLE, Warning.OTHER_VAULT)))
    }

    /** [now] is what the server has in the place of [mine]. */
    private suspend fun judge(now: Fields?, mine: KeyDocument) {
        val theirs = now?.let(KeyDocument::read)
        when {
            now == mine.fields() -> agreed = true
            now != null && KeyDocument.isFromNewerT(now) -> warn(Warning.KEYS_UNREADABLE)
            theirs != null && theirs.vaultId != mine.vaultId -> warn(Warning.OTHER_VAULT)
            theirs == null || !theirs.isAfter(mine) -> putKeysBack(now, mine)
            else -> {
                val session = current()
                when {
                    session == null -> newer = theirs
                    theirs.keyId != mine.keyId -> {
                        newer = theirs
                        warn(Warning.NEWER_KEYS)
                    }
                    theirs.isSealedBy(session.key) -> {
                        keep(own.copy(keys = theirs))
                        agreed = true
                    }
                    else -> putKeysBack(now, mine)
                }
            }
        }
    }

    private suspend fun putKeysBack(now: Fields?, mine: KeyDocument) {
        warn(Warning.CLOUD_WENT_BACK)
        if (mayTryAgain("keys")) agreed = cloud.changeNow(mine.fields()) { it == now }
    }

    private suspend fun takeInVersions(answer: Answer, live: Boolean) {
        val session = current() ?: return
        val keys = checkNotNull(own.keys)
        fun merged(live: Boolean) = merge(own.versions, session.contents, own.old, answer, live) { sealed ->
            sealed.takeIf { it.keyId == session.keyId }?.open(session.key, keys.vaultId)
        }
        var merged = merged(live)
        // Another device that makes a new vault key also takes the old versions away.
        if (merged.wentBack && cloud.keysNow() != keys.fields()) {
            agreed = false
            merged = merged(live = false)
        }
        val warnings = own.warnings + listOfNotNull(
            Warning.CLOUD_WENT_BACK.takeIf { merged.wentBack },
            Warning.OLD_VERSION_CAME_BACK.takeIf { merged.replayed },
        )
        keep(own.copy(versions = merged.versions, old = merged.old, warnings = warnings))
        session.contents = merged.contents
        session.unreadable = merged.unreadable
        if (live && agreed) {
            session.checked = true
            session.done = answer
        }
        val missing = merged.missing.filter { mayTryAgain(it.id) }.map { it.toSave() }
        val done = merged.done.filter { mayTryAgain("delete $it") }.map { Change(VERSIONS, it, null) }
        cloud.change(done)
        send(missing)
    }

    /**
     * What was saved without a connection does not have to wait until the vault is opened again: it is encrypted already. Unless the server has another
     * version of that login: then only an open vault can tell which one is newer.
     */
    private suspend fun sendWhileLocked(answer: Answer) {
        val known = answer.documents.filterKeys { it !in own.versions && it !in own.old }.values.mapTo(HashSet()) { it["record"] }
        val waiting = own.versions.values.filter { (sealed, confirmed) -> !confirmed && sealed.id !in answer.documents && sealed.record !in known }
        // A new vault key may be there and not have been told yet. A lost phone has the old one.
        if (waiting.isEmpty() || cloud.keysNow() != own.keys?.fields()) return
        val send = waiting.filter { mayTryAgain(it.sealed.id) }
        send(send.map { it.sealed.toSave() })
    }

    private fun mayTryAgain(id: String): Boolean {
        val last = sentAgain[id]
        if (last != null && uptime() - last < TRY_AGAIN_AFTER) {
            if (later?.isActive != true) {
                later = scope.launch(work) {
                    delay(TRY_AGAIN_AFTER)
                    changing.withLock {
                        session?.done = null
                        // Not itself: it may have to do this once more.
                        later = null
                        takeIn()
                    }
                }
            }
            return false
        }
        sentAgain[id] = uptime()
        return true
    }

    private fun warn(warning: Warning) = keep(own.copy(warnings = own.warnings + warning))

    suspend fun dismiss(warning: Warning) {
        change {
            keep(own.copy(warnings = own.warnings - warning))
            VaultResult.DONE
        }
    }

    // The devices

    private fun takeInDevices(answer: Answer) {
        val session = current() ?: return
        session.devices = answer.documents.mapNotNull { (id, fields) ->
            val plain = (fields["data"] as? String)?.let { session.key.decrypt(it, *deviceLabel(id)) } ?: return@mapNotNull null
            try {
                val json = JSONObject(plain.decodeToString())
                Device(json.getString("name"), json.getLong("at"), thisOne = id == own.device, json.getLong("backupAt"))
            } catch (_: JSONException) {
                null
            }
        }
        keep(own.copy(backupAt = maxOf(own.backupAt, session.devices.maxOfOrNull { it.backupAt } ?: 0)))
        val me = session.devices.firstOrNull { it.thisOne }
        val said = me != null && now() - me.at < A_DAY && me.backupAt == own.backupAt
        if (agreed && answer.fromServer && !said && mayTryAgain("device")) sayHello(session)
    }

    private fun sayHello(session: Session) {
        val plain = JSONObject().put("name", deviceName).put("at", now()).put("backupAt", own.backupAt).toString().toByteArray()
        cloud.change(listOf(Change(DEVICES, own.device, mapOf(listOf("data") to session.key.encrypt(plain, *deviceLabel(own.device))))))
    }

    private fun deviceLabel(id: String) = checkNotNull(own.keys).let { arrayOf("T vault 1 device", it.vaultId, "${it.keyId}", id) }

    /** The owner made a backup just now. */
    suspend fun backupMade(): VaultResult = change {
        val session = current() ?: return@change VaultResult.LOCKED
        keep(own.copy(backupAt = now()))
        if (agreed) sayHello(session)
        VaultResult.DONE
    }

    // Together

    /** One at a time, and to the end, also when the screen that asked for it is gone. */
    private suspend fun change(work: suspend () -> VaultResult): VaultResult = withContext(this.work + NonCancellable) {
        changing.withLock {
            if (!loaded) return@withLock VaultResult.NOT_WRITTEN
            locksBefore = synchronized(this) { locks }
            try {
                work()
            } catch (_: FileNotWritten) {
                VaultResult.NOT_WRITTEN
            } catch (_: IOException) {
                VaultResult.NO_CONNECTION
            } finally {
                publish()
            }
        }
    }

    private class FileNotWritten : IOException()

    /** Written before anything is done with it. */
    private fun keep(new: Own) {
        if (new == own) return
        try {
            file.write(new)
        } catch (_: IOException) {
            throw FileNotWritten()
        }
        own = new
    }

    /** For what happens by itself: without a connection or space, the next answer of the cloud is the next try. */
    private inline fun quietly(work: () -> Unit): Boolean = try {
        work()
        true
    } catch (_: IOException) {
        false
    }

    private fun publish() = synchronized(this) {
        val own = own
        val session = session
        _warnings.value = own.warnings
        _backupAt.value = own.backupAt
        _devices.value = session?.devices.orEmpty()
        _logins.value = session?.contents.orEmpty().entries.groupBy { it.value.record }.mapNotNull { (record, all) -> saved(record, all) }
        _state.value = when {
            session != null -> VaultState.Open(session.checked, session.byCode, session.unreadable)
            own.keys != null -> VaultState.Locked(own.fingerprint != null)
            newer != null -> VaultState.Locked(fingerprint = false)
            signedOut -> VaultState.SignedOut
            keysAnswer?.let { it.fromServer && it.fields == null } == true -> VaultState.None
            else -> VaultState.Looking
        }
    }

    /** Null for a deleted one. Versions that say the same count as one. */
    private fun saved(record: String, all: List<Map.Entry<String, Content>>): Saved? {
        val different = ArrayList<Content>()
        all.sortedWith(compareByDescending<Map.Entry<String, Content>> { it.value.at }.thenBy { it.key })
            .forEach { (_, content) -> if (different.none(content::saysTheSameAs)) different += content }
        return Saved(record, different.map(::Version), all.mapTo(HashSet()) { it.key }).takeIf { different.any { it.login != null } }
    }

    companion object {
        const val SHORTEST_PASSWORD = 12

        /** See `ModuleStore.change`. */
        private const val MOST_AT_ONCE = 500

        /** For a new master password. */
        fun longEnough(password: String) = normal(password).let { it.codePointCount(0, it.length) } >= SHORTEST_PASSWORD

        private const val DEVICES = "devices"
        private const val MOST_OLD_PASSWORDS = 10

        /** Of the 1 MB that Firestore allows per document. */
        private const val MOST_DATA = 1_000_000

        /** Seconds. */
        private const val SIGN_IN_GOOD_FOR = 10 * 60
        private const val ASK_AGAIN_AFTER = 300L
        private const val LIVE_ANSWER_WITHIN = 5_000L
        private const val TRY_AGAIN_AFTER = 60_000L
        private const val A_DAY = 24 * 3_600_000L
        private val OPEN_FOR = 5.minutes
    }
}
