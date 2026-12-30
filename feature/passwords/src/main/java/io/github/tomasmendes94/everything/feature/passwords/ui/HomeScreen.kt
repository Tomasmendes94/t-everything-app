package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.Memory
import io.github.tomasmendes94.everything.feature.passwords.domain.host
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.search
import io.github.tomasmendes94.everything.feature.passwords.domain.shown
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(
    vault: Vault,
    memory: Memory,
    onLogin: (String) -> Unit,
    onNew: () -> Unit,
    onPc: () -> Unit,
    onImport: () -> Unit,
    onBackup: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    var query by kept("query") { mutableStateOf("") }
    val found = remember(logins, query) { logins.search(query) }
    val snackbar = remember { SnackbarHostState() }
    val copy = copying(snackbar)
    TScreen(
        "Passwords", onBack, snackbar = snackbar,
        actions = {
            if (logins.isNotEmpty()) IconAction(TIcons.Computer, "Send to a PC", onPc)
            IconAction(TIcons.Add, "New login", onNew)
            IconAction(TIcons.Settings, "Password settings", onSettings)
        },
        header = { if (logins.isNotEmpty()) AboveList { SearchField(query) { query = it } } },
    ) {
        ListOfLogins {
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Notes(vault, memory, onBackup) } }
            if (found.isNotEmpty()) item { Count(vault, found.size) }
            items(found, key = { it.id }) { saved ->
                val login = saved.shown
                LoginRow(
                    saved, login.sites.firstOrNull()?.let(::host).orEmpty(), onClick = { onLogin(saved.id) },
                    more = listOfNotNull("Never to a PC".takeIf { login.neverToPc }, "Passkey".takeIf { login.passkeys.isNotEmpty() }),
                ) {
                    // With two versions you first choose one.
                    val password = saved.versions.singleOrNull()?.login?.password.orEmpty()
                    if (password.isNotEmpty()) CopyButton("password of ${login.name}") { copy(password) }
                }
            }
            item {
                when {
                    logins.isEmpty() -> Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                        Text("No logins yet", style = MaterialTheme.typography.headlineSmall)
                        Detail("Add one, or bring them all from another password manager or a backup.")
                        PrimaryButton(onNew, Wide) { Text("New login") }
                        SecondButton(onImport, Wide) { Text("Import a file") }
                    }
                    found.isEmpty() -> Detail("Nothing found")
                }
            }
        }
    }
}

@Composable
private fun Count(vault: Vault, number: Int) {
    val state by vault.state.collectAsStateWithLifecycle()
    val warnings by vault.warnings.collectAsStateWithLifecycle()
    val synced = (state as? VaultState.Open)?.checked == true && warnings.isEmpty()
    Text(
        count(number, "login") + if (synced) " · Synced" else "", Modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What you should know before you use the list. */
@Composable
private fun Notes(vault: Vault, memory: Memory, onBackup: () -> Unit) {
    val state by vault.state.collectAsStateWithLifecycle()
    val warnings by vault.warnings.collectAsStateWithLifecycle()
    val times by memory.times.collectAsStateWithLifecycle()
    val scope = keptScope()
    val open = state as? VaultState.Open ?: return
    FingerprintOffer(vault, memory)
    warnings.forEach { warning -> Note(warning.title, warning.explained, "OK") { scope.launch { vault.dismiss(warning) } } }
    if (open.unreadable > 0) Note(
        "T cannot read ${count(open.unreadable, "record")} in the cloud",
        "A newer version of T may have written them, or something is wrong with them. T leaves them alone. Update T on this device and look again.",
    )
    if (times.isDue()) Note("Time for a backup", "${times.lastText()}. A backup is one encrypted file that you keep outside Google.", "Make a backup", onBackup)
    if (!open.checked) Detail("T could not look for changes of your other devices yet, so something here can be old.")
}

@Composable
private fun Note(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) = Notice(Tone.Warn, title) {
    Text(text)
    if (action != null) LinkButton(action, onAction, goes = false)
}

@Composable
private fun FingerprintOffer(vault: Vault, memory: Memory) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offered by kept("offer") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("offer problem") { mutableStateOf(null) }
    LaunchedEffect(Unit) { offered = !memory.noFingerprint && context.hasFingerprint() && vault.cipherToOpen() == null }
    if (offered) Notice(Tone.Navy, "Open with your fingerprint?") {
        Text("You will need the master password less often. Do not forget it: T asks for it when the fingerprints on this device change.")
        Problem(problem)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkButton("Turn on", {
                scope.launch {
                    problem = context.switchFingerprintOn(vault)
                    if (problem == null) offered = false
                }
            }, goes = false)
            QuietButton("Not now", {
                memory.noFingerprint = true
                offered = false
            })
        }
    }
}
