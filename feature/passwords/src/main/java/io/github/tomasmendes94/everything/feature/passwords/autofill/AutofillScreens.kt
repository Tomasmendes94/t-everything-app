package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.view.autofill.AutofillId
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.search
import io.github.tomasmendes94.everything.feature.passwords.domain.shown
import io.github.tomasmendes94.everything.feature.passwords.ui.AboveList
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Generator
import io.github.tomasmendes94.everything.feature.passwords.ui.Hosts
import io.github.tomasmendes94.everything.feature.passwords.ui.Kind
import io.github.tomasmendes94.everything.feature.passwords.ui.Letter
import io.github.tomasmendes94.everything.feature.passwords.ui.ListOfLogins
import io.github.tomasmendes94.everything.feature.passwords.ui.LocalUsed
import io.github.tomasmendes94.everything.feature.passwords.ui.LoginRow
import io.github.tomasmendes94.everything.feature.passwords.ui.Notice
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.PlainField
import io.github.tomasmendes94.everything.feature.passwords.ui.Problem
import io.github.tomasmendes94.everything.feature.passwords.ui.SearchField
import io.github.tomasmendes94.everything.feature.passwords.ui.SecretText
import io.github.tomasmendes94.everything.feature.passwords.ui.ShowButton
import io.github.tomasmendes94.everything.feature.passwords.ui.ToBottom
import io.github.tomasmendes94.everything.feature.passwords.ui.Wide
import io.github.tomasmendes94.everything.feature.passwords.ui.WorkButton
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptScope
import io.github.tomasmendes94.everything.feature.passwords.ui.moment
import io.github.tomasmendes94.everything.feature.passwords.ui.problem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val MAYBE_OLD = "T could not look for changes on your other devices, so something here can be old."

/** Who asks, in large letters. The ID of an app is there too: an app can have any name. */
@Composable
internal fun Who(asker: Asker, logins: List<Saved> = emptyList()) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(if (asker is AppAsker) "App asking" else "Site asking", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val large = MaterialTheme.typography.titleLarge
    Text(asker.name, style = if (asker is AppAsker) large else MonoText.copy(fontSize = large.fontSize, lineHeight = large.lineHeight, fontWeight = FontWeight.Bold))
    if (asker !is AppAsker) return@Column
    Detail("App · ${asker.app.packageName}")
    asker.page?.let { Detail("On a web page inside this app. The app says that it is ${it.shown}, and T cannot check that.") }
    MaybeFake(asker, logins)
}

@Composable
private fun MaybeFake(asker: Asker, logins: List<Saved>) {
    if (asker is AppAsker && asker.isOtherThanIn(logins.flatMap { saved -> saved.versions.mapNotNull { it.login } })) Notice(Tone.Warn, "This may be a fake") {
        Text("You have a login for an app with this ID, but that one was signed by somebody else.")
    }
}

/** What the owner is asked before T fills in a login. */
private class Question(val saved: Saved, /** Null while there are several versions to choose from. */ val login: Login?)

