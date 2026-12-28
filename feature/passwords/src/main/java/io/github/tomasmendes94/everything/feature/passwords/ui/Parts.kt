package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.R
import io.github.tomasmendes94.everything.feature.passwords.domain.differences
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
private val MOMENT = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

internal fun date(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DAY)
internal fun moment(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(MOMENT)

internal fun count(number: Int, one: String, more: String = one + "s") = if (number == 1) "1 $one" else "$number $more"

/** What went wrong, or null. [wrong]: when the secret was not the right one. */
internal fun VaultResult.problem(wrong: String = "That is not your master password."): String? = when (this) {
    VaultResult.DONE -> null
    VaultResult.WRONG_SECRET -> wrong
    VaultResult.LOCKED -> "The vault was locked in the meantime. Nothing was saved."
    VaultResult.NO_CONNECTION -> "T got no answer from the cloud. Try again when you have a connection."
    VaultResult.CHANGED_MEANWHILE -> "This was changed on another device in the meantime, so nothing was saved. Look at it again first."
    VaultResult.SIGN_IN_FIRST -> "Google wants you to sign in again first. Nothing was changed."
    VaultResult.NOT_WRITTEN -> "T could not write on this device. Is its storage full? Nothing was saved."
}

/** For a change of the master password: the answer of the cloud can get lost after it did the work. */
internal fun VaultResult.newPasswordProblem(wrong: String = "That is not your master password."): String? =
    if (this == VaultResult.NO_CONNECTION) "T got no answer from the cloud, so it is not sure which master password works now: the old one or the new one. Remember both, and try again when you have a connection."
    else problem(wrong)

@Composable
internal fun Detail(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Problem(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error)
}

/** A button for something that can take a second or two. */
@Composable
internal fun WorkButton(label: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, enabled = enabled && !busy) { Text(if (busy) "One moment…" else label) }

/** For a password. The keyboard gives no suggestions for it. */
@Composable
internal fun SecretField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supporting: String? = null,
    onDone: (() -> Unit)? = null,
) {
    var shown by remember { mutableStateOf(false) }
    val used = LocalUsed.current
    // As TTextField, which has no place for hidden text.
    OutlinedTextField(
        value,
        {
            used()
            onChange(it)
        },
        modifier.fillMaxWidth(), enabled, label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        trailingIcon = { ShowButton(shown, label) { shown = !shown } },
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, if (onDone == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
        singleLine = true, shape = RoundedCornerShape(18.dp),
        colors = MaterialTheme.colorScheme.surfaceContainer.let { soft ->
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = soft, focusedContainerColor = MaterialTheme.colorScheme.surface, disabledContainerColor = soft,
                unfocusedBorderColor = Color.Transparent, disabledBorderColor = Color.Transparent,
            )
        },
    )
}

/** For anything else that you type here. */
@Composable
internal fun PlainField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    type: KeyboardType = KeyboardType.Text,
    capitals: KeyboardCapitalization = KeyboardCapitalization.None,
    singleLine: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val used = LocalUsed.current
    TTextField(
        value,
        {
            used()
            onChange(it)
        },
        modifier.fillMaxWidth(), label = { Text(label) }, trailingIcon = trailing, singleLine = singleLine, maxLines = if (singleLine) 1 else 8,
        keyboardOptions = KeyboardOptions(capitals, autoCorrectEnabled = false, type),
    )
}

@Composable
internal fun ShowButton(shown: Boolean, what: String, onClick: () -> Unit) = IconButton(onClick) {
    Icon(painterResource(if (shown) R.drawable.ic_hide else R.drawable.ic_show), contentDescription = if (shown) "Hide $what" else "Show $what", Modifier.size(22.dp))
}

@Composable
internal fun CopyButton(what: String, onClick: () -> Unit) = IconButton(onClick) {
    Icon(painterResource(R.drawable.ic_copy), contentDescription = "Copy $what", Modifier.size(22.dp))
}

internal const val DOTS = "••••••••"

@Composable
internal fun SecretText(text: String, shown: Boolean) = Text(
    if (shown) text else DOTS,
    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (shown) FontFamily.Monospace else FontFamily.Default),
)

/** The first letter of a login, in place of a picture: T does not ask any site for one, because that would tell which logins you have. */
@Composable
internal fun Letter(name: String) = Box(Modifier.size(40.dp).background(Tone.Indigo.soft, CircleShape), Alignment.Center) {
    Text(name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", style = MaterialTheme.typography.titleMedium, color = Tone.Indigo.ink)
}

/** Asks before something that cannot be undone. */
@Composable
internal fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val used = LocalUsed.current
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                used()
                onConfirm()
            }) { Text(action, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One of the logins to choose from. [login] is null when it was deleted there. */
internal class Side(val title: String, val detail: String, val login: Login?, val action: String, val onChoose: () -> Unit)

/** Only what is not the same, next to each other. Passwords show after a tap. */
@Composable
internal fun SideBySide(sides: List<Side>, enabled: Boolean) {
    val differences = remember(sides.map { it.login }) { differences(sides.map { it.login }) }
    var shown by remember { mutableStateOf(false) }
    if (differences.isEmpty() && sides.all { it.login != null }) Detail("They differ in something that this version of T does not show.")
    val many = sides.size > 2
    Row(Modifier.fillMaxWidth().then(if (many) Modifier.horizontalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(8.dp)) {
        sides.forEachIndexed { index, side ->
            Tile(if (many) Modifier.width(220.dp) else Modifier.weight(1f)) {
                Text(side.title, style = MaterialTheme.typography.titleMedium)
                Text(side.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (side.login == null) Text("Deleted on this device")
                differences.forEach { difference ->
                    val value = difference.values[index] ?: return@forEach
                    Column {
                        Text(difference.what, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        when {
                            value.isEmpty() -> Text("None")
                            difference.secret -> SecretText(value, shown)
                            else -> Text(value)
                        }
                    }
                }
                FilledTonalButton(side.onChoose, enabled = enabled) { Text(side.action) }
            }
        }
    }
    if (differences.any { it.secret }) TextButton(onClick = { shown = !shown }) { Text(if (shown) "Hide the passwords" else "Show the passwords") }
}
