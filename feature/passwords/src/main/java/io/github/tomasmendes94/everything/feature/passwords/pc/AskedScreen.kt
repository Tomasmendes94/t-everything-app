package io.github.tomasmendes94.everything.feature.passwords.pc

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.reminders.reminders
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.ForPc
import io.github.tomasmendes94.everything.core.vault.PcCode
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.feature.passwords.autofill.Autofill
import io.github.tomasmendes94.everything.feature.passwords.autofill.Fit
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_UNLOCKED
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.Section
import io.github.tomasmendes94.everything.feature.passwords.ui.Wide
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptScope
import io.github.tomasmendes94.everything.feature.passwords.ui.keptThroughLock
import kotlinx.coroutines.launch

private const val TITLE = "Login for an agent"

/** An agent on the PC asks for a login: choose, and approve or refuse. */
@Composable
internal fun AskedScreen(vault: Vault, autofill: Autofill, share: Share, agents: Agents, onSettle: (String) -> Unit, onBack: () -> Unit) {
    val question by agents.question.collectAsStateWithLifecycle()
    val pc by agents.pc.collectAsStateWithLifecycle()
    // How the last one ended. A new question comes before it.
    var ended by keptThroughLock<MutableState<String?>>("ended") { mutableStateOf(null) }
    LifecycleResumeEffect(Unit) {
        agents.look()
        onPauseOrDispose { }
    }
    val now = question
    if (now == null) {
        Page(TITLE, onBack) {
            Text(ended ?: "No agent is waiting for a login now.", style = MaterialTheme.typography.headlineSmall)
            if (ended == null) Detail("A question is over after four minutes. The agent can ask again.")
            PrimaryButton(onBack, Wide) { Text("Done") }
        }
    } else key(now.code.id) {
        Asked(vault, autofill, share, now, "${now.source} · ${pc?.name ?: "PC"}", onSettle, onEnd = {
            ended = it
            agents.over(now)
        }, onBack)
    }
}

@Composable
private fun Asked(vault: Vault, autofill: Autofill, share: Share, question: Question, who: String, onSettle: (String) -> Unit, onEnd: (String) -> Unit, onBack: () -> Unit) {
    val id = question.code.id
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var picked by kept<MutableState<String?>>("picked $id") { mutableStateOf(null) }
    var other by kept("other $id") { mutableStateOf(false) }
    var password by kept("password $id") { mutableStateOf("") }
    var busy by kept("busy $id") { mutableStateOf(false) }
    var news by kept("news $id") { mutableStateOf(true) }
    var problem by keptThroughLock<MutableState<String?>>("problem $id") { mutableStateOf(null) }
    LaunchedEffect(Unit) { news = autofill.sync(WHEN_UNLOCKED) }

    // The only one for this site is there at once. You still see which one it is, and approve it. It stays that one, also when others come in from the cloud.
    val only = remember(logins) { logins.filter { it.fit(question) == Fit.YES }.singleOrNull()?.takeIf { !it.never && it.versions.size == 1 }?.id }
    LaunchedEffect(only, other) { if (picked == null && !other) picked = only }
    val saved = picked?.let { one -> logins.firstOrNull { it.id == one } }
    val login = saved?.takeUnless { it.never }?.versions?.singleOrNull()?.login

    fun give(sealed: ForPc.Sealed, done: String) {
        scope.launch {
            val given = share.give(question.code, sealed)
            busy = false
            when {
                given == Given.SENT -> onEnd(done)
                given.scanAgain -> onEnd("The program on the PC no longer waits, so nothing was sent. The agent can ask again.")
                else -> problem = given.problem
            }
        }
    }

    fun send(seal: suspend (Saved, String, PcCode) -> ForPc) {
        if (busy || saved == null || login == null) return
        busy = true
        problem = null
        scope.launch {
            val made = seal(saved, login.name, question.code)
            if (made is ForPc.Sealed) {
                password = ""
                give(made, if (question.asker == null) "Sent. The program saves it in a file on the PC." else "Sent. The program types it into ${question.wanted}.")
            } else {
                problem = made.notMade()
                busy = false
            }
        }
    }

    fun refuse() {
        if (busy) return
        busy = true
        problem = null
        give(question.code.refusal(), "Refused. The agent gets nothing.")
    }

    BackHandler(enabled = busy) { }
    val back = { if (!busy) onBack() }
    if (login == null) {
        ChooseLogin(logins, news, back, question, who, problem, busy, ::refuse) {
            problem = null
            if (it.versions.size > 1) onSettle(it.id) else picked = it.id
        }
    } else {
        ApproveLogin(vault, login, news, who, question.wanted, password, { password = it }, busy, problem, onProblem = { problem = it }, ::send, onOther = {
            picked = null
            other = true
            password = ""
            problem = null
        }, back, question, ::refuse)
    }
}

/** With two versions: when one of them is for this site, or has this name. */
internal fun Saved.fit(question: Question): Fit = versions.mapNotNull { it.login }.minOfOrNull { login ->
    question.asker?.fit(login) ?: if (login.name.trim().equals(question.wanted.trim(), ignoreCase = true)) Fit.YES else Fit.NO
} ?: Fit.NO

/** In the settings of the passwords. */
@Composable
internal fun AgentSettings(agents: Agents, onSetUp: () -> Unit) {
    val pc by agents.pc.collectAsStateWithLifecycle()
    val now = pc
    Section("Logins for agents") {
        Rule()
        if (now == null) {
            LabeledRow("Off", supporting = "An agent on your PC could ask for one login at a time. You approve each one here.") { LinkButton("Set up", onSetUp, goes = false) }
        } else {
            LabeledRow(now.name, supporting = "Agents on this PC can ask this device for a login. You approve each one.") { DangerButton(agents::remove) { Text("Remove") } }
            Reachable()
        }
    }
}

@Composable
private fun Reachable() {
    val reminders by LocalContext.current.reminders.enabled.collectAsStateWithLifecycle()
    if (!reminders) Detail("This device does not show a question by itself: “This device sends reminders” is off in the settings of T.")
}

/** Scan the code of `logins.mjs pair`, once. */
@Composable
internal fun AgentPcScreen(agents: Agents, onBack: () -> Unit) = Page("Logins for agents", onBack) {
    var found by kept<MutableState<AgentPc?>>("found") { mutableStateOf(null) }
    val pc = found
    if (pc == null) {
        Text("Ask your agent on the PC to set up the logins of T. It opens a page with a code. Scan it:")
        CodeCamera { text -> AgentPc.read(text)?.also { found = it } != null }
    } else {
        Text("Let agents on “${pc.name}” ask for logins?", style = MaterialTheme.typography.headlineSmall)
        Text("T then shows a notification when one asks. It gets a login only after your fingerprint or master password, one at a time.")
        Note(Tone.Warn, "Whoever controls that PC can keep a login that you send. A login marked “Never send to a PC” always stays here.")
        Reachable()
        PrimaryButton(onClick = {
            agents.allow(pc)
            onBack()
        }, Wide) { Text("Allow") }
        QuietButton("Cancel", onBack, Wide)
    }
}
