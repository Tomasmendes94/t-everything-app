package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Fields
import org.json.JSONException
import org.json.JSONObject

internal const val VERSIONS = "versions"

/**
 * One document among the [VERSIONS] is not a version: it gets a new random value with everything that is sent. One question for this document tells
 * whether the live answer of the collection is up to date.
 */
internal const val LAST = "last"

internal fun newLast() = Change(VERSIONS, LAST, mapOf(listOf("change") to randomId()))

/** One saved version of a login as the cloud has it: `modules/passwords/versions/<id>`. It is never changed, only followed by another one. */
internal data class Sealed(val id: String, val record: String, val keyId: Long, val data: String) {
    fun open(key: VaultKey, vaultId: String): Content? = key.decrypt(data, *label(vaultId, keyId, record, id))?.let(Content::read)?.takeIf { it.record == record }

    fun isIn(fields: Fields?) = fields != null && fields["record"] == record && fields["keyId"] == keyId && fields["data"] == data

    fun toSave() = Change(VERSIONS, id, mapOf(listOf("record") to record, listOf("keyId") to keyId, listOf("data") to data))

    companion object {
        fun make(content: Content, key: VaultKey, keys: KeyDocument): Sealed {
            val id = randomId()
            return Sealed(id, content.record, keys.keyId, key.encrypt(content.bytes(), *label(keys.vaultId, keys.keyId, content.record, id)))
        }

        fun read(id: String, fields: Fields): Sealed? {
            val record = fields["record"] as? String
            val keyId = fields["keyId"] as? Long
            val data = fields["data"] as? String
            return if (record == null || keyId == null || data == null) null else Sealed(id, record, keyId, data)
        }

        private fun label(vaultId: String, keyId: Long, record: String, id: String) = arrayOf("T vault 1 version", vaultId, "$keyId", record, id)
    }
}

/**
 * What is inside. [seen] is the version vector: per device, how many versions of this record it had made when this one was made, with this
 * one included. So a version that has seen all that another one has seen comes after it, and two that miss something of each other were made apart.
 */
internal data class Content(val record: String, val seen: Map<String, Long>, val device: String, val at: Long, /** Null when it was deleted. */ val login: Login?, private val text: String) {
    /** The login with the fields that this T does not know. */
    val json: JSONObject? get() = JSONObject(text).optJSONObject("login")

    override fun toString() = "Content"

    fun comesAfter(other: Content) = record == other.record && seen != other.seen && other.seen.all { (device, count) -> (seen[device] ?: 0) >= count }

    /** Whether there is anything to choose between the two. When a password was changed does not matter. */
    fun saysTheSameAs(other: Content): Boolean = when {
        login == null || other.login == null -> login == other.login
        else -> login.timeless() == other.login.timeless() && json?.unknown() == other.json?.unknown()
    }

    private fun Login.timeless() = copy(passwordAt = 0, oldPasswords = oldPasswords.map { it.copy(until = 0) })

    /** Filled up to 1 KB, 2 KB, 4 KB and so on, so that the size says little about what is in it. */
    fun bytes(): ByteArray {
        val bytes = text.toByteArray()
        var size = 1024
        while (size < bytes.size) size *= 2
        return bytes + ByteArray(size - bytes.size) { ' '.code.toByte() }
    }

    companion object {
        /** [before]: the version with fields that this T does not know, if any. */
        fun make(record: String, seen: Map<String, Long>, device: String, at: Long, login: Login?, before: JSONObject?): Content {
            val json = JSONObject().put("record", record).put("seen", JSONObject(seen)).put("device", device).put("at", at)
            if (login == null) json.put("deleted", true) else json.put("login", login.toJson(before))
            return Content(record, seen, device, at, login, json.toString())
        }

        fun read(bytes: ByteArray): Content? = try {
            val text = bytes.decodeToString().trimEnd(' ')
            val json = JSONObject(text)
            val seen = json.getJSONObject("seen").let { seen -> seen.keys().asSequence().associateWith { seen.getLong(it) } }
            val login = if (json.optBoolean("deleted")) null else json.getJSONObject("login").toLogin()
            Content(json.getString("record"), seen, json.getString("device"), json.getLong("at"), login, text)
        } catch (_: JSONException) {
            null
        }
    }
}

