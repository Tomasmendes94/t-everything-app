package io.github.tomasmendes94.everything.feature.passwords.pc

import android.Manifest.permission.CAMERA
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.core.vault.ForPc
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.PcCode
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.sealForPc
import io.github.tomasmendes94.everything.feature.passwords.autofill.Autofill
import io.github.tomasmendes94.everything.feature.passwords.autofill.MAYBE_OLD
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_UNLOCKED
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.search
import io.github.tomasmendes94.everything.feature.passwords.domain.shown
import io.github.tomasmendes94.everything.feature.passwords.ui.Approve
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Letter
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.PlainField
import io.github.tomasmendes94.everything.feature.passwords.ui.Problem
import io.github.tomasmendes94.everything.feature.passwords.ui.Proof
import io.github.tomasmendes94.everything.feature.passwords.ui.WorkButton
import io.github.tomasmendes94.everything.feature.passwords.ui.count
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptScope
import io.github.tomasmendes94.everything.feature.passwords.ui.keptThroughLock
import kotlinx.coroutines.launch

private const val TITLE = "Send to a PC"

/**
 * One login to a web page on a PC (backend/share): scan its code, choose, approve. [onSettle] opens a login with two versions, where the owner chooses
 * one.
 */
@Composable
internal fun SendScreen(vault: Vault, autofill: Autofill, share: Share, onSettle: (String) -> Unit, onBack: () -> Unit) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var code by kept<MutableState<PcCode?>>("code") { mutableStateOf(null) }
    var chosen by kept<MutableState<String?>>("chosen") { mutableStateOf(null) }
    var password by kept("password") { mutableStateOf("") }
    var busy by kept("busy") { mutableStateOf(false) }
    var news by kept("news") { mutableStateOf(true) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    // How it ended is still news when the vault locked in the meantime. It names nothing that is in there.
    var failed by keptThroughLock<MutableState<String?>>("failed") { mutableStateOf(null) }
    var sent by keptThroughLock("sent") { mutableStateOf(false) }
    // The ID of the code that is over. The camera often still sees it, and taking it again would also take away why it failed.
    var over by keptThroughLock<MutableState<String?>>("over") { mutableStateOf(null) }
    LaunchedEffect(Unit) { news = autofill.sync(WHEN_UNLOCKED) }

    // As it is now: another device can have changed it since you chose it.
    val saved = chosen?.let { id -> logins.firstOrNull { it.id == id } }
    val login = saved?.takeUnless { it.never }?.versions?.singleOrNull()?.login

    fun send(seal: suspend (Saved, String, PcCode) -> ForPc) {
        val page = code
        if (busy || saved == null || login == null || page == null) return
        busy = true
        problem = null
        failed = null
        scope.launch {
            when (val made = seal(saved, login.name, page)) {
                is ForPc.Sealed -> {
                    password = ""
                    val given = share.give(page, made)
                    failed = given.problem
                    sent = given == Given.SENT
                    if (sent || given.scanAgain) {
                        over = page.id
                        code = null
                    }
                    if (sent) chosen = null
                }
                is ForPc.NotOpen -> when (made.why) {
                    VaultResult.WRONG_SECRET -> problem = "That was not right, so nothing was sent. Type your master password."
                    VaultResult.CHANGED_MEANWHILE -> problem = "This login was changed in the meantime, so nothing was sent. Look at it again first."
                    VaultResult.LOCKED -> failed = "The vault was locked in the meantime, so nothing was sent."
                    else -> problem = "T could not check that, so nothing was sent. Try again."
                }
                ForPc.Never -> problem = "This login is marked “Never send to a PC”, so nothing was sent."
                ForPc.TooLong -> problem = "This login is too long to send. Nothing was sent."
            }
            busy = false
        }
    }

    val approving = !sent && code != null && login != null
    val back = {
        if (!busy) {
            if (approving) {
                chosen = null
                password = ""
                problem = null
                failed = null
            } else onBack()
        }
    }
    // While it is on its way there is no way back: it can no longer be stopped.
    BackHandler(enabled = busy || approving) { back() }

    when {
        sent -> Sent(onAgain = { sent = false }, onBack)
        code == null -> Scan(share.page, login?.name, failed, onBack) {
            // The camera can have seen a second code before this screen went away.
            if (code != null) return@Scan
            if (it.id == over) {
                failed = failed ?: "That code was used already. Scan the new one that is on the PC."
            } else {
                vault.used()
                code = it
                failed = null
            }
        }
        login == null -> ChooseLogin(logins, news, back) {
            problem = null
            failed = null
            if (it.versions.size > 1) onSettle(it.id) else chosen = it.id
        }
        else -> ApproveLogin(vault, login, news, password, { password = it }, busy, problem ?: failed, onProblem = { problem = it }, ::send, back)
    }
}

