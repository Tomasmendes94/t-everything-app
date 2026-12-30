package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Account
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.vault.RecoveryCode
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.autofill.AutofillSettings
import io.github.tomasmendes94.everything.feature.passwords.passkeys.PasskeySettings
import kotlinx.coroutines.launch

@Composable
internal fun PasswordSettingsScreen(
    vault: Vault,
    onPassword: () -> Unit,
    onCode: () -> Unit,
    onTakeOut: () -> Unit,
    onBackup: () -> Unit,
    onImport: () -> Unit,
    agents: @Composable () -> Unit,
    onLock: () -> Unit,
    onBack: () -> Unit,
) = Page("Password settings", onBack) {
    val devices by vault.devices.collectAsStateWithLifecycle()
    val backupAt by vault.backupAt.collectAsStateWithLifecycle()
    Section("Opening the vault") {
        Rule()
        FingerprintSwitch(vault)
        Rule()
        LabeledRow("Master password") { LinkButton("Change", onPassword, goes = false) }
        Rule()
        LabeledRow("Recovery sheet", supporting = "Lost it, or somebody saw it? Make a new one, and the old one stops working.") { LinkButton("Make new", onCode, goes = false) }
        Rule()
        LabeledRow("Locks by itself", supporting = "After five minutes without use, and when the screen goes off") { LinkButton("Lock now", onLock, goes = false) }
    }
    AutofillSettings()
    PasskeySettings()
    agents()
    Section("Files") {
        Rule()
        LabeledRow("Backup", supporting = if (backupAt == 0L) "None yet" else "Last one on ${date(backupAt)}") { LinkButton("Make", onBackup, goes = false) }
        Rule()
        LabeledRow("Import", supporting = "From a backup, a KeePass file or a CSV file of another password manager") { LinkButton("Choose", onImport, goes = false) }
    }
    // Last, away from what you do more often.
    Section("Devices") {
        devices.sortedByDescending { it.at }.forEach { device ->
            Rule()
            LabeledRow(device.name, supporting = if (device.thisOne) "This device" else "Last opened around ${date(device.at)}") {}
        }
        if (devices.isEmpty()) Detail("T has not heard from the cloud yet.")
        Rule()
    }
    Detail("Did you lose a device?")
    DangerButton(onTakeOut, Wide) { Text("Take out the other devices") }
}

/** A part of the settings, with its rows between lines. */
@Composable
internal fun Section(title: String, content: @Composable () -> Unit) = Column {
    SectionHeader(title)
    content()
}

@Composable
private fun FingerprintSwitch(vault: Vault) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by kept<MutableState<Boolean?>>("finger") { mutableStateOf(null) }
    var problem by kept<MutableState<String?>>("finger problem") { mutableStateOf(null) }
    LaunchedEffect(Unit) { on = vault.cipherToOpen() != null }
    LabeledRow("Fingerprint", supporting = "On this device. T never accepts the PIN of the device instead.") {
        Switch(
            on == true, enabled = on != null, modifier = Modifier.semantics { contentDescription = "Fingerprint" },
            onCheckedChange = { wanted ->
                scope.launch {
                    problem = if (wanted) context.switchFingerprintOn(vault) else vault.removeFingerprint().problem()
                    on = vault.cipherToOpen() != null
                }
            },
        )
    }
    Problem(problem)
}

@Composable
internal fun MasterPasswordScreen(vault: Vault, onBack: () -> Unit) = Page("Change master password", onBack) {
    val scope = keptScope()
    var now by kept("now") { mutableStateOf("") }
    val new = kept("new") { NewPassword() }
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var unsure by kept("unsure") { mutableStateOf(false) }
    var done by kept("done") { mutableStateOf(false) }
    if (done) {
        Text("Your master password is changed. Your other devices ask for the new one the next time that you type it there.")
        Detail("A backup file from before still opens with the old one. The recovery sheet stays the same.")
        return@Page
    }
    SecretField("Master password now", now, { now = it })
    NewPasswordFields(new, "New master password")
    Problem(problem)
    WorkButton("Save", busy, now.isNotEmpty() && new.good) {
        busy = true
        scope.launch {
            val result = vault.changePassword(now, new.first)
            unsure = unsure || result == VaultResult.NO_CONNECTION
            problem = result.newPasswordProblem(if (unsure) "The first one is not your master password now. The new one may work already: try to type that one there." else "The first one is not your master password.")
            done = result == VaultResult.DONE
            busy = false
        }
    }
}

