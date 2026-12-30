package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.RecoveryCode
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import kotlinx.coroutines.launch

/** The first time. The vault is only made at the end; the fingerprint is offered after that, because it needs an open vault. */
@Composable
internal fun SetUp(vault: Vault, onBack: () -> Unit) {
    val scope = keptScope()
    val new = kept("new") { NewPassword() }
    var chosen by kept("chosen") { mutableStateOf(false) }
    var busy by kept("busy") { mutableStateOf(false) }
    var problem by kept<MutableState<String?>>("problem") { mutableStateOf(null) }
    Page("Set up passwords", onBack) {
        if (!chosen) {
            Note(Tone.Navy, "Then open T there first, with a connection: your vault will show up here by itself.", title = "Do you have T’s passwords on another device already?")
            Text("Otherwise, choose a master password", style = MaterialTheme.typography.headlineSmall)
            Text("It opens your passwords on every device, and nobody can look it up for you.")
            NewPasswordFields(new)
            PrimaryButton(onClick = { chosen = true }, Wide, enabled = new.good) { Text("Next") }
        } else {
            NewSheet("Make the vault", busy, problem) { code ->
                busy = true
                scope.launch {
                    problem = when (val result = vault.create(new.first, code)) {
                        VaultResult.NO_CONNECTION -> "T got no answer from the cloud. Keep this sheet, and try again when you have a connection."
                        VaultResult.CHANGED_MEANWHILE -> "Another device made a vault just now. Go back and open that one."
                        else -> result.problem()
                    }
                    busy = false
                }
            }
        }
    }
}

/** A new recovery code: shows it, prints it, and gives it to [onConfirmed] once you typed a part of it from the sheet. */
@Composable
internal fun ColumnScope.NewSheet(action: String, busy: Boolean, problem: String?, onConfirmed: (RecoveryCode) -> Unit) {
    val context = LocalContext.current
    val code = kept("sheet") { RecoveryCode.random() }
    val groups = code.text.split("-")
    val asked = kept("asked") { groups.indices.shuffled().take(2).sorted() }
    val typed = asked.map { kept("group $it") { mutableStateOf("") } }
    var written by kept("written") { mutableStateOf(false) }

    if (!written) {
        Text("Your recovery code", style = MaterialTheme.typography.headlineSmall)
        Detail("It opens your vault when you have lost your devices or forgotten the master password.")
        Column(Wide.background(MaterialTheme.colorScheme.surfaceVariant)) {
            Rule()
            // One line per three groups, also with large letters.
            Text(
                groups.chunked(3).joinToString("\n") { it.joinToString("-") }, Wide.padding(horizontal = 12.dp, vertical = 18.dp), color = Tone.Navy.ink, textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(maxFontSize = 21.sp), softWrap = false, maxLines = 3, style = MonoText.copy(lineHeight = 1.6.em),
            )
            Rule()
        }
        Note(
            Tone.Warn, "Android can also save the sheet as a PDF. Then print that from another place and delete it from this device: whoever finds it can open your vault.",
            title = "Put it on paper, in two safe places",
        )
        ToBottom()
        PrimaryButton(onClick = { context.printSheet(code) }, Wide) { Text("Print the recovery sheet") }
        SecondButton(onClick = { written = true }, Wide) { Text("I have it on paper") }
    } else {
        Text("Is it on paper?", style = MaterialTheme.typography.headlineSmall)
        Text("Type these two groups of the code from your sheet.")
        asked.forEachIndexed { i, group ->
            PlainField("Group ${group + 1}", typed[i].value, { typed[i].value = it }, type = KeyboardType.Password, capitals = KeyboardCapitalization.Characters, style = MonoText)
        }
        val right = asked.indices.all { sameGroup(typed[it].value, groups[asked[it]]) }
        if (!right && typed.all { it.value.trim().length >= 4 }) Problem("That is not what the code says.")
        Problem(problem)
        WorkButton(action, busy, right) { onConfirmed(code) }
        QuietButton("Show the code again", { written = false }, Wide, enabled = !busy)
    }
}

/** With the letters that look like digits taken as those, as when you type the whole code. */
private fun sameGroup(typed: String, group: String) = typed.trim().uppercase().replace('O', '0').replace('I', '1').replace('L', '1') == group
