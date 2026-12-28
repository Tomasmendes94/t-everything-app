package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Fields
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Something the owner should know. It stays until the owner has seen it. */
enum class Warning {
    /** The cloud lost something that it had before, or showed an older state. T put it back from this device. */
    CLOUD_WENT_BACK,

    /** The cloud showed a version of a login that was replaced before. T did not use it. */
    OLD_VERSION_CAME_BACK,

    /** The keys in the cloud are newer than the ones here, and what you typed does not open them. Another device changed the master password, or somebody altered the cloud. Until they open, nothing is synced. */
    NEWER_KEYS,

    /** The cloud has keys that this version of T cannot read: T needs an update, or somebody altered them. Until then, nothing is synced. */
    KEYS_UNREADABLE,

    /** The cloud has another vault than this device. Nothing is synced. */
    OTHER_VAULT,

    /** This device's own copy was damaged and set aside. T starts again from the cloud; a change that was not sent yet can be missing. */
    FILE_DAMAGED,
}

/** The vault key, encrypted with the key behind the fingerprint. */
internal data class FingerprintWrap(val keyId: Long, val iv: String, val key: String)

/** What this device knows of the vault. This, and not the cloud, is what counts here. All secrets in it are encrypted. */
internal data class Own(
    /** Not from the phone itself: a T that lost this file must not go on counting under the same name. */
    val device: String = randomId(),
    val keys: KeyDocument? = null,
    val versions: Map<String, Held> = emptyMap(),
    /** Versions that were replaced and may still be in the cloud, with their records. */
    val old: Map<String, String> = emptyMap(),
    val fingerprint: FingerprintWrap? = null,
    val warnings: Set<Warning> = emptySet(),
    val backupAt: Long = 0,
)

/** One file, always replaced as a whole: after a crash there is the old one or the new one, never half of one. */
internal open class VaultFile(private val file: File) {
    private val next = File(file.path + ".new")

    fun read(): Own {
        if (!file.exists()) return Own()
        return try {
            JSONObject(file.readText()).toOwn()
        } catch (_: JSONException) {
            // Kept, in case something can still be got out of it.
            Files.move(file.toPath(), File(file.path + ".damaged").toPath(), StandardCopyOption.REPLACE_EXISTING)
            Own(warnings = setOf(Warning.FILE_DAMAGED))
        }
    }

    open fun write(own: Own) {
        file.parentFile?.mkdirs()
        FileOutputStream(next).use {
            it.write(own.toJson().toString().toByteArray())
            it.fd.sync()
        }
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun Own.toJson() = JSONObject()
    .put("device", device)
    .put("keys", keys?.let { JSONObject(it.fields()) })
    .put(
        "versions",
        JSONArray(
            versions.values.map { (sealed, confirmed) ->
                JSONObject().put("id", sealed.id).put("record", sealed.record).put("keyId", sealed.keyId).put("data", sealed.data).put("confirmed", confirmed)
            },
        ),
    )
    .put("old", JSONObject(old))
    .put("fingerprint", fingerprint?.let { JSONObject().put("keyId", it.keyId).put("iv", it.iv).put("key", it.key) })
    .put("warnings", JSONArray(warnings.map { it.name }))
    .put("backupAt", backupAt)

private fun JSONObject.toOwn() = Own(
    device = getString("device"),
    keys = optJSONObject("keys")?.let { KeyDocument.read(it.toFields()) ?: throw JSONException("No keys") },
    versions = getJSONArray("versions").let { list -> List(list.length()) { list.getJSONObject(it) } }.associate {
        it.getString("id") to Held(Sealed(it.getString("id"), it.getString("record"), it.getLong("keyId"), it.getString("data")), it.getBoolean("confirmed"))
    },
    old = getJSONObject("old").let { old -> old.keys().asSequence().associateWith { old.getString(it) } },
    fingerprint = optJSONObject("fingerprint")?.let { FingerprintWrap(it.getLong("keyId"), it.getString("iv"), it.getString("key")) },
    warnings = getJSONArray("warnings").let { list -> List(list.length()) { list.getString(it) } }
        .mapNotNullTo(HashSet()) { name -> Warning.entries.firstOrNull { it.name == name } },
    backupAt = getLong("backupAt"),
)

/** As Firestore gives them: whole numbers are always Long. */
private fun JSONObject.toFields(): Fields = keys().asSequence().associateWith { name ->
    when (val value = get(name)) {
        is JSONObject -> value.toFields()
        is Number -> value.toLong()
        else -> value
    }
}
