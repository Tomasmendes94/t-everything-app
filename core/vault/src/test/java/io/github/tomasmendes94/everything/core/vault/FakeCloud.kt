package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Expected
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.data.SettingsAnswer
import io.github.tomasmendes94.everything.core.data.SignedIn
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private class View(val keys: SettingsAnswer, val collections: Map<String, Answer>)

/** A server in memory, that a test can change behind everybody's back. */
internal class FakeServer {
    var keys: Fields? = null
    val collections = HashMap<String, MutableMap<String, Fields>>()
    val versions get() = collections.getOrPut(VERSIONS) { LinkedHashMap() }

    /** The document [LAST], kept apart so that the tests can count the versions. */
    var last: Fields? = null
    private val links = ArrayList<Link>()
    var clock = 1_000L

    fun link() = Link().also { links += it }

    fun tell() = links.forEach { it.look() }

    /** The connection of one device. */
    inner class Link : VaultCloud {
        private val view = MutableStateFlow<View?>(null)
        private var remembered = View(SettingsAnswer(null, false), emptyMap())
        private var waiting = emptyList<Change>()
        private var signedInAt: Long? = clock
        override val refused = MutableStateFlow(false)
        var writes = 0

        var online = true
            set(value) {
                field = value
                if (value) send()
                tell()
            }

        /** The versions come later than the keys. */
        var slow = false

        /** The keys come later than the versions. */
        var slowKeys = false

        /** The server does not answer to what is sent, but goes on telling what changes. */
        var stuck = false
            set(value) {
                field = value
                if (!value && online) send()
                tell()
            }

        /** A question to the server gets no answer, and no error either. */
        var silent = false

        /** What was sent and not answered never arrives. */
        fun loseWaiting() {
            waiting = emptyList()
            look()
        }

        /** The connection breaks while this device asks for the keys. */
        var cutKeys = false
        private var cutOnce = false

        var whileSigningIn: suspend () -> Unit = {}

        /** What another device does just before the server gets the next [changeNow]. */
        var justBefore: suspend () -> Unit = {}

        /** The connection breaks at the next [changeNow]: before the server did it, or after. See [Cut]. */
        var cut: Cut? = null

        fun signIn() {
            refused.value = false
            signedInAt = ++clock
            send()
            tell()
        }

        private fun allowed() = signedInAt.let { it != null && it >= (this@FakeServer.keys?.get("signInsAfter") as? Long ?: 0) }

        fun look() {
            if (signedInAt == null) return
            if (online && !allowed()) {
                signedInAt = null
                waiting = emptyList()
                view.value = null
                refused.value = true
                return
            }
            if (online) {
                val now = (collections + (VERSIONS to versions)).mapValues { (name, all) -> Answer(all + listOfNotNull(last?.let { LAST to it }.takeIf { name == VERSIONS }), true, emptySet()) }
                remembered = View(if (slowKeys) remembered.keys else SettingsAnswer(this@FakeServer.keys, true), if (slow) now + remembered.collections.filterKeys { it == VERSIONS } else now)
            }
            val from = remembered
            view.value = View(
                SettingsAnswer(from.keys.fields, online),
                (from.collections.keys + waiting.map { it.collection }).associateWith { name ->
                    val mine = waiting.filter { it.collection == name }
                    val documents = from.collections[name]?.documents.orEmpty().toMutableMap()
                    mine.forEach { documents.apply(it) }
                    Answer(documents, online, mine.filter { it.fields != null }.mapTo(HashSet()) { it.id }, pending = mine.isNotEmpty())
                },
            )
        }

        private fun send() {
            if (!allowed()) return
            waiting.forEach(::store)
            waiting = emptyList()
        }

        override val keys = view.map { it?.keys }

        override fun answers(collection: String) = view.map { it?.let { view -> view.collections[collection] ?: Answer(emptyMap(), view.keys.fromServer, emptySet()) } }

        private fun needServer() {
            if (!online || !allowed()) throw IOException("offline")
        }

        override suspend fun keysNow(): Fields? {
            needServer()
            if (cutKeys || cutOnce) throw IOException("cut").also { cutOnce = false }
            return this@FakeServer.keys
        }

        override suspend fun documentNow(collection: String, id: String): Fields? {
            if (silent) awaitCancellation()
            needServer()
            return if (id == LAST) last else collections[collection]?.get(id)
        }

        override suspend fun changeNow(keys: Fields, changes: List<Change>, expected: Expected?, onlyIf: (Fields?) -> Boolean): Boolean {
            needServer()
            justBefore().also { justBefore = {} }
            if (cut == Cut.BEFORE) throw IOException("cut").also { cut = null }
            if (!onlyIf(this@FakeServer.keys)) return false
            if (expected != null && documentNow(expected.collection, expected.id) != expected.fields) return false
            this@FakeServer.keys = keys
            changes.forEach(::store)
            if (cut == Cut.AFTER || cut == Cut.ANSWER) {
                cutOnce = cut == Cut.AFTER
                cut = null
                throw IOException("cut")
            }
            tell()
            return true
        }

        override fun change(changes: List<Change>) {
            if (changes.isEmpty()) return
            writes += changes.size
            waiting = waiting + changes
            if (online && !stuck) send()
            tell()
        }

        override suspend fun signedIn(): SignedIn? {
            needServer()
            whileSigningIn()
            return signedInAt?.let { SignedIn(it, clock - it) }
        }
    }

    private fun store(change: Change) {
        if (change.id == LAST) last = change.fields?.mapKeys { it.key.single() } else collections.getOrPut(change.collection) { LinkedHashMap() }.apply(change)
    }

    private fun MutableMap<String, Fields>.apply(change: Change) {
        val fields = change.fields
        if (fields == null) remove(change.id) else put(change.id, this[change.id].orEmpty() + fields.mapKeys { it.key.single() })
    }
}

/** [ANSWER]: only the answer gets lost, and the server can be asked again at once. */
internal enum class Cut { BEFORE, AFTER, ANSWER }

/** Without a chip, and without asking for a finger. */
internal class FakeFingerprint : FingerprintKey {
    private var key: SecretKey? = null
    val exists get() = key != null

    override fun toEncrypt(): Cipher {
        key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun toDecrypt(iv: ByteArray): Cipher? =
        key?.let { Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, it, GCMParameterSpec(128, iv)) } }

    override fun delete() {
        key = null
    }
}
