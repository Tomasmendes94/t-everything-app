package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import io.github.tomasmendes94.everything.core.vault.Vault
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** This device has a fingerprint, or something else that Android calls as strong. */
internal fun Context.hasFingerprint() =
    getSystemService(BiometricManager::class.java).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

/** [cipher] works once. Without it: [problem], or null when you chose not to. */
internal class FingerAnswer(val cipher: Cipher?, val problem: String? = null)

/** Android's own prompt, for the [cipher] of the vault. Never with the PIN of the device. The context has to be an activity that is on the screen. */
internal suspend fun Context.askFinger(cipher: Cipher, title: String, otherwise: String): FingerAnswer = suspendCancellableCoroutine { waiting ->
    fun answer(answer: FingerAnswer) {
        if (waiting.isActive) waiting.resume(answer)
    }
    val stop = CancellationSignal()
    waiting.invokeOnCancellation { stop.cancel() }
    BiometricPrompt.Builder(this)
        .setTitle(title)
        .setAllowedAuthenticators(BIOMETRIC_STRONG)
        .setConfirmationRequired(false)
        .setNegativeButton(otherwise, mainExecutor) { _, _ -> answer(FingerAnswer(null)) }
        .build()
        .authenticate(
            BiometricPrompt.CryptoObject(cipher), stop, mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = answer(FingerAnswer(result.cryptoObject?.cipher))

                // A finger that Android does not know is not the end: the prompt says so itself, and waits for another try.
                override fun onAuthenticationError(code: Int, text: CharSequence) = answer(
                    FingerAnswer(null, text.toString().takeIf { code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED }),
                )
            },
        )
}

/** Null when it is on now, otherwise why not. */
internal suspend fun Context.switchFingerprintOn(vault: Vault): String? {
    val cipher = vault.cipherToAddFingerprint() ?: return "T found no fingerprint on this device that is safe enough. You add one in Android’s settings."
    val answer = askFinger(cipher, "Open T’s passwords with your fingerprint", "Cancel")
    val ready = answer.cipher ?: return answer.problem ?: "The fingerprint is still off."
    return vault.addFingerprint(ready).problem("That did not work. Try again.")
}