@Composable
internal fun ChooseScreen(vault: Vault, autofill: Autofill, target: Target, onFill: (List<Pair<AutofillId, String>>) -> Unit, onBack: () -> Unit) {
    val asker = target.asker
    val logins by vault.logins.collectAsStateWithLifecycle()
    val scope = keptScope()
    var query by kept("query") { mutableStateOf("") }
    var question by kept<MutableState<Question?>>("question") { mutableStateOf(null) }
    var news by kept("news") { mutableStateOf(true) }
    // By version: after a change on the other device, a login first has to fit again.
    var fits by kept("fits") { mutableStateOf(emptySet<Set<String>>()) }
    LaunchedEffect(Unit) { news = autofill.sync(WHEN_UNLOCKED) }
    LaunchedEffect(logins) { fits = autofill.matches(asker, WHEN_OPEN).map { it.current }.toSet() }

    // While it is being remembered, there is no way back.
    var busy by kept("busy") { mutableStateOf(false) }
    var nothing by kept<MutableState<String?>>("nothing") { mutableStateOf(null) }

    fun fill(login: Login) {
        vault.used()
        question = null
        onFill(target.valuesOf(login))
    }

    /** A list or a question can still show a login as it was before a change came in. */
    fun isStill(saved: Saved): Boolean {
        val same = vault.logins.value.any { it.id == saved.id && it.current == saved.current }
        if (!same) {
            question = null
            nothing = "This login was changed on another device just now. Choose it again."
        }
        return same
    }

    fun chosen(saved: Saved, login: Login) {
        nothing = null
        if (!isStill(saved)) return
        if (target.valuesOf(login).isEmpty()) {
            question = null
            nothing = "“${login.name}” has no ${listOfNotNull("username".takeIf { target.username != null }, "password".takeIf { target.password != null }).joinToString(" or ")}, so there is nothing to fill in here."
            return
        }
        val mine = saved.current in fits && (saved.versions.size == 1 || asker.fit(login) == Fit.YES)
        // On this device itself nothing is offered, but its own logins need no question.
        val local = asker is SiteAsker && asker.local && asker.fit(login) != Fit.NO
        if (mine || local) fill(login) else question = Question(saved, login)
    }

    val asked = question
    val sure = asked?.login
    // Of the list: it is not drawn while T asks if you are sure.
    val place = rememberLazyListState()
    if (sure != null) Sure(asker, sure, logins, canRemember = asker.known && asked.saved.versions.size == 1, busy, onDismiss = { question = null }) { remember ->
        if (!isStill(asked.saved)) return@Sure
        busy = true
        scope.launch {
            // Also when it could not be kept: you want to log in now, and T asks again the next time.
            if (remember) try {
                vault.save(asked.saved, asker.rememberedIn(sure))
            } catch (_: IllegalArgumentException) { // too large to sync
            }
            fill(sure)
        }
    } else TScreen(
        "Choose a login", onBack,
        header = {
            AboveList {
                Who(asker, logins)
                Problem(nothing)
                SearchField(query) { query = it }
            }
        },
    ) {
        val found = remember(logins, query) { logins.search(query) }
        val (mine, others) = found.partition { it.current in fits }
        val (maybe, rest) = others.partition { saved -> saved.versions.any { version -> version.login?.let(asker::fit).let { it != null && it != Fit.NO } } }
        val tap = { saved: Saved -> saved.versions.singleOrNull()?.login?.let { chosen(saved, it) } ?: run { question = Question(saved, null) } }
        ListOfLogins(place) {
            if (!news) item { Detail(MAYBE_OLD) }
            group("For ${asker.name}", mine, tap)
            group("Perhaps for ${asker.name}", maybe, tap)
            group(if (mine.isEmpty() && maybe.isEmpty()) "Your logins" else "Other logins", rest, tap)
            if (found.isEmpty()) item { Detail(if (logins.isEmpty()) "There are no logins in T yet." else "Nothing found") }
        }
    }
    if (asked != null && sure == null) WhichVersion(asked.saved, onDismiss = { question = null }) { chosen(asked.saved, it) }
}

private fun LazyListScope.group(title: String, logins: List<Saved>, onTap: (Saved) -> Unit) {
    if (logins.isEmpty()) return
    item(key = title) { SectionHeader(title) }
    items(logins, key = { it.id }) { saved -> LoginRow(saved, saved.shown.places().joinToString(), onClick = { onTap(saved) }) }
}

/** The sites of a login as they are compared with the one that asks. */
internal fun Login.hosts(): List<String> = sites.map { site -> Address.read(site)?.toString() ?: site }.distinct()

/** Where a login is for, in words. */
private fun Login.places(): List<String> = (hosts() + apps.map { it.packageName }).distinct()

@Composable
private fun WhichVersion(saved: Saved, onDismiss: () -> Unit, onChoose: (Login) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Which version?") },
    text = {
        Column {
            Text("This login was changed on two devices that did not know of each other. T does not know which one is right. You can settle it in T, under Passwords.", Modifier.padding(bottom = 12.dp))
            saved.versions.forEach { version ->
                version.login?.let { login ->
                    TRow(onClick = { onChoose(login) }) {
                        TwoLines("From ${version.device}", listOf(login.username, moment(version.at)).filter { it.isNotBlank() }.joinToString(" · "))
                    }
                }
            }
        }
    },
    confirmButton = { QuietButton("Cancel", onDismiss) },
)

