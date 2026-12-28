package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withResumed
import io.github.tomasmendes94.everything.core.data.Account
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.vault.RecoveryCode
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.VaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Shows [content] while the vault is open, and otherwise what it takes to open it. Works in any activity, and only there: Android's fingerprint
 * prompt needs one. All that [content] keeps with [kept] is dropped when the vault locks.
 */
@Composable
internal fun VaultGate(vault: Vault, account: Account, thisTime: ThisTime, onBack: () -> Unit, content: @Composable () -> Unit) = Safe(vault) {
    val state by vault.state.collectAsStateWithLifecycle()
    val kept = viewModel<Kept>()
    // Before anything below can ask for what was typed in the state before.
    kept.follow(vault.state)
    when (val now = state) {
        is VaultState.Open -> {
            val later by thisTime.later.collectAsStateWithLifecycle()
            if (now.needsPassword && !later) PasswordAfterCode(vault, onBack, onLater = { thisTime.later.value = true }) else content()
        }
        is VaultState.Locked -> Page("Passwords", onBack) { Unlock(vault, now.fingerprint, thisTime) }
        VaultState.None -> SetUp(vault, onBack)
        VaultState.Looking -> Page("Passwords", onBack) {
            Text("Looking for your vault…", style = MaterialTheme.typography.titleLarge)
            Detail("The first time on a device, this needs a connection.")
        }
        VaultState.SignedOut -> Page("Passwords", onBack) { SignIn(account) }
    }
}

/** A form of this module. */
@Composable
internal fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) = TScreen(title, Tint.Passwords, onBack) { SheetColumn { content() } }

@Composable
private fun SignIn(account: Account) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    Text("Sign in to T first: your vault syncs through your Google account.")
    Problem(problem)
    Button(onClick = { scope.launch { problem = if (account.signedInAgain(context)) null else "The sign-in did not work. Try again." } }) { Text("Sign in with Google") }
}

internal suspend fun Account.signedInAgain(activity: Context): Boolean = try {
    signIn(activity)
    true
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

/** The three ways in: fingerprint, master password, recovery code. A wrong try says only that it was wrong. */
@Composable
internal fun Unlock(vault: Vault, fingerprint: Boolean, thisTime: ThisTime) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = keptScope()
    val screen = rememberCoroutineScope()
    var password by kept("password") { mutableStateOf("") }
    var code by kept("code") { mutableStateOf("") }
    var byCode by kept("byCode") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var busy by kept("busy") { mutableStateOf(false) }

    suspend fun finger() {
        val cipher = vault.cipherToOpen()
        if (cipher == null) {
            problem = "The fingerprints on this device were changed, so T needs your master password once."
            return
        }
        val answer = context.askFinger(cipher, "Open your passwords", "Use master password")
        problem = answer.cipher?.let { vault.open(it).problem("The fingerprint did not open the vault. Use your master password.") } ?: answer.problem
    }

    fun open(work: suspend () -> VaultResult, wrong: String) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            problem = work().problem(wrong)
            busy = false
        }
    }

    // Not inside an if: when the fingerprints were changed, [fingerprint] becomes false on the way, and the reason still has to be shown.
    LaunchedEffect(Unit) {
        if (!fingerprint || byCode || thisTime.asked) return@LaunchedEffect
        // The vault may have been locked because the screen went off, and then nobody is looking.
        lifecycle.withResumed { }
        // Once by itself, and not again when you turn the device.
        thisTime.asked = true
        finger()
    }

    Text("Your passwords are locked", style = MaterialTheme.typography.titleLarge)
    if (byCode) {
        val open = {
            val read = RecoveryCode.read(code)
            if (read == null) problem = "There is a typing mistake in this code, or a part is missing."
            else open({ vault.open(read) }, "That is not the recovery code of your vault. Is there a newer sheet?")
        }
        Detail("Type the code from your recovery sheet. After that you choose a new master password.")
        PlainField("Recovery code", code, { code = it }, type = KeyboardType.Password, capitals = KeyboardCapitalization.Characters, singleLine = false)
        Problem(problem)
        WorkButton("Open", busy, code.isNotBlank(), open)
        TextButton(onClick = { byCode = false; problem = null }) { Text("Use the master password") }
    } else {
        val open = { open({ vault.open(password) }, "That is not your master password.") }
        SecretField("Master password", password, { password = it }, onDone = open)
        Problem(problem)
        WorkButton("Open", busy, password.isNotEmpty(), open)
        if (fingerprint) FilledTonalButton(onClick = { screen.launch { finger() } }, enabled = !busy) { Text("Use fingerprint") }
        TextButton(onClick = { byCode = true; problem = null }) { Text("Use the recovery code") }
    }
}

/** The recovery code opened the vault. */
@Composable
private fun PasswordAfterCode(vault: Vault, onBack: () -> Unit, onLater: () -> Unit) = Page("New master password", onBack) {
    val scope = keptScope()
    val new = kept("after code new") { NewPassword() }
    var problem by kept<MutableState<String?>>("after code problem") { mutableStateOf(null) }
    var offline by kept("after code offline") { mutableStateOf(false) }
    var busy by kept("after code busy") { mutableStateOf(false) }
    Text("The recovery code opened your vault. Now choose a new master password. The code on your sheet stays the same.")
    NewPasswordFields(new)
    Problem(problem)
    WorkButton("Save", busy, new.good) {
        busy = true
        scope.launch {
            val result = vault.changePassword(null, new.first)
            offline = result == VaultResult.NO_CONNECTION
            problem = result.newPasswordProblem()
            if (result == VaultResult.DONE) new.clear()
            busy = false
        }
    }
    // Without a connection it cannot be changed, and you may need a password now.
    if (offline) TextButton(onClick = { new.clear(); onLater() }, Modifier.fillMaxWidth()) { Text("Do this later") }
}

/** A new master password, typed twice. */
internal class NewPassword : Clearable {
    var first by mutableStateOf("")
    var second by mutableStateOf("")

    override fun clear() {
        first = ""
        second = ""
    }

    val good get() = Vault.longEnough(first) && first == second
}

@Composable
internal fun NewPasswordFields(new: NewPassword, label: String = "Master password") {
    Detail("A good one is four or five words that have nothing to do with each other, and that you use nowhere else. At least ${Vault.SHORTEST_PASSWORD} characters.")
    SecretField(label, new.first, { new.first = it }, supporting = "Too short".takeIf { new.first.isNotEmpty() && !Vault.longEnough(new.first) })
    SecretField("The same again", new.second, { new.second = it }, supporting = "Not the same yet".takeIf { new.second.isNotEmpty() && new.first != new.second }, onDone = {})
}