/** A version that this device holds as current, and whether the server has it, as far as this device knows. */
internal data class Held(val sealed: Sealed, val confirmed: Boolean)

/** What there is to do after an answer of the cloud. */
internal class Merged(
    val versions: Map<String, Held>,
    val contents: Map<String, Content>,
    val old: Map<String, String>,
    /** Not in the cloud, and should be. */
    val missing: List<Sealed>,
    /** In the cloud, and what replaced it is too. */
    val done: List<String>,
    /** Not made with the vault key, altered, or by a newer T. */
    val unreadable: Int,
    /** The server had something and has it no more. */
    val wentBack: Boolean,
    /** The server came up with something that was replaced long ago. */
    val replayed: Boolean,
)

/**
 * Compares what this device holds ([versions], opened: [contents]; [old]: replaced, but maybe still in the cloud, with their records) with
 * an [answer] of the cloud. The cloud is not trusted: it can add only what [open] can open, and it can take away nothing.
 *
 * [live]: this is the newest answer of the server itself, for the same vault key. Otherwise the answer can be old or not complete, and then
 * nothing follows from what is not in it.
 */
internal fun merge(
    versions: Map<String, Held>,
    contents: Map<String, Content>,
    old: Map<String, String>,
    answer: Answer,
    live: Boolean,
    open: (Sealed) -> Content?,
): Merged {
    val held = HashMap(versions)
    val opened = HashMap(contents)
    val replaced = HashMap(old)
    var unreadable = versions.keys.count { it !in contents }
    var replayed = false

    val mine = contents.entries.groupBy({ it.value.record }, { it.key })
    for ((id, fields) in answer.documents) {
        if (id in versions || id in old || id == LAST) continue
        val sealed = Sealed.read(id, fields)
        val content = sealed?.let(open)
        if (sealed == null || content == null) {
            unreadable++
            continue
        }
        // Honest devices only send what comes after everything they know. So once the server has had the newer one, this cannot be news.
        if (live && mine[content.record].orEmpty().any { versions.getValue(it).confirmed && contents.getValue(it).comesAfter(content) }) replayed = true
        held[id] = Held(sealed, confirmed = false)
        opened[id] = content
    }

    fun drop(id: String) {
        held -= id
        opened -= id
    }

    fun inCloud(id: String) = id !in answer.unsent && held.getValue(id).sealed.isIn(answer.documents[id])

    for ((record, ids) in opened.entries.groupBy({ it.value.record }, { it.key })) {
        val past = ids.filter { id -> ids.any { opened.getValue(it).comesAfter(opened.getValue(id)) } }
        past.forEach { id ->
            // One that is new and old at once is only remembered from a live answer, or a replay would not be noticed.
            if (id in versions || live) replaced[id] = record
            drop(id)
        }
        // After a new vault key, each device encrypts what it had again. The first one to do so is enough.
        if (answer.fromServer) {
            (ids - past.toSet()).filter { !inCloud(it) && !held.getValue(it).confirmed }.forEach { id ->
                if ((ids - past.toSet() - id).any { it in opened && inCloud(it) && opened.getValue(it) == opened.getValue(id) }) drop(id)
            }
        }
    }
    if (!live) return Merged(held, opened, replaced, emptyList(), emptyList(), unreadable, wentBack = false, replayed = false)

    val missing = opened.keys.filter { !inCloud(it) && it !in answer.unsent }
    val wentBack = missing.any { held.getValue(it).confirmed }
    opened.keys.forEach { id -> held[id] = held.getValue(id).copy(confirmed = inCloud(id)) }

    // What this device deleted is missing from the answer at once, also when the server has yet to do it, and may refuse.
    if (!answer.pending) replaced.keys.retainAll(answer.documents.keys)
    val current = opened.keys.groupBy { opened.getValue(it).record }
    val done = replaced.filter { (id, record) -> id in answer.documents && current[record]?.all(::inCloud) == true }.keys.toList()
    return Merged(held, opened, replaced, missing.map { held.getValue(it).sealed }, done, unreadable, wentBack, replayed)
}
