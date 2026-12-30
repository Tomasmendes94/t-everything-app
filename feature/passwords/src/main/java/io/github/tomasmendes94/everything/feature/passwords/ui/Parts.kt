package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.MonoText
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.feature.passwords.domain.differences
import io.github.tomasmendes94.everything.feature.passwords.domain.differing
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.shown
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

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

/** What a [WorkButton] does: what the screen is for, what you can do as well, or something that takes away. */
internal enum class Kind { MAIN, SECOND, RED }

/** A button for something that can take a second or two. */
@Composable
internal fun WorkButton(label: String, busy: Boolean, enabled: Boolean = true, kind: Kind = Kind.MAIN, onClick: () -> Unit) {
    val text: @Composable RowScope.() -> Unit = { Text(if (busy) "One moment…" else label, textAlign = TextAlign.Center) }
    val on = enabled && !busy
    when (kind) {
        Kind.MAIN -> PrimaryButton(onClick, Wide, on, text)
        Kind.SECOND -> SecondButton(onClick, Wide, on, text)
        Kind.RED -> DangerButton(onClick, Wide, on, text)
    }
}

/** The buttons of this module are as wide as the form. */
internal val Wide = Modifier.fillMaxWidth()

/** For a password. The keyboard gives no suggestions for it. */
@Composable
internal fun SecretField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supporting: String? = null,
    placeholder: String? = null,
    onDone: (() -> Unit)? = null,
) {
    var shown by remember { mutableStateOf(false) }
    val used = LocalUsed.current
    TTextField(
        value,
        {
            used()
            onChange(it)
        },
        modifier.fillMaxWidth(), enabled, label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } },
        textStyle = MonoText,
        trailingIcon = { ShowButton(shown, label) { shown = !shown } },
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, if (onDone == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
        singleLine = true,
    )
}

/** For anything else that you type here. */
@Composable
internal fun PlainField(
    label: String?,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    type: KeyboardType = KeyboardType.Text,
    capitals: KeyboardCapitalization = KeyboardCapitalization.None,
    singleLine: Boolean = true,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    placeholder: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val used = LocalUsed.current
    TTextField(
        value,
        {
            used()
            onChange(it)
        },
        modifier.fillMaxWidth(), label = label?.let { { Text(it) } }, placeholder = placeholder?.let { { Text(it) } }, leadingIcon = leading, trailingIcon = trailing,
        singleLine = singleLine, maxLines = if (singleLine) 1 else 8, textStyle = style,
        keyboardOptions = KeyboardOptions(capitals, autoCorrectEnabled = false, type),
    )
}

@Composable
internal fun SearchField(query: String, onQuery: (String) -> Unit) = PlainField(
    null, query, onQuery, placeholder = "Search logins", leading = { TIcon(TIcons.Search, "Search") },
    trailing = if (query.isEmpty()) null else { { IconAction(TIcons.Close, "Clear", onClick = { onQuery("") }) } },
)

@Composable
internal fun ShowButton(shown: Boolean, what: String, onClick: () -> Unit) =
    IconAction(if (shown) TIcons.Hide else TIcons.Show, if (shown) "Hide $what" else "Show $what", onClick)

@Composable
internal fun CopyButton(what: String, onClick: () -> Unit) = IconAction(TIcons.Copy, "Copy $what", onClick)

/** Copies, and says so in [snackbar]. */
@Composable
internal fun copying(snackbar: SnackbarHostState): (String) -> Unit {
    val context = LocalContext.current
    val scope = keptScope()
    return { text ->
        context.copy(text)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar("Copied. T clears it after a minute.")
        }
    }
}

internal const val DOTS = "••••••••"

@Composable
internal fun SecretText(text: String, shown: Boolean) = Text(if (shown) text else DOTS, style = MonoText)

/** The first letter of a login, in place of a picture: T does not ask any site for one, because that would tell which logins you have. */
@Composable
internal fun Letter(name: String) =
    Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small), Alignment.Center) {
        Text(name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp), color = Tone.Navy.ink)
    }

