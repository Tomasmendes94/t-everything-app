package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.domain.BackupResult
import io.github.tomasmendes94.everything.feature.passwords.domain.Place
import io.github.tomasmendes94.everything.feature.passwords.domain.writeBackup
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BackupScreen(vault: Vault, onBack: () -> Unit) = Page("Backup", onBack) {
    val files = LocalContext.current.contentResolver
    val scope = keptScope()
    val backupAt by vault.backupAt.collectAsStateWithLifecycle()
    var password by kept("password") { mutableStateOf("") }
    var checked by kept<MutableState<String?>>("checked") { mutableStateOf(null) }
    var busy by kept("busy") { mutableStateOf(false) }
    // The file picker can only be opened by the screen as it is now: it may have been turned while the password was checked.
    var pick by kept("pick") { mutableStateOf(false) }
    // A lock does not stop it, so another one has to wait.
    var writing by keptThroughLock("writing") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    // How it ended is still news when the vault locked in the meantime. It names nothing that is in there.
    var failed by keptThroughLock<MutableState<String?>>("failed") { mutableStateOf(null) }
    var done by keptThroughLock<MutableState<String?>>("done") { mutableStateOf(null) }

    val choose = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { place ->
        val secret = checked
        checked = null
        if (place == null) busy = false
        else scope.launch {
            writing = true
            // To the end, also when you leave this screen: half a backup is none.
            withContext(NonCancellable) {
                // Now, and only now: it can be locked at any moment, and then the list is empty. Of a login with two versions, both go in.
                val now = vault.logins.value
                val logins = now.takeIf { vault.state.value is VaultState.Open }?.flatMap { saved -> saved.versions.mapNotNull { it.login } }
                when (withContext(Dispatchers.IO) { writeBackup(files.place(place), logins, secret) }) {
                    BackupResult.WRITTEN -> {
                        val told = vault.backupMade() == VaultResult.DONE
                        done = "The backup is written, and T read it back: ${count(logins.orEmpty().size, "login")}." +
                            if (told) "" else " The vault was locked in the meantime, so T does not remember this and can still ask for a backup."
                    }
                    BackupResult.LOCKED -> failed = "The vault was locked while you chose the place, so T made no backup. A file that was there already is still the same."
                    BackupResult.NO_LOGINS -> failed = NO_LOGINS
                    BackupResult.FAILED -> failed = "The file could not be written there, or what came back was not the same. Choose another place."
                }
            }
            writing = false
            password = ""
            busy = false
        }
    }
    LaunchedEffect(pick) {
        if (pick) {
            pick = false
            choose.launch("T passwords ${LocalDate.now()}.kdbx")
        }
    }

    val finished = done
    if (finished != null) {
        Text(finished)
        Text("It opens with the master password that you have now, also when you change that later. T can import it, and so can apps for KeePass files.")
        Detail("Is it still on this device? Then copy it to another place, such as a USB stick.")
        return@Page
    }
    Text("All your logins in one encrypted file, for when you cannot get at your Google account. Keep it outside Google and outside this device, for example on a USB stick.")
    Detail(if (backupAt == 0L) "There is no backup yet." else "The last one is from ${date(backupAt)}.")
    val next = {
        busy = true
        problem = null
        failed = null
        scope.launch {
            // Opening the vault once more is how to check a password.
            problem = vault.open(password).problem() ?: NO_LOGINS.takeIf { vault.logins.value.isEmpty() }
            if (problem == null) {
                checked = password
                pick = true
            } else busy = false
        }
        Unit
    }
    SecretField("Master password", password, { password = it }, onDone = { if (!busy && !writing && password.isNotEmpty()) next() })
    Problem(problem ?: failed)
    WorkButton("Choose a place", busy || writing, password.isNotEmpty(), onClick = next)
}

private const val NO_LOGINS = "There are no logins in your vault, so there is nothing to back up."

private fun ContentResolver.place(uri: Uri) = object : Place {
    override fun read() = openInputStream(uri)?.use { it.readBytes() }

    override fun isEmpty() = openInputStream(uri)?.use { it.read() == -1 } == true

    // It empties the file.
    override fun open() = openOutputStream(uri, "wt") ?: throw IOException()

    override fun delete() {
        delete(uri)
    }
}

/** False when the place does not allow it. */
internal fun ContentResolver.delete(file: Uri): Boolean = try {
    DocumentsContract.deleteDocument(this, file)
} catch (_: Exception) { // each app with files fails in its own way
    false
}
