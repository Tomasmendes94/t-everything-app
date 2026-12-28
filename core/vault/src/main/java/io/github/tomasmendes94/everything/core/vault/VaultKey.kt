package io.github.tomasmendes94.everything.core.vault

import com.google.crypto.tink.subtle.AesGcmJce
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64

/**
 * A key of 32 bytes for AES-256-GCM. What it encrypts is bound to what it is for (`what`, see [label]): the cloud cannot pass one thing
 * off as another. Tink makes a new random nonce each time.
 */
internal class VaultKey(val bytes: ByteArray) {
    private val aead = AesGcmJce(bytes)

    fun encrypt(plain: ByteArray, vararg what: String): String = aead.encrypt(plain, label(*what)).base64()

    /** Null when it was not made with this key for exactly this, or was altered. */
    fun decrypt(encrypted: String, vararg what: String): ByteArray? = try {
        aead.decrypt(encrypted.unbase64(), label(*what))
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) { // not base64
        null
    }

    companion object {
        const val SIZE = 32

        fun random() = VaultKey(randomBytes(SIZE))
    }
}

/** With the length before each part, so that two different lists never give the same bytes. */
internal fun label(vararg parts: String): ByteArray = parts.joinToString("") { "${it.length}:$it" }.toByteArray()

private val random = SecureRandom()

internal fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

/** For vaults, devices, records and versions. */
internal fun randomId() = randomBytes(16).joinToString("") { "%02x".format(it) }

internal fun ByteArray.base64(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

internal fun String.unbase64(): ByteArray = Base64.getUrlDecoder().decode(this)