/** What stays above a list, as wide as the list. */
@Composable
internal fun AboveList(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
    Column(Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = GUTTER, vertical = 12.dp), Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun ListOfLogins(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    LazyColumn(Modifier.widthIn(max = FORM_WIDTH).fillMaxSize(), state, PaddingValues(start = GUTTER, end = GUTTER, top = 4.dp, bottom = 24.dp), content = content)
}

/** A login in a list. [places] is where it is for, [more] what else to know about it. */
@Composable
internal fun LoginRow(saved: Saved, places: String, onClick: () -> Unit, more: List<String> = emptyList(), tag: String? = null, end: @Composable () -> Unit = {}) = TRow(onClick) {
    val login = saved.shown
    val mono = MonoText.fontFamily
    val detail = buildAnnotatedString {
        listOf(login.username, places).filter { it.isNotBlank() && it != login.name }.distinct().plus(more).forEachIndexed { i, text ->
            if (i > 0) append(" · ")
            if (text == places) withStyle(SpanStyle(fontFamily = mono)) { append(text) } else append(text)
        }
    }
    Letter(login.name)
    Column(Modifier.weight(1f)) {
        Text(login.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (tag != null) Tag(tag, Tone.Good)
        if (saved.versions.size > 1) Tag("Two versions", Tone.Warn)
    }
    end()
}

/** A [Note] with more in it than one text. */
@Composable
internal fun Notice(tone: Tone, title: String, content: @Composable ColumnScope.() -> Unit) = Note(tone) {
    Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (tone === Tone.Warn || tone === Tone.Bad) TIcon(TIcons.Warning, null, tint = tone.ink)
        Text(title, style = MaterialTheme.typography.titleSmall, color = tone.ink)
    }
    ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
}

/** One thing to know before you approve. Every approval has them in the same order: who asks, where, which login, what happens, and then you decide. */
@Composable
internal fun Step(number: Int, label: String, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("$number · $label", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
        end()
    }
    Rule()
}

/** The site that asks above the saved one that is most like it, with the letters that are not the same marked. */
@Composable
internal fun Hosts(asking: String, saved: List<String>) {
    val like = saved.minByOrNull { host -> differing(asking, host).let { (here, there) -> here.size + there.size } } ?: return
    val (here, there) = differing(asking, like)
    Column {
        Rule()
        Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
            Host("Site asking", asking, here, Tone.Bad)
            Host("Saved host", like, there, Tone.Good)
        }
        Rule()
    }
}

/** Both start at the same place, so that the letters are under each other. */
@Composable
private fun Host(label: String, host: String, marked: Set<Int>, tone: Tone) {
    val name = @Composable { modifier: Modifier -> Text(label, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    val text = buildAnnotatedString {
        host.forEachIndexed { i, letter ->
            if (i in marked) withStyle(SpanStyle(tone.ink, fontWeight = FontWeight.Bold, background = tone.soft, textDecoration = TextDecoration.Underline)) { append(letter) } else append(letter)
        }
    }
    if (LocalDensity.current.fontScale > 1.3f) Column {
        name(Modifier)
        Text(text, style = MonoText)
    } else Row {
        name(Modifier.width(92.dp).alignByBaseline())
        Text(text, Modifier.weight(1f).alignByBaseline(), style = MonoText)
    }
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
        dismissButton = { QuietButton("Cancel", onDismiss) },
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
    Rule()
    Row(Modifier.fillMaxWidth().then(if (many) Modifier.horizontalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(20.dp)) {
        sides.forEachIndexed { index, side ->
            Column(if (many) Modifier.width(220.dp) else Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Text(side.title, style = MaterialTheme.typography.titleMedium)
                if (side.detail.isNotEmpty()) Text(side.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                SecondButton(side.onChoose, Wide, enabled) { Text(side.action, textAlign = TextAlign.Center) }
            }
        }
    }
    if (differences.any { it.secret }) LinkButton(if (shown) "Hide the passwords" else "Show the passwords", { shown = !shown }, goes = false)
}