/** The login is of another place. This is where a look-alike has to be noticed, so both names are there. */
@Composable
private fun Sure(asker: Asker, login: Login, logins: List<Saved>, canRemember: Boolean, busy: Boolean, onDismiss: () -> Unit, onSure: (remember: Boolean) -> Unit) {
    val used = LocalUsed.current
    var remember by kept("remember") { mutableStateOf(false) }
    fun close(then: () -> Unit) {
        if (busy) return
        used()
        remember = false
        then()
    }
    val places = login.places()
    val site = when (asker) {
        is SiteAsker -> asker.host
        is AppAsker -> asker.page?.host
    }
    val isOther = site != null && login.sites.isNotEmpty() && site !in login.hosts()
    // This page comes in the place of the list: the second tap of a double tap there must not fill in here.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(800)
        ready = true
    }
    BackHandler { close(onDismiss) }
    Page("Is this right?", onBack = { close(onDismiss) }) {
        Notice(
            Tone.Bad,
            when {
                places.isEmpty() -> "No site or app"
                asker is AppAsker -> "Not saved for this app"
                isOther -> "Different site address"
                else -> "Look at the site"
            },
        ) {
            Text(if (places.isEmpty()) "This login has no site or app." else "This login is for ${places.joinToString()}.")
            Text(
                when {
                    asker !is AppAsker -> "You are on ${asker.name}."
                    asker.page == null -> "You are in the app ${asker.name} (${asker.app.packageName})."
                    else -> "You are on a web page in the app ${asker.name} (${asker.app.packageName}), which says that it is ${asker.page.shown}."
                },
                style = MaterialTheme.typography.titleSmall,
            )
            if (isOther) Text("Check the marked letters before you fill it in.")
        }
        if (site != null && isOther) Hosts(site, login.hosts())
        MaybeFake(asker, logins)
        TRow(line = false) {
            Letter(login.name)
            TwoLines(login.name, login.username.ifBlank { null })
        }
        if (canRemember) Column {
            Rule()
            Row(
                Modifier.fillMaxWidth().toggleable(remember, enabled = !busy, role = Role.Checkbox) { remember = it }.heightIn(min = 56.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Checkbox(remember, onCheckedChange = null, enabled = !busy)
                Text("Remember for next time")
            }
        }
        ToBottom()
        PrimaryButton(onClick = { close(onDismiss) }, Wide, enabled = !busy) { Text("Cancel and go back") }
        WorkButton(if (asker is AppAsker) "Fill in for ${asker.name}" else "Fill in on ${asker.name}", busy, enabled = ready, kind = Kind.RED) {
            val keep = remember && canRemember
            close { onSure(keep) }
        }
    }
}

