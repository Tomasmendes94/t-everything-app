package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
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
    TScreen(
        "Passwords", Tint.Passwords, onBack,
        actions = {
            IconButton(onNew) { Icon(Icons.Default.Add, contentDescription = "New login") }
            IconButton(onSettings) { Icon(Icons.Default.Settings, contentDescription = "Password settings") }
        },
        header = {
            if (logins.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Alignment.TopCenter) {
                PlainField(
                    "Search", query, { query = it }, Modifier.widthIn(max = FORM_WIDTH),
                    trailing = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear") } },
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Notes(vault, memory, onBackup) } }
                if (logins.isNotEmpty()) item { FilledTonalButton(onPc, Modifier.padding(bottom = 8.dp)) { Text("Send to a PC") } }
                itemsIndexed(found, key = { _, saved -> saved.id }) { i, saved ->
                    val login = saved.shown
                    GroupRow(groupShape(i, found.size), onClick = { onLogin(saved.id) }) {
                        Letter(login.name)
                        TwoLines(login.name, listOf(login.username, login.sites.firstOrNull()?.let(::host).orEmpty()).filter { it.isNotBlank() && it != login.name }.distinct().joinToString(" · ").ifEmpty { null })
                        if (saved.versions.size > 1) Tag("Two versions", Tone.Amber)
                    }
                }
                item {
                    when {
                        logins.isEmpty() -> Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                            Text("No logins yet", style = MaterialTheme.typography.titleLarge)
                            Detail("Add one, or bring them all from another password manager or a backup.")
                            Button(onNew) { Text("New login") }
                            TextButton(onImport) { Text("Import a file") }
                        }
                        found.isEmpty() -> Detail("Nothing found")
                    }
                }
            }
        }
    }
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
private fun Note(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) = Tile(Modifier.fillMaxWidth(), color = Tone.Amber.soft) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(text, style = MaterialTheme.typography.bodyMedium)
    if (action != null) TextButton(onAction) { Text(action) }
}

@Composable
private fun FingerprintOffer(vault: Vault, memory: Memory) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offered by kept("offer") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("offer problem") { mutableStateOf(null) }
    LaunchedEffect(Unit) { offered = !memory.noFingerprint && context.hasFingerprint() && vault.cipherToOpen() == null }
    if (offered) Tile(Modifier.fillMaxWidth()) {
        Text("Open with your fingerprint?", style = MaterialTheme.typography.titleMedium)
        Text("You will need the master password less often. Do not forget it: T asks for it when the fingerprints on this device change.", style = MaterialTheme.typography.bodyMedium)
        Problem(problem)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                scope.launch {
                    problem = context.switchFingerprintOn(vault)
                    if (problem == null) offered = false
                }
            }) { Text("Turn on") }
            TextButton(onClick = {
                memory.noFingerprint = true
                offered = false
            }) { Text("Not now") }
        }
    }
}