@Composable
internal fun NewCodeScreen(vault: Vault, onBack: () -> Unit) = Page("New recovery sheet", onBack) {
    val scope = keptScope()
    var code by kept<MutableState<RecoveryCode?>>("code") { mutableStateOf(null) }
    var password by kept("password") { mutableStateOf("") }
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var done by kept("done") { mutableStateOf(false) }
    val confirmed = code
    if (done) {
        Text("The new sheet works from now on. Destroy the old ones: they open nothing any more, but it is easy to mix them up.")
    } else if (confirmed == null) {
        Detail("Your old sheet works until the last step here.")
        NewSheet("Next", busy = false, problem = null) { code = it }
    } else {
        Text("Type your master password to switch to the new sheet.")
        SecretField("Master password", password, { password = it })
        Problem(problem)
        WorkButton("Switch to the new sheet", busy, password.isNotEmpty()) {
            busy = true
            scope.launch {
                val result = vault.changeRecoveryCode(password, confirmed)
                problem = if (result == VaultResult.NO_CONNECTION) UNSURE else result.problem()
                done = result == VaultResult.DONE
                busy = false
            }
        }
    }
}

/** The answer of the cloud can get lost after it did the work. */
private const val UNSURE = "T got no answer from the cloud, so it is not sure which sheet works now. Keep both, and do this again when you have a connection."

@Composable
internal fun TakeOutScreen(vault: Vault, account: Account, onBack: () -> Unit) = Page("Take out the other devices", onBack) {
    val context = LocalContext.current
    val scope = keptScope()
    var started by kept("started") { mutableStateOf(false) }
    var code by kept<MutableState<RecoveryCode?>>("code") { mutableStateOf(null) }
    var password by kept("password") { mutableStateOf("") }
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var done by kept("done") { mutableStateOf(false) }
    val confirmed = code
    when {
        done -> {
            Text("The other devices are out. The ones that you still have can come back: sign in to T there, and type your master password.")
            Text("Did you lose a device? What was on it is still there, locked. To be safe, change the passwords of your important accounts now.")
            Detail("Destroy the old recovery sheets. The fingerprint is off on this device: you can turn it on again in the settings.")
        }
        !started -> {
            Text("Every device but this one is signed out of T, and your passwords get a new key. A lost device then gets nothing new any more, but it keeps what it already had, locked. Your own devices come back when you sign in there again and type your master password.")
            Text("You will get a new recovery sheet, and T signs you in to Google again.")
            SecondButton(onClick = { started = true }, Wide) { Text("Start") }
        }
        confirmed == null -> {
            Detail("Nothing changes until the last step.")
            NewSheet("Next", busy = false, problem = null) { code = it }
        }
        else -> {
            Text("Last step: type your master password, and sign in to Google once more.")
            SecretField("Master password", password, { password = it })
            Problem(problem)
            WorkButton("Sign in and take them out", busy, password.isNotEmpty(), Kind.RED) {
                busy = true
                scope.launch {
                    if (!account.signedInAgain(context)) problem = "The sign-in did not work. Nothing was changed."
                    else {
                        val result = vault.takeOutOthers(password, confirmed)
                        problem = if (result == VaultResult.NO_CONNECTION) UNSURE else result.problem()
                        done = result == VaultResult.DONE
                    }
                    busy = false
                }
            }
        }
    }
}
