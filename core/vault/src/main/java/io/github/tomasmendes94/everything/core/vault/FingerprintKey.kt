package io.github.tomasmendes94.everything.core.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A key in the phone's security chip that only works right after a fingerprint, for one use. The caller shows the prompt for the cipher. */
internal interface FingerprintKey {
    /** With a new key. Null when this phone cannot make one, for example because no fingerprint is set up. */
    fun toEncrypt(): Cipher?

    /** Null when the key is not usable any more, for example because a fingerprint was added. */
    fun toDecrypt(iv: ByteArray): Cipher?

    fun delete()
}

internal class KeystoreFingerprintKey(private val alias: String = "vault") : FingerprintKey {
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    override fun toEncrypt(): Cipher? = usable {
        val key = try {
            make(strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            make(strongBox = false)
        }
        Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun toDecrypt(iv: ByteArray): Cipher? = usable {
        val key = store.getKey(alias, null) as SecretKey? ?: return null
        Cipher.getInstance(AES_GCM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    override fun delete() {
        usable { store.deleteEntry(alias) }
    }

    private fun make(strongBox: Boolean): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                // For every use, and never the PIN: a thief may have seen it.
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .setIsStrongBoxBacked(strongBox)
                .build(),
        )
        generateKey()
    }

    /** Keystores fail in many ways, and the master password works in all of them. */
    private inline fun <T> usable(use: () -> T): T? = try {
        use()
    } catch (_: KeyPermanentlyInvalidatedException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    }

    private companion object {
        const val AES_GCM = "AES/GCM/NoPadding"
    }
}
