package io.github.tomasmendes94.everything.core.vault

import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.util.Bytes
import org.json.JSONObject
import java.security.GeneralSecurityException
import javax.crypto.Cipher

// One login for a PC: for the web page of backend/share, or for the program that logs in for an agent (.claude/skills/logins). The only way out of the
// vault for a PC.

/**
 * What the QR code on that page says: "T1.", the ID under which the page waits, and the key that only this page can decrypt for. The ID is the hash of a
 * token that is not in the code, so who saw the code cannot fetch what is meant for the page.
 */
class PcCode private constructor(val id: String, private val key: HpkePublicKey) {
    override fun toString() = "PcCode"

    /** "No", for a program on the PC that waits for a login. As long as a login, so that the service in between cannot tell which it is. */
    fun refusal(): ForPc.Sealed = ForPc.Sealed(encrypt(checkNotNull(padded(JSONObject().put("refused", true)))))

    /** With HPKE (RFC 9180). Tink has no place for associated data, so what it is for is in `info`, which it needs just as exactly to open. */
    internal fun encrypt(plain: ByteArray): String {
        val keys = KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(key).withRandomId().makePrimary()).build()
        return keys.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java).encrypt(plain, info(id)).base64()
    }

    companion object {
        private val FORM = Regex("T1\\.([A-Za-z0-9_-]{43})\\.([A-Za-z0-9_-]{87})")

        internal val PARAMETERS: HpkeParameters = HpkeParameters.builder()
            .setKemId(HpkeParameters.KemId.DHKEM_P256_HKDF_SHA256).setKdfId(HpkeParameters.KdfId.HKDF_SHA256).setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .setVariant(HpkeParameters.Variant.NO_PREFIX).build()

        internal fun info(id: String) = label("T vault 1 to a PC", id)

        /** Null when it is anything else than a code of that page. */
        fun read(text: String): PcCode? {
            val (id, key) = FORM.matchEntire(text)?.destructured ?: return null
            // Only the one spelling of these bytes.
            if (listOf(id, key).any { it.unbase64().base64() != it }) return null
            return try {
                HybridConfig.register()
                // It also checks that the key is a point on the curve.
                PcCode(id, HpkePublicKey.create(PARAMETERS, Bytes.copyFrom(key.unbase64()), null))
            } catch (_: GeneralSecurityException) {
                null
            }
        }
    }
}

/** What came of [sealForPc]. */
sealed interface ForPc {
    /** Only the page can open it. */
    class Sealed internal constructor(val text: String) : ForPc

    /** DONE is not one of them. WRONG_SECRET: that was not the owner. */
    data class NotOpen(val why: VaultResult) : ForPc

    /** It is marked "Never send to a PC", on this device or on another one in the meantime. */
    data object Never : ForPc

    data object TooLong : ForPc
}

/**
 * Encrypts the [seen] login for the page with [code]: its [name], username and password, and nothing else of it. The owner proves who they are each
 * time, also when the vault is open: with the master [password], or see the other one.
 */
suspend fun Vault.sealForPc(seen: Saved, name: String, code: PcCode, password: String): ForPc = sealAfter(prove(password), seen, name, code)

/** With a [cipher] of [Vault.cipherToOpen], after the fingerprint. */
suspend fun Vault.sealForPc(seen: Saved, name: String, code: PcCode, cipher: Cipher): ForPc = sealAfter(prove(cipher), seen, name, code)

private fun Vault.sealAfter(proof: VaultResult, seen: Saved, name: String, code: PcCode): ForPc {
    if (proof != VaultResult.DONE) return ForPc.NotOpen(proof)
    // As it is now, and not as the screen had it. Empty when the vault was locked again.
    val saved = logins.value.firstOrNull { it.id == seen.id } ?: return ForPc.NotOpen(if (state.value is VaultState.Open) VaultResult.CHANGED_MEANWHILE else VaultResult.LOCKED)
    if (saved.versions.any { it.login?.neverToPc == true }) return ForPc.Never
    // With two versions, the owner has to choose first.
    val login = saved.versions.singleOrNull()?.login
    if (login == null || saved.current != seen.current) return ForPc.NotOpen(VaultResult.CHANGED_MEANWHILE)
    val plain = padded(name, login.username, login.password) ?: return ForPc.TooLong
    return ForPc.Sealed(code.encrypt(plain))
}

private const val SIZE = 2048
private const val LONGEST_NAME = 100

/** Always as long, so that the service in between cannot tell how long a password is. JSON may have spaces after it. Null when it does not fit. */
internal fun padded(name: String, username: String, password: String): ByteArray? =
    padded(JSONObject().put("title", name.take(LONGEST_NAME)).put("username", username).put("password", password))

private fun padded(what: JSONObject): ByteArray? {
    val plain = what.toString().toByteArray()
    return if (plain.size > SIZE) null else plain + ByteArray(SIZE - plain.size) { ' '.code.toByte() }
}