private val Saved.never get() = versions.any { it.login?.neverToPc == true }

@Composable
private fun Scan(page: String, forLogin: String?, failed: String?, onBack: () -> Unit, onCode: (PcCode) -> Unit) = Page(TITLE, onBack) {
    val context = LocalContext.current
    fun allowed() = context.checkSelfPermission(CAMERA) == PERMISSION_GRANTED
    var camera by remember { mutableStateOf(allowed()) }
    var other by remember { mutableStateOf(false) }
    val ask = rememberPermissionRequest(CAMERA) { camera = it }
    // You can also have allowed it in Android's settings.
    LifecycleResumeEffect(Unit) {
        camera = allowed()
        onPauseOrDispose { }
    }
    Problem(failed)
    Text("On the PC, open this page, and scan the code that it shows:")
    Text(page, style = MaterialTheme.typography.titleLarge)
    if (forLogin != null) Detail("For “$forLogin”")
    if (camera) {
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            Scanner(
                onText = { text ->
                    val code = PcCode.read(text)
                    if (code == null) other = true else onCode(code)
                },
                Modifier.widthIn(max = 400.dp).fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium),
            )
        }
        if (other) Problem("That QR code is not one of T’s.")
    } else {
        Detail("T needs the camera for this. It looks for the code and keeps no pictures.")
        Button(ask) { Text("Use the camera") }
    }
}

@Composable
private fun ChooseLogin(logins: List<Saved>, news: Boolean, onBack: () -> Unit, onChoose: (Saved) -> Unit) {
    var query by kept("query") { mutableStateOf("") }
    val (left, good) = logins.partition { it.never }
    val found = remember(good, query) { good.search(query) }
    TScreen(
        "Choose a login", Tint.Passwords, onBack,
        header = {
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Alignment.TopCenter) {
                PlainField("Search", query, { query = it }, Modifier.widthIn(max = FORM_WIDTH))
            }
        },
    ) {
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (left.isNotEmpty()) item { Note("Left out: ${count(left.size, "login")} marked “Never send to a PC”.") }
                if (!news) item { Note(MAYBE_OLD) }
                itemsIndexed(found, key = { _, saved -> saved.id }) { i, saved ->
                    val login = saved.shown
                    GroupRow(groupShape(i, found.size), onClick = { onChoose(saved) }) {
                        Letter(login.name)
                        TwoLines(login.name, login.username.ifBlank { null }.takeIf { it != login.name })
                        if (saved.versions.size > 1) Tag("Two versions", Tone.Amber)
                    }
                }
                if (found.isEmpty()) item { Detail(if (good.isEmpty()) "There is no login to send." else "Nothing found") }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Box(Modifier.padding(bottom = 8.dp)) { Detail(text) }

@Composable
private fun ApproveLogin(
    vault: Vault,
    login: Login,
    news: Boolean,
    password: String,
    onPassword: (String) -> Unit,
    busy: Boolean,
    problem: String?,
    onProblem: (String?) -> Unit,
    send: (suspend (Saved, String, PcCode) -> ForPc) -> Unit,
    onBack: () -> Unit,
) = Page(TITLE, onBack) {
    val what = listOfNotNull("username".takeIf { login.username.isNotEmpty() }, "password".takeIf { login.password.isNotEmpty() })
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Letter(login.name)
        TwoLines(login.name, login.username.ifBlank { null })
    }
    if (what.isEmpty()) {
        Text("This login has no username and no password, so there is nothing to send.")
    } else {
        Text("The PC gets the ${what.joinToString(" and ")} of “${login.name}”.", style = MaterialTheme.typography.titleLarge)
        Text("The page shows this for 30 seconds. But whoever controls that PC can keep it.")
        if (!news) Detail(MAYBE_OLD)
        Problem(problem)
        Approve(vault, "Send “${login.name}” to the PC", password, onPassword, busy, onProblem) { proof ->
            send { saved, name, code ->
                when (proof) {
                    is Proof.Finger -> vault.sealForPc(saved, name, code, proof.cipher)
                    is Proof.Password -> vault.sealForPc(saved, name, code, proof.text)
                }
            }
        }
    }
    TextButton(onBack, enabled = !busy) { Text("Choose another login") }
}

@Composable
private fun Sent(onAgain: () -> Unit, onBack: () -> Unit) = Page(TITLE, onBack) {
    Text("Sent", style = MaterialTheme.typography.titleLarge)
    Text("It shows on the PC within a few seconds, and is gone from the page 30 seconds later.")
    Detail("Nothing there? Then the page was closed or reloaded in the meantime. Send it again with its new code.")
    Button(onBack) { Text("Done") }
    TextButton(onAgain) { Text("Send another one") }
}
