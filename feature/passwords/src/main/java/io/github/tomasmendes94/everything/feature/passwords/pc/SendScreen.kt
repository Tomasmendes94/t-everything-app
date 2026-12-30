package io.github.tomasmendes94.everything.feature.passwords.pc

import android.Manifest.permission.CAMERA
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.core.vault.ForPc
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.PcCode
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.sealForPc
import io.github.tomasmendes94.everything.feature.passwords.autofill.Autofill
import io.github.tomasmendes94.everything.feature.passwords.autofill.Fit
import io.github.tomasmendes94.everything.feature.passwords.autofill.MAYBE_OLD
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_UNLOCKED
import io.github.tomasmendes94.everything.feature.passwords.autofill.hosts
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.search
import io.github.tomasmendes94.everything.feature.passwords.ui.AboveList
import io.github.tomasmendes94.everything.feature.passwords.ui.Approve
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Hosts
import io.github.tomasmendes94.everything.feature.passwords.ui.ListOfLogins
import io.github.tomasmendes94.everything.feature.passwords.ui.LoginRow
import io.github.tomasmendes94.everything.feature.passwords.ui.Notice
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.Problem
import io.github.tomasmendes94.everything.feature.passwords.ui.Proof
import io.github.tomasmendes94.everything.feature.passwords.ui.SearchField
import io.github.tomasmendes94.everything.feature.passwords.ui.Step
import io.github.tomasmendes94.everything.feature.passwords.ui.Wide
import io.github.tomasmendes94.everything.feature.passwords.ui.count
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptScope
import io.github.tomasmendes94.everything.feature.passwords.ui.keptThroughLock
import kotlinx.coroutines.launch

private const val TITLE = "Send to a PC"

/**
 * One login to a web page on a PC (backend/share): scan its code, choose, approve. [onSettle] opens a login with two versions, where the owner chooses
 * one. [first] is the login that you came from, if any.
 */
@Composable
internal fun SendScreen(vault: Vault, autofill: Autofill, share: Share, first: String?, onSettle: (String) -> Unit, onBack: () -> Unit) {
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var code by kept<MutableState<PcCode?>>("code") { mutableStateOf(null) }
    var chosen by kept<MutableState<String?>>("chosen") { mutableStateOf(first) }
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
                ForPc.NotOpen(VaultResult.LOCKED) -> failed = made.notMade()
                else -> problem = made.notMade()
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
        else -> ApproveLogin(vault, login, news, "The PC with the code that you scanned", share.page, password, { password = it }, busy, problem ?: failed, onProblem = { problem = it }, ::send, onOther = back, back)
    }
}

/** Why there is nothing to send. */
internal fun ForPc.notMade(): String? = when (this) {
    is ForPc.Sealed -> null
    is ForPc.NotOpen -> when (why) {
        VaultResult.WRONG_SECRET -> "That was not right, so nothing was sent. Type your master password."
        VaultResult.CHANGED_MEANWHILE -> "This login was changed in the meantime, so nothing was sent. Look at it again first."
        VaultResult.LOCKED -> "The vault was locked in the meantime, so nothing was sent."
        else -> "T could not check that, so nothing was sent. Try again."
    }
    ForPc.Never -> "This login is marked “Never send to a PC”, so nothing was sent."
    ForPc.TooLong -> "This login is too long to send. Nothing was sent."
}

internal val Saved.never get() = versions.any { it.login?.neverToPc == true }

@Composable
private fun Scan(page: String, forLogin: String?, failed: String?, onBack: () -> Unit, onCode: (PcCode) -> Unit) = Page(TITLE, onBack) {
    Problem(failed)
    Text("On the PC, open this page, and scan the code that it shows:")
    Text(page, style = MonoText.copy(fontWeight = FontWeight.Bold))
    if (forLogin != null) Detail("For “$forLogin”")
    CodeCamera { text -> PcCode.read(text)?.also(onCode) != null }
}

/** The camera, after you allowed it. [onText] says whether the text of a QR code is what it was looking for. */
@Composable
internal fun CodeCamera(onText: (String) -> Boolean) {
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
    if (camera) {
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            Scanner(
                onText = { text -> if (!onText(text)) other = true },
                Modifier.widthIn(max = 400.dp).fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium),
            )
        }
        if (other) Problem("That QR code is not one of T’s.")
    } else {
        Detail("T needs the camera for this. It looks for the code and keeps no pictures.")
        PrimaryButton(ask, Wide) { Text("Use the camera") }
    }
}

