package io.github.tomasmendes94.everything.feature.passwords.passkeys

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.credentials.CredentialManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.autofill.Autofill
import io.github.tomasmendes94.everything.feature.passwords.autofill.TwoVersions
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_UNLOCKED
import io.github.tomasmendes94.everything.feature.passwords.autofill.WhichLogin
import io.github.tomasmendes94.everything.feature.passwords.autofill.keep
import io.github.tomasmendes94.everything.feature.passwords.autofill.open
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.ui.Approve
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.Problem
import io.github.tomasmendes94.everything.feature.passwords.ui.Proof
import io.github.tomasmendes94.everything.feature.passwords.ui.Section
import io.github.tomasmendes94.everything.feature.passwords.ui.Step
import io.github.tomasmendes94.everything.feature.passwords.ui.Wide
import io.github.tomasmendes94.everything.feature.passwords.ui.date
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptScope
import io.github.tomasmendes94.everything.feature.passwords.ui.problem
import io.github.tomasmendes94.everything.feature.passwords.ui.prove
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The first two steps: the app, or the browser, and the site. */
@Composable
private fun Who(good: Verdict.Good) = Column {
    Step(1, "Who asks") {
        Text(good.app?.name ?: "A page in your browser", style = MaterialTheme.typography.titleMedium)
        if (good.app != null) Detail("In the app ${good.app.name} (${good.app.app.packageName}), which ${good.rpId} says is its own.")
    }
    Step(2, "Where") { Text(good.rpId, style = MonoText.copy(fontWeight = FontWeight.Bold)) }
}

@Composable
private fun Account(name: String, detail: String?) = Step(3, "Which login") {
    Text(name, style = MaterialTheme.typography.titleMedium)
    if (detail != null) Detail(detail)
}

/** The passkey is in the vault before the site hears of it. [onFailed]: it could not be saved, and the owner gave up. */
@Composable
internal fun CreateScreen(
    vault: Vault,
    autofill: Autofill,
    good: Verdict.Good,
    options: CreateOptions,
    clientDataHash: ByteArray?,
    onMade: (String) -> Unit,
    onExcluded: () -> Unit,
    onFailed: () -> Unit,
    onCancel: () -> Unit,
) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var looked by kept("looked") { mutableStateOf(false) }
    var chosen by kept<MutableState<String?>>("chosen") { mutableStateOf(null) }
    var password by kept("password") { mutableStateOf("") }
    var busy by kept("busy") { mutableStateOf(false) }
    var failed by kept("failed") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    LaunchedEffect(Unit) {
        // First the news: the other device may have one already.
        if (!looked) autofill.sync(WHEN_UNLOCKED)
        looked = true
    }
    // While it is being saved there is no way back.
    val back = { if (!busy) if (failed) onFailed() else onCancel() }
    BackHandler(onBack = back)

    Page("New passkey", back) {
        Who(good)
        if (!looked) {
            Text("One moment…")
            return@Page
        }
        val known = if (busy) null else logins.passkeysOf(good.rpId).firstOrNull { options.excludes(it.passkey) }
        if (known != null) {
            Text("T already has a passkey for this account: ${known.user}, in “${known.login.name}”. So the site does not want another one.")
            PrimaryButton(onExcluded, Wide) { Text("OK") }
            return@Page
        }
        val here = logins.loginsOf(good.rpId)
        val home = homeOf(here, options.userName)
        Account(options.userName.ifBlank { "An account without a name" }, options.displayName.takeIf { it.isNotBlank() && it != options.userName })
        val places = here.mapNotNull { saved -> saved.versions.singleOrNull()?.login?.let { saved to it } }
        if (home == null) {
            TwoVersions(here.filter { it.versions.size > 1 })
            if (places.isNotEmpty()) WhichLogin(places, chosen, "Keep it in") { if (!busy) chosen = it }
        }
        val into = home?.versions?.single()?.login ?: places.firstOrNull { it.first.id == chosen }?.second
        Note(Tone.Navy, if (into == null) "T makes a new login for it." else "T keeps the passkey in your login “${into.name}”.", title = "4 · What happens")
        Problem(problem)
        Approve(vault, "Make a passkey for ${good.rpId}", password, { password = it }, busy, { problem = it }) { proof: Proof ->
            if (busy) return@Approve
            busy = true
            problem = null
            scope.launch {
                val proven = vault.prove(proof)
                if (proven != VaultResult.DONE) problem = proven.problem("That was not right, so nothing was made. Type your master password.")
                else {
                    // As it is now: another device's change can have come in while Android asked for the finger.
                    val now = vault.logins.value
                    if (now.passkeysOf(good.rpId).any { options.excludes(it.passkey) }) {
                        busy = false
                        return@launch
                    }
                    val places = now.loginsOf(good.rpId)
                    val seen = homeOf(places, options.userName) ?: (chosen ?: home?.id)?.let { id -> places.firstOrNull { it.id == id } }
                    val new = withContext(Dispatchers.Default) {
                        options.make(good.rpId, ClientData.of(ClientData.CREATE, options.challenge, good, clientDataHash), System.currentTimeMillis())
                    }
                    val login = seen?.versions?.singleOrNull()?.login
                    problem = if (seen != null && login == null) VaultResult.CHANGED_MEANWHILE.problem()
                    else vault.keep(seen, login?.copy(passkeys = login.passkeys + new.passkey) ?: newLogin(good.rpId, new.passkey))
                    failed = problem != null
                    if (problem == null) return@launch onMade(new.answer)
                }
                busy = false
            }
        }
        QuietButton("Cancel", back, Wide, enabled = !busy)
    }
}

