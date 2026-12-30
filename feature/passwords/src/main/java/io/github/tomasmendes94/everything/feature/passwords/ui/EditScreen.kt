package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.drawStop
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.feature.passwords.generator.PasswordGenerator
import io.github.tomasmendes94.everything.feature.passwords.generator.PasswordRules
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What you are typing. [seen] is the login as it was when the screen opened, so that a newer change from another device is not overwritten. */
private class Draft(seen: Saved?) : Clearable {
    var seen = seen
        private set
    private var before = seen?.versions?.singleOrNull()?.login ?: Login()

    /** It went away, or has two versions now. */
    val usable = seen == null || seen.versions.singleOrNull()?.login != null
    var title by mutableStateOf(before.title)
    var username by mutableStateOf(before.username)
    var password by mutableStateOf(before.password)
    val sites = mutableStateListOf<String>().apply { addAll(before.sites.ifEmpty { listOf("") }) }
    var note by mutableStateOf(before.note)
    var neverToPc by mutableStateOf(before.neverToPc)
    var generating by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf<String?>(null)

    override fun clear() {
        seen = null
        before = Login()
        title = ""
        username = ""
        password = ""
        sites.clear()
        note = ""
        problem = null
    }

    val empty get() = title.isBlank() && username.isBlank() && password.isEmpty() && sites.all { it.isBlank() } && note.isBlank()

    fun login() = before.copy(
        title = title.trim(), username = username.trim(), password = password, sites = sites.map(::address).filter { it.isNotEmpty() }.distinct(), note = note, neverToPc = neverToPc,
        // For a login that is there already, the vault sees to this.
        passwordAt = if (seen == null && password.isNotEmpty()) System.currentTimeMillis() else before.passwordAt,
    )

    /** One that was there already stays as it is. */
    private fun address(typed: String) = typed.trim().let { if (it.isEmpty() || it in before.sites || "://" in it) it else "https://$it" }
}

@Composable
internal fun EditScreen(vault: Vault, id: String?, onBack: () -> Unit) = Page(if (id == null) "New login" else "Edit login", onBack) {
    val scope = keptScope()
    val draft = kept("draft") { Draft(id?.let { vault.logins.value.firstOrNull { saved -> saved.id == id } }) }
    if (id != null && draft.seen == null || !draft.usable) {
        Text("This login was changed on another device just now. Go back and look at it first.")
        return@Page
    }
    PlainField("Title", draft.title, { draft.title = it }, capitals = KeyboardCapitalization.Sentences)
    PlainField("Username", draft.username, { draft.username = it }, type = KeyboardType.Email)
    val password = @Composable { modifier: Modifier -> SecretField("Password", draft.password, { draft.password = it }, modifier) }
    val generate = @Composable { modifier: Modifier -> SecondButton(onClick = { draft.generating = !draft.generating }, modifier.heightIn(min = 56.dp)) { Text("Generate") } }
    if (LocalDensity.current.fontScale > 1.3f) {
        password(Modifier)
        generate(Wide)
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        password(Modifier.weight(1f))
        generate(Modifier)
    }
    if (draft.generating) Generator { made ->
        draft.password = made
        draft.generating = false
    }
    draft.sites.forEachIndexed { i, site ->
        PlainField(
            if (i == 0) "Site" else "Site ${i + 1}", site, { draft.sites[i] = it }, type = KeyboardType.Uri, style = MonoText,
            trailing = if (draft.sites.size > 1) { { IconAction(TIcons.Close, "Remove this site", onClick = { draft.sites.removeAt(i) }) } } else null,
        )
    }
    LinkButton("Add another site", { draft.sites += "" }, goes = false, icon = TIcons.Add)
    PlainField("Note", draft.note, { draft.note = it }, capitals = KeyboardCapitalization.Sentences, singleLine = false, placeholder = "Optional")
    Rule()
    LabeledRow("Never send to a PC", supporting = "For your bank and your main Google account") {
        Switch(draft.neverToPc, { draft.neverToPc = it }, Modifier.semantics { contentDescription = "Never send to a PC" })
    }
    if (draft.seen != null) Detail("T keeps the password that you replace, under “Old passwords”.")
    ToBottom()
    Problem(draft.problem)
    WorkButton("Save", draft.busy, !draft.empty) {
        draft.busy = true
        scope.launch {
            draft.problem = try {
                vault.save(draft.seen, draft.login()).problem()
            } catch (_: IllegalArgumentException) {
                "This is too much for one login. Make the note shorter."
            }
            draft.busy = false
            if (draft.problem == null) onBack()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Generator(isMain: Boolean = false, onUse: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var rules by kept("rules") { mutableStateOf(PasswordRules()) }
    var made by kept("made") { mutableStateOf(PasswordGenerator.generate(rules)) }
    fun change(new: PasswordRules) {
        rules = new
        made = PasswordGenerator.generate(new)
    }
    Rule()
    Text(made, style = MonoText)
    Text("${rules.length} characters", style = MaterialTheme.typography.labelLarge)
    Slider(
        rules.length.toFloat(), { it.roundToInt().let { length -> if (length != rules.length) change(rules.copy(length = length)) } },
        Modifier.semantics { contentDescription = "Length" }, valueRange = 8f..64f,
        thumb = { Canvas(Modifier.size(20.dp)) { drawStop(center.x, center.y, 9f) } },
        colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // The last kind that is on stays on.
        fun kind(new: PasswordRules.() -> PasswordRules) = runCatching { rules.new() }.getOrNull()?.let(::change) ?: Unit
        ChoiceChip(rules.upperCase, { kind { copy(upperCase = !upperCase) } }, "ABC")
        ChoiceChip(rules.lowerCase, { kind { copy(lowerCase = !lowerCase) } }, "abc")
        ChoiceChip(rules.digits, { kind { copy(digits = !digits) } }, "123")
        ChoiceChip(rules.symbols, { kind { copy(symbols = !symbols) } }, "#$&")
        ChoiceChip(rules.noLookAlikes, { change(rules.copy(noLookAlikes = !rules.noLookAlikes)) }, "No look-alikes (l, 1, O, 0)")
    }
    LinkButton("Another one", { change(rules) }, goes = false, icon = TIcons.Refresh)
    if (isMain) PrimaryButton(onClick = { onUse(made) }, Wide) { Text("Use this password") }
    else {
        SecondButton(onClick = { onUse(made) }, Wide) { Text("Use this password") }
        Rule()
    }
}
