package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Fields
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.text.Normalizer

/** What opens the vault. The name is part of what is encrypted. */
internal enum class Secret(val label: String) { PASSWORD("password"), RECOVERY("recovery") }

/** The vault key, encrypted with a master password or recovery code. */
internal data class Wrap(val salt: String, val memoryKb: Long, val passes: Long, val lanes: Long, val key: String) {
    /** Null when [secret] is not the right one, or when these are not settings that T would ever have written. */
    fun open(kind: Secret, secret: ByteArray, vaultId: String, keyId: Long): VaultKey? {
        // Too little: somebody wants it to be easy to guess. Too much: somebody wants T to run out of memory.
        if (memoryKb !in MEMORY_KB..4 * MEMORY_KB || passes !in PASSES..4 * PASSES || lanes !in 1..4) return null
        val salt = runCatching { salt.unbase64() }.getOrNull() ?: return null
        val opened = VaultKey(argon2id(secret, salt, memoryKb.toInt(), passes.toInt(), lanes.toInt()))
            .decrypt(key, "T vault 1 ${kind.label}", vaultId, "$keyId")
        return opened?.takeIf { it.size == VaultKey.SIZE }?.let(::VaultKey)
    }

    companion object {
        const val MEMORY_KB = 64 * 1024L
        const val PASSES = 3L

        /** Always with T's own settings, whatever the cloud had. */
        fun make(kind: Secret, secret: ByteArray, vaultId: String, keyId: Long, key: VaultKey): Wrap {
            val salt = randomBytes(16)
            val wrapped = VaultKey(argon2id(secret, salt, MEMORY_KB.toInt(), PASSES.toInt(), 1))
                .encrypt(key.bytes, "T vault 1 ${kind.label}", vaultId, "$keyId")
            return Wrap(salt.base64(), MEMORY_KB, PASSES, 1, wrapped)
        }
    }
}

internal fun argon2id(secret: ByteArray, salt: ByteArray, memoryKb: Int, passes: Int, lanes: Int): ByteArray {
    val generator = Argon2BytesGenerator()
    generator.init(
        Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt).withMemoryAsKB(memoryKb).withIterations(passes).withParallelism(lanes).build(),
    )
    return ByteArray(VaultKey.SIZE).also { generator.generateBytes(secret, it) }
}

/** The same characters can be typed as different bytes on another keyboard. */
internal fun passwordBytes(password: String): ByteArray = normal(password).toByteArray()

internal fun normal(password: String): String = Normalizer.normalize(password, Normalizer.Form.NFC)

/**
 * `modules/passwords`: how to get to the vault key. Anyone who takes over the cloud can write this document, so it only counts once the key
 * that comes out of it also fits its [seal].
 */
internal data class KeyDocument(
    val vaultId: String,
    /** Goes up with each new vault key. */
    val keyId: Long,
    /** Goes up with each change of this document. */
    val change: Long,
    val password: Wrap,
    val recovery: Wrap,
    /** The vault keys before this one, encrypted with this one, for a device that still has something under them. */
    val older: Map<String, String> = emptyMap(),
    /** Epoch seconds. The security rules refuse sign-ins from before. */
    val signInsAfter: Long = 0,
    /** Shows that all of the above was written by somebody with the vault key. */
    val seal: String = "",
) {
    fun open(kind: Secret, secret: ByteArray): VaultKey? =
        (if (kind == Secret.PASSWORD) password else recovery).open(kind, secret, vaultId, keyId)?.takeIf(::isSealedBy)

    fun isSealedBy(key: VaultKey) = key.decrypt(seal, *sealed()) != null

    fun sealedBy(key: VaultKey) = copy(seal = key.encrypt(ByteArray(0), *sealed()))

    private fun sealed(): Array<String> = buildList {
        add("T vault 1 keys")
        add(vaultId)
        listOf(keyId, change, signInsAfter).forEach { add("$it") }
        listOf(password, recovery).forEach { addAll(listOf(it.salt, "${it.memoryKb}", "${it.passes}", "${it.lanes}", it.key)) }
        older.toSortedMap().forEach { (id, key) -> add(id); add(key) }
    }.toTypedArray()

    fun olderKey(id: Long, current: VaultKey): VaultKey? =
        older["$id"]?.let { current.decrypt(it, *olderLabel(id)) }?.takeIf { it.size == VaultKey.SIZE }?.let(::VaultKey)

    /** The next document, for a [new] key instead of [current]. Not sealed yet. */
    fun withNewKey(current: VaultKey, new: VaultKey, password: ByteArray, code: ByteArray, signInsAfter: Long): KeyDocument {
        val next = keyId + 1
        val keys = older.keys.associateWith { checkNotNull(olderKey(it.toLong(), current)) } + ("$keyId" to current)
        return copy(
            keyId = next,
            change = change + 1,
            password = Wrap.make(Secret.PASSWORD, password, vaultId, next, new),
            recovery = Wrap.make(Secret.RECOVERY, code, vaultId, next, new),
            older = keys.mapValues { (id, key) -> new.encrypt(key.bytes, *copy(keyId = next).olderLabel(id.toLong())) },
            signInsAfter = maxOf(signInsAfter, this.signInsAfter),
        )
    }

    private fun olderLabel(id: Long) = arrayOf("T vault 1 older key", vaultId, "$keyId", "$id")

    fun isAfter(other: KeyDocument) = compareValuesBy(this, other, { it.keyId }, { it.change }) > 0

    fun fields(): Fields = mapOf(
        "format" to FORMAT, "vaultId" to vaultId, "keyId" to keyId, "change" to change,
        "password" to password.fields(), "recovery" to recovery.fields(),
        "older" to older, "signInsAfter" to signInsAfter, "seal" to seal,
    )

    private fun Wrap.fields() = mapOf("salt" to salt, "memoryKb" to memoryKb, "passes" to passes, "lanes" to lanes, "key" to key)

    companion object {
        private const val FORMAT = 1L

        /** This T must leave such a document alone. */
        fun isFromNewerT(fields: Fields) = (fields["format"] as? Long ?: 0) > FORMAT

        fun new(key: VaultKey, password: ByteArray, code: ByteArray): KeyDocument {
            val vaultId = randomId()
            return KeyDocument(
                vaultId, keyId = 1, change = 1,
                Wrap.make(Secret.PASSWORD, password, vaultId, 1, key), Wrap.make(Secret.RECOVERY, code, vaultId, 1, key),
            ).sealedBy(key)
        }

        /** Null when it is not a key document that this T can read. */
        fun read(fields: Fields): KeyDocument? = try {
            KeyDocument(
                fields["vaultId"] as String, fields["keyId"] as Long, fields["change"] as Long,
                wrap(fields["password"]), wrap(fields["recovery"]),
                (fields["older"] as Map<*, *>).entries.associate { (id, key) -> id as String to key as String },
                fields["signInsAfter"] as Long, fields["seal"] as String,
            ).takeIf { it.fields() == fields }
        } catch (_: ClassCastException) {
            null
        } catch (_: NullPointerException) {
            null
        }

        private fun wrap(fields: Any?) = (fields as Map<*, *>).let {
            Wrap(it["salt"] as String, it["memoryKb"] as Long, it["passes"] as Long, it["lanes"] as Long, it["key"] as String)
        }
    }
}
