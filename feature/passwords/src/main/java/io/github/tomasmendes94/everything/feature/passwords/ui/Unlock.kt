package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withResumed
import io.github.tomasmendes94.everything.core.data.Account
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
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
            Text("Looking for your vault…", style = MaterialTheme.typography.headlineSmall)
            Detail("The first time on a device, this needs a connection.")
        }
        VaultState.SignedOut -> Page("Passwords", onBack) { SignIn(account) }
    }
}

/** A form of this module. It is at least as high as the screen, so what comes after [ToBottom] is at the bottom when there is room. */
@Composable
internal fun Page(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    snackbar: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) = TScreen(title, onBack, actions = actions, snackbar = snackbar) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().heightIn(min = height).padding(horizontal = GUTTER, vertical = 16.dp),
                Arrangement.spacedBy(12.dp), content = content,
            )
        }
    }
}

@Composable
internal fun ColumnScope.ToBottom() = Box(Modifier.weight(1f))

@Composable
private fun SignIn(account: Account) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    Text("Sign in to T first: your vault syncs through your Google account.")
    Problem(problem)
    PrimaryButton(onClick = { scope.launch { problem = if (account.signedInAgain(context)) null else "The sign-in did not work. Try again." } }, Wide) { Text("Sign in with Google") }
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

    Box(Modifier.size(52.dp).background(Tone.Navy.soft, MaterialTheme.shapes.medium), Alignment.Center) { TIcon(TIcons.Lock, null, tint = Tone.Navy.ink) }
    Text("Your passwords are locked", style = MaterialTheme.typography.headlineSmall)
    if (byCode) {
        val open = {
            val read = RecoveryCode.read(code)
            if (read == null) problem = "There is a typing mistake in this code, or a part is missing."
            else open({ vault.open(read) }, "That is not the recovery code of your vault. Is there a newer sheet?")
        }
        Detail("Type the code from your recovery sheet. After that you choose a new master password.")
        PlainField("Recovery code", code, { code = it }, type = KeyboardType.Password, capitals = KeyboardCapitalization.Characters, singleLine = false, style = MonoText)
        Problem(problem)
        WorkButton("Open", busy, code.isNotBlank(), onClick = open)
        QuietButton("Use the master password", { byCode = false; problem = null }, Wide)
    } else {
        val open = { open({ vault.open(password) }, "That is not your master password.") }
        Detail(if (fingerprint) "Unlock them with your fingerprint or master password. T never uses the PIN of the device." else "Unlock them with your master password. T never uses the PIN of the device.")
        SecretField("Master password", password, { password = it }, placeholder = "Enter master password", onDone = open)
        Problem(problem)
        if (fingerprint) PrimaryButton(onClick = { screen.launch { finger() } }, Wide, enabled = !busy) { Text("Unlock with fingerprint") }
        WorkButton(if (fingerprint) "Unlock with password" else "Open", busy, password.isNotEmpty(), if (fingerprint) Kind.SECOND else Kind.MAIN, open)
        QuietButton("Use the recovery code", { byCode = true; problem = null }, Wide)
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
    if (offline) QuietButton("Do this later", { new.clear(); onLater() }, Wide)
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
