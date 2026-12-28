package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.domain.host
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import kotlinx.coroutines.launch

@Composable
internal fun LoginScreen(vault: Vault, id: String, onEdit: () -> Unit, onBack: () -> Unit) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    val saved = logins.firstOrNull { it.id == id }
    val login = saved?.versions?.singleOrNull()?.login
    when {
        saved == null -> Page("Login", onBack) { Text("This login is not in your vault any more.") }
        login == null -> TwoVersions(vault, saved, onBack)
        else -> OneLogin(vault, saved, login, onEdit, onBack)
    }
}

/** What you are asked before it happens. */
private class Question(val title: String, val text: String, val action: String, val work: suspend () -> VaultResult, val leave: Boolean = false)

@Composable
private fun OneLogin(vault: Vault, saved: Saved, login: Login, onEdit: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    // Of the screen itself: a deleted login takes this part of it away before the work is done, and then T would not go back.
    val scope = keptScope()
    val snackbar = remember { SnackbarHostState() }
    var question by kept<MutableState<Question?>>("question") { mutableStateOf(null) }
    val copy = { text: String ->
        context.copy(text)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar("Copied. T clears it after a minute.")
        }
        Unit
    }
    TScreen(
        login.name, Tint.Passwords, onBack, snackbar = snackbar,
        actions = {
            IconButton(onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
            IconButton(onClick = {
                question = Question("Delete this login?", "It goes from all your devices, with its old passwords and passkeys.", "Delete", { vault.delete(saved) }, leave = true)
            }) { Icon(Icons.Default.Delete, contentDescription = "Delete login") }
        },
    ) {
        SheetColumn {
            Group(
                listOfNotNull(
                    login.username.takeIf { it.isNotEmpty() }?.let { name -> { Named("Username") { Text(name) }; CopyButton("username") { copy(name) } } },
                    login.password.takeIf { it.isNotEmpty() }?.let { password ->
                        { Secret(if (login.passwordAt > 0) "Password, set on ${date(login.passwordAt)}" else "Password", "password", password, copy) }
                    },
                ),
            )
            if (login.username.isEmpty() && login.password.isEmpty()) Detail("No username or password yet")
            if (login.neverToPc) Detail("T never sends this login to a PC.")

            val places = login.sites.map<String, @Composable RowScope.() -> Unit> { site ->
                {
                    TwoLines(host(site), null)
                    TextButton(onClick = { if (!context.openSite(site)) scope.launch { snackbar.showSnackbar("No app here can open this address") } }) { Text("Open") }
                    RemoveButton(host(site)) {
                        question = Question(
                            "Remove ${host(site)}?", "The login stays, but T does not offer it there any more.", "Remove",
                            { vault.save(saved, login.copy(sites = login.sites - site)) },
                        )
                    }
                }
            } + login.apps.map<_, @Composable RowScope.() -> Unit> { app ->
                {
                    TwoLines(app.packageName, "App")
                    RemoveButton(app.packageName) {
                        question = Question(
                            "Remove ${app.packageName}?", "The login stays, but T does not offer it in that app any more.", "Remove",
                            { vault.save(saved, login.copy(apps = login.apps - app)) },
                        )
                    }
                }
            }
            Part("Used on", places)

            if (login.note.isNotBlank()) Part("Note", listOf { Text(login.note, Modifier.weight(1f)) })

            Part(
                "Passkeys",
                login.passkeys.map { key ->
                    {
                        TwoLines(key.userName.ifBlank { key.userDisplayName }.ifBlank { key.rpId }, "${key.rpId} · made on ${date(key.createdAt)}")
                        RemoveButton("passkey") {
                            question = Question(
                                "Delete this passkey?", "You cannot sign in to ${key.rpId} with it any more. Make sure that you have another way in.", "Delete",
                                { vault.save(saved, login.copy(passkeys = login.passkeys - key)) },
                            )
                        }
                    }
                },
            )
            Part("Old passwords", login.oldPasswords.map { old -> { Secret("Until ${date(old.until)}", "old password", old.password, copy) } })
            Part("Other fields", login.extra.map { (name, value) -> { Secret(name, name, value, copy) } })
        }
    }
    question?.let { asked ->
        Confirm(asked.title, asked.text, asked.action, onDismiss = { question = null }) {
            question = null
            scope.launch {
                val problem = asked.work().problem()
                if (problem != null) snackbar.showSnackbar(problem) else if (asked.leave) onBack()
            }
        }
    }
}

@Composable
private fun Part(title: String, rows: List<@Composable RowScope.() -> Unit>) {
    if (rows.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleMedium)
    Group(rows)
}

@Composable
private fun Group(rows: List<@Composable RowScope.() -> Unit>) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    rows.forEachIndexed { i, row -> GroupRow(groupShape(i, rows.size), onClick = null, Modifier.fillMaxWidth(), content = row) }
}

@Composable
private fun RowScope.Named(label: String, content: @Composable () -> Unit) = Column(Modifier.weight(1f)) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    content()
}

@Composable
private fun RowScope.Secret(label: String, what: String, value: String, copy: (String) -> Unit) {
    var shown by remember(value) { mutableStateOf(false) }
    Named(label) { SecretText(value, shown) }
    ShowButton(shown, what) { shown = !shown }
    CopyButton(what) { copy(value) }
}

@Composable
private fun RemoveButton(what: String, onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Default.Delete, contentDescription = "Remove $what") }

/** Only web addresses: an import can hold anything, also something that starts another app. */
private fun Context.openSite(site: String): Boolean {
    val address = if ("://" in site) site.trim() else "https://${site.trim()}"
    if (!address.startsWith("https://", ignoreCase = true) && !address.startsWith("http://", ignoreCase = true)) return false
    return try {
        startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

@Composable
private fun TwoVersions(vault: Vault, saved: Saved, onBack: () -> Unit) = Page("Choose a version", onBack) {
    val scope = keptScope()
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    val login = saved.versions.firstNotNullOf { it.login }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Letter(login.name)
        Text(login.name, style = MaterialTheme.typography.titleLarge)
    }
    Text("This login was changed on two devices that did not know of each other. Below is what differs. Choose the one to keep.")
    Detail(if (saved.versions.all { it.login != null }) "The password of the other one stays under “Old passwords”." else "On one of them it was deleted. If you choose that, the login goes from all your devices.")
    SideBySide(
        saved.versions.map { version ->
            Side(version.device, moment(version.at), version.login, if (version.login == null) "Delete it" else "Keep this one") {
                busy = true
                scope.launch {
                    problem = vault.choose(saved, version).problem()
                    busy = false
                }
            }
        },
        enabled = !busy,
    )
    Problem(problem)
}
