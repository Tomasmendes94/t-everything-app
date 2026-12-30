package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import javax.crypto.Cipher
import kotlinx.coroutines.launch

/** What the owner gave to approve one thing. It still has to be checked by the vault. */
internal sealed interface Proof {
    class Finger(val cipher: Cipher) : Proof
    class Password(val text: String) : Proof
}

/** Opens nothing: LOCKED when the vault was locked in the meantime. */
internal suspend fun Vault.prove(proof: Proof): VaultResult = when (proof) {
    is Proof.Finger -> prove(proof.cipher)
    is Proof.Password -> prove(proof.text)
}

/**
 * The fingerprint or the master password, for what is asked each time, also while the vault is open. [prompt] is what Android's own prompt says.
 * It is the last step of an approval, see [Step]. [byItself]: the prompt comes once without a tap.
 */
@Composable
internal fun Approve(
    vault: Vault,
    prompt: String,
    password: String,
    onPassword: (String) -> Unit,
    busy: Boolean,
    onProblem: (String?) -> Unit,
    byItself: Boolean = false,
    onProof: (Proof) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val screen = rememberCoroutineScope()
    var finger by kept("finger") { mutableStateOf(false) }
    var asked by kept("asked for the finger") { mutableStateOf(false) }
    // Of this screen: when it is turned, Android takes the prompt away.
    var asking by remember { mutableStateOf(false) }
    val busyNow by rememberUpdatedState(busy)

    suspend fun ask() {
        if (asking || busyNow) return
        asking = true
        onProblem(null)
        val cipher = vault.cipherToOpen()
        if (cipher == null) {
            finger = false
            onProblem("The fingerprints on this device were changed, so T needs your master password.")
        } else if (!busyNow) {
            val answer = context.askFinger(cipher, prompt, "Use master password")
            answer.cipher?.let { onProof(Proof.Finger(it)) } ?: onProblem(answer.problem)
        }
        asking = false
    }

    LaunchedEffect(Unit) {
        finger = vault.cipherToOpen() != null
        if (!finger || !byItself || asked) return@LaunchedEffect
        lifecycle.withResumed { }
        asked = true
        ask()
    }

    Text(if (finger) "5 · Decide, with your fingerprint or master password" else "5 · Decide", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val approve = { if (!asking && !busyNow && password.isNotEmpty()) onProof(Proof.Password(password)) }
    SecretField("Master password", password, onPassword, enabled = !busy && !asking, onDone = approve)
    if (finger) WorkButton("Approve with fingerprint", busy, enabled = !asking) { screen.launch { ask() } }
    WorkButton(if (finger) "Approve with master password" else "Approve", busy, password.isNotEmpty() && !asking, if (finger) Kind.SECOND else Kind.MAIN, approve)
}