@Composable
internal fun UseScreen(
    vault: Vault,
    good: Verdict.Good,
    options: GetOptions,
    id: String,
    clientDataHash: ByteArray?,
    onSigned: (String) -> Unit,
    onFailed: () -> Unit,
    onCancel: () -> Unit,
) = Page("Sign in with a passkey", onCancel) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var password by kept("password") { mutableStateOf("") }
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    Who(good)
    val found = remember(logins) { logins.passkeysOf(good.rpId).firstOrNull { it.passkey.credentialId == id && options.allows(it.passkey) } }
    if (found == null) {
        Text("T does not have this passkey any more, or the site does not take it now.")
        PrimaryButton(onFailed, Wide) { Text("Close") }
        return@Page
    }
    Account(found.user, listOfNotNull(found.login.name.takeIf { it != found.user && it != good.rpId }, "Passkey of ${date(found.passkey.createdAt)}").joinToString(" · "))
    Note(Tone.Navy, "T signs you in to ${good.rpId} with this passkey.", title = "4 · What happens")
    Problem(problem)
    // You chose it in Android's list a moment ago, so the prompt can come at once. It names both too.
    Approve(vault, "Sign in to ${good.rpId} as ${found.user}", password, { password = it }, busy, { problem = it }, byItself = true) { proof ->
        if (busy) return@Approve
        busy = true
        problem = null
        scope.launch {
            when (val signed = vault.signIn(proof, good.rpId, id, options, ClientData.of(ClientData.GET, options.challenge, good, clientDataHash))) {
                is Signed.Answer -> return@launch onSigned(signed.json)
                is Signed.No -> problem = signed.why.problem("That was not right. Type your master password.")
                Signed.Gone -> problem = "This passkey is not in T any more."
                Signed.Damaged -> problem = "The key of this passkey is damaged, so it cannot be used."
            }
            busy = false
        }
    }
    QuietButton("Cancel", onCancel, Wide)
}

/** Whether Android asks T for passkeys. Nothing below Android 14, where it cannot. */
@Composable
internal fun PasskeySettings() {
    if (Build.VERSION.SDK_INT < 34) return
    val context = LocalContext.current
    var on by remember { mutableStateOf<Boolean?>(null) }
    // Again after you come back from the settings.
    LifecycleResumeEffect(Unit) {
        on = context.givesPasskeys()
        onPauseOrDispose { }
    }
    on?.let { now ->
        Section("Passkeys") {
            Rule()
            StatusRow(
                now, "T makes and keeps passkeys", "Not switched on in Android’s settings",
                { context.open(Intent(Settings.ACTION_CREDENTIAL_PROVIDER, "package:${context.packageName}".toUri())) }, "For sites in browsers that T knows, and for apps",
            )
        }
    }
}

/** Null when this device has no such thing. */
@RequiresApi(34)
private fun Context.givesPasskeys(): Boolean? = try {
    getSystemService(CredentialManager::class.java)?.isEnabledCredentialProviderService(ComponentName(this, TCredentialService::class.java))
} catch (_: RuntimeException) {
    null
}