/** With a [question] of an agent, the logins for its site come first. [who] asks it. */
@Composable
internal fun ChooseLogin(
    logins: List<Saved>,
    news: Boolean,
    onBack: () -> Unit,
    question: Question? = null,
    who: String = "",
    problem: String? = null,
    busy: Boolean = false,
    onRefuse: () -> Unit = {},
    onChoose: (Saved) -> Unit,
) {
    var query by kept("query") { mutableStateOf("") }
    val (left, good) = logins.partition { it.never }
    val found = remember(good, query, question) { good.search(query).let { all -> if (question == null) all else all.sortedBy { it.fit(question) } } }
    TScreen(
        "Choose a login", onBack,
        header = if (question == null) ({ AboveList { SearchField(query) { query = it } } }) else null,
        bottomBar = {
            if (question != null) Column(Modifier.navigationBarsPadding()) {
                Rule()
                QuietButton("Refuse", onRefuse, Wide.heightIn(min = 52.dp), enabled = !busy)
            }
        },
    ) {
        ListOfLogins {
            if (question != null) item {
                Asks(who, question.wanted, question)
                Problem(problem)
                Text("3 · Which login", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Here and not above the list: with the steps there, a phone on its side has no room for the logins.
                SearchField(query) { query = it }
            }
            if (left.isNotEmpty()) item { Beside("Left out: ${count(left.size, "login")} marked “Never send to a PC”.") }
            if (!news) item { Beside(MAYBE_OLD) }
            items(found, key = { it.id }) { saved ->
                LoginRow(
                    saved, "", onClick = { if (!busy) onChoose(saved) },
                    tag = if (question == null || saved.fit(question) != Fit.YES) null else if (question.asker == null) "This name" else "This site",
                )
            }
            if (found.isEmpty()) item { Detail(if (good.isEmpty()) "There is no login to send." else "Nothing found") }
        }
    }
}

@Composable
private fun Beside(text: String) = Box(Modifier.padding(vertical = 8.dp)) { Detail(text) }

/** The first two steps. Without a [question], [where] is the page that shows the code. */
@Composable
private fun Asks(who: String, where: String, question: Question?) = Column {
    val inFile = question != null && question.asker == null
    Step(1, "Who asks") {
        Text(who, style = MaterialTheme.typography.titleMedium)
        if (inFile) Text("Asks for “$where”")
        if (question?.use != null) Text("What for: ${question.use}")
    }
    Step(2, "Where") {
        if (inFile) Text("In a file on the PC", style = MaterialTheme.typography.titleMedium) else Text(where, style = MonoText.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
internal fun ApproveLogin(
    vault: Vault,
    login: Login,
    news: Boolean,
    who: String,
    where: String,
    password: String,
    onPassword: (String) -> Unit,
    busy: Boolean,
    problem: String?,
    onProblem: (String?) -> Unit,
    send: (suspend (Saved, String, PcCode) -> ForPc) -> Unit,
    onOther: () -> Unit,
    onBack: () -> Unit,
    question: Question? = null,
    onRefuse: () -> Unit = {},
) = Page(if (question == null) TITLE else "Login for an agent", onBack) {
    val what = listOfNotNull("username".takeIf { login.username.isNotEmpty() }, "password".takeIf { login.password.isNotEmpty() })
    Column {
        Asks(who, where, question)
        Step(3, "Which login", end = { LinkButton("Change", onOther, goes = false, enabled = !busy) }) {
            Text(login.name, style = MaterialTheme.typography.titleMedium)
            if (login.username.isNotBlank()) Detail(login.username)
        }
    }
    if (what.isEmpty()) {
        Text("This login has no username and no password, so there is nothing to send.")
    } else {
        if (question?.asker != null && question.asker.fit(login) != Fit.YES) {
            Notice(Tone.Bad, "Look at the site") { Text("This login is not saved for ${question.wanted}. Send it only when you are sure.") }
            login.hosts().let { if (question.wanted !in it) Hosts(question.wanted, it) }
        }
        Notice(if (question != null && question.asker == null) Tone.Bad else Tone.Warn, "4 · What happens") {
            Text("The PC gets the ${what.joinToString(" and ")} of “${login.name}”.")
            Text(
                when {
                    question == null -> "The page shows this for 30 seconds. But whoever controls that PC can keep it."
                    question.asker == null -> "It is saved in a file on the PC. The agent, and every program that runs there as you, can read it until it is deleted."
                    else -> "A program types it into the page and does not show it to the agent. But whoever controls that PC can keep it."
                },
            )
        }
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
    if (question != null) QuietButton("Refuse", onRefuse, Wide, enabled = !busy)
}

@Composable
private fun Sent(onAgain: () -> Unit, onBack: () -> Unit) = Page(TITLE, onBack) {
    Text("Sent", style = MaterialTheme.typography.headlineSmall)
    Text("It shows on the PC within a few seconds, and is gone from the page 30 seconds later.")
    Detail("Nothing there? Then the page was closed or reloaded in the meantime. Send it again with its new code.")
    PrimaryButton(onBack, Wide) { Text("Done") }
    SecondButton(onAgain, Wide) { Text("Send another one") }
}