/** A new login, or one of those that are for this place already. */
@Composable
internal fun WhichLogin(logins: List<Pair<Saved, Login>>, chosen: String?, verb: String = "Change", onChoose: (String?) -> Unit) {
    if (logins.isEmpty()) return
    @Composable
    fun Choice(id: String?, title: String, detail: String?) = Row(
        Modifier.fillMaxWidth().selectable(chosen == id, role = Role.RadioButton) { onChoose(id) }.heightIn(min = 56.dp).padding(vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        RadioButton(chosen == id, onClick = null)
        TwoLines(title, detail)
    }
    Column {
        logins.forEach { (saved, login) ->
            Choice(saved.id, "$verb ${login.name}", login.username.ifBlank { "No username" })
            Rule()
        }
        Choice(null, "Make a new login", null)
        Rule()
    }
}

/** The logins of a place. */
private class Here(all: List<Saved>) {
    val changeable = all.mapNotNull { saved -> saved.versions.singleOrNull()?.login?.let { saved to it } }

    /** These have to be settled first. */
    val twoVersions = all.filter { it.versions.size > 1 }
}

@Composable
private fun loginsOf(vault: Vault, autofill: Autofill, asker: Asker): Here? {
    val logins by vault.logins.collectAsStateWithLifecycle()
    var found by kept<MutableState<Here?>>("here") { mutableStateOf(null) }
    LaunchedEffect(logins) {
        // First the news: the other device may have it already.
        autofill.sync(WHEN_UNLOCKED)
        found = Here(autofill.matches(asker, WHEN_OPEN))
    }
    return found
}

/** Otherwise the owner would make a second login without knowing why the first one is not in the list. */
@Composable
internal fun TwoVersions(logins: List<Saved>) {
    if (logins.isNotEmpty()) Note(
        Tone.Warn, "This place already has a login with two versions: ${logins.joinToString { it.shown.username.ifBlank { it.shown.name } }}. Settle that one first in T, under Passwords. T cannot change it here.",
        title = "Two versions",
    )
}

private fun newLogin(asker: Asker, username: String, password: String) =
    asker.rememberedIn(Login(title = asker.name, username = username.trim(), password = password, passwordAt = System.currentTimeMillis()))

internal suspend fun Vault.keep(seen: Saved?, login: Login): String? = try {
    save(seen, login).let { if (it == VaultResult.DONE) null else it.problem() }
} catch (_: IllegalArgumentException) {
    "This login is too large to keep."
}

/** The password is in the vault before it is in the page. Android does not ask to save what it filled in itself, so otherwise it could be lost. */
@Composable
internal fun NewPasswordScreen(vault: Vault, autofill: Autofill, target: Target, onFill: (List<Pair<AutofillId, String>>) -> Unit, onBack: () -> Unit) = Page("New password", onBack) {
    val scope = keptScope()
    var username by kept("username") { mutableStateOf("") }
    var chosen by kept<MutableState<String?>>("chosen") { mutableStateOf(null) }
    var touched by kept("touched") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var busy by kept("busy") { mutableStateOf(false) }
    val here = loginsOf(vault, autofill, target.asker)
    val logins = here?.changeable
    LaunchedEffect(logins) {
        // A form that asks for the password of now changes one that you have.
        if (!touched) chosen = logins?.singleOrNull()?.takeIf { target.password != null }?.first?.id
    }
    Who(target.asker, vault.logins.collectAsStateWithLifecycle().value)
    if (logins == null) {
        Text("One moment…")
        return@Page
    }
    TwoVersions(here.twoVersions)
    WhichLogin(logins, chosen) {
        chosen = it
        touched = true
    }
    if (chosen == null) {
        PlainField("Username", username, { username = it })
        // Android tells what is in a field only when it asks to save.
        Detail("T cannot see what you typed in the form. If you leave this empty, Android asks you to save the username when you go on.")
    }
    Detail("T keeps the password before it fills it in, so that it cannot get lost." + if (chosen != null) " If the site does not take it, you find the one from before under “Old passwords”." else "")
    Problem(problem)
    Generator(isMain = true) { password ->
        if (busy) return@Generator
        busy = true
        scope.launch {
            val old = chosen?.let { id -> logins.firstOrNull { it.first.id == id } }
            problem = vault.keep(old?.first, old?.second?.copy(password = password) ?: newLogin(target.asker, username, password))
            val name = old?.second?.username ?: username.trim()
            // With the password of until now, because from here on T offers only the new one.
            if (problem != null) busy = false else onFill(target.new.map { it to password } + listOfNotNull(target.username?.to(name), target.password?.to(old?.second?.password.orEmpty())).filter { it.second.isNotEmpty() })
        }
    }
}

@Composable
internal fun SaveScreen(vault: Vault, autofill: Autofill, typed: Typed, onSaved: () -> Unit, onBack: () -> Unit) = Page("Save this login?", onBack) {
    val scope = keptScope()
    var username by kept("username") { mutableStateOf(typed.username) }
    var shown by kept("shown") { mutableStateOf(false) }
    var chosen by kept<MutableState<String?>>("chosen") { mutableStateOf(null) }
    var touched by kept("touched") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    var busy by kept("busy") { mutableStateOf(false) }
    val here = loginsOf(vault, autofill, typed.asker)
    val logins = here?.changeable
    LaunchedEffect(here) {
        if (here == null || logins == null || busy) return@LaunchedEffect
        // Android asks also about what T has already.
        if ((logins.map { it.second } + here.twoVersions.flatMap { saved -> saved.versions.mapNotNull { it.login } }).any(typed::isIn)) return@LaunchedEffect onSaved()
        if (!touched) chosen = typed.meant(logins.map { it.second })?.let { login -> logins.first { it.second === login }.first.id }
    }
    Who(typed.asker, vault.logins.collectAsStateWithLifecycle().value)
    if (logins == null) {
        Text("One moment…")
        return@Page
    }
    val old = chosen?.let { id -> logins.firstOrNull { it.first.id == id } }
    TwoVersions(here.twoVersions)
    WhichLogin(logins, chosen) {
        chosen = it
        touched = true
    }
    // Only where there is none yet: otherwise the login of one account would turn into that of another one.
    if (old == null || old.second.username.isBlank()) PlainField("Username", username, { username = it })
    TRow(line = false) {
        Column(Modifier.weight(1f)) {
            Text("Password", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SecretText(typed.password, shown)
        }
        ShowButton(shown, "password") { shown = !shown }
    }
    if (old != null) {
        if (typed.username.isBlank()) Detail("T could not see which username you typed.")
        Text("This becomes the password of ${old.second.username.ifBlank { "“${old.second.name}”, which has no username yet" }}.", style = MaterialTheme.typography.titleMedium)
        Detail("T keeps the password that this one replaces, under “Old passwords”.")
    }
    ToBottom()
    Problem(problem)
    WorkButton("Save", busy) {
        // Two taps can come before the button is drawn again.
        if (busy) return@WorkButton
        busy = true
        scope.launch {
            problem = vault.keep(old?.first, old?.second?.changedTo(typed.password, username) ?: newLogin(typed.asker, username, typed.password))
            if (problem != null) busy = false else onSaved()
        }
    }
    QuietButton("Not now", onBack, Wide, enabled = !busy)
}
