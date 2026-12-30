package io.github.tomasmendes94.everything.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val Inside = PaddingValues(horizontal = 18.dp, vertical = 8.dp)

/** What this screen is for. There is one on a screen. */
@Composable
fun PrimaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Button(
    onClick, modifier.heightIn(min = 52.dp), enabled, ControlShape, contentPadding = Inside, content = content,
    colors = ButtonDefaults.buttonColors(disabledContainerColor = MaterialTheme.colorScheme.outlineVariant, disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant),
)

/** What you can do as well. */
@Composable
fun SecondButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Button(
    onClick, modifier.heightIn(min = 52.dp), enabled, ControlShape, contentPadding = Inside, content = content,
    colors = ButtonDefaults.buttonColors(
        MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    border = if (enabled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
)

/** Deletes something, or takes a right away. Keep it away from the others. */
@Composable
fun DangerButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = OutlinedButton(
    onClick, modifier.heightIn(min = 52.dp), enabled, ControlShape, contentPadding = Inside, content = content,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    border = BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
)

/** Leaves things as they are: skip, not now, got it. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    TextButton(onClick, modifier, enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(text) }

/** Words in blue that take you to another screen when [goes], or else do something here. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, goes: Boolean = true, @DrawableRes icon: Int? = null, enabled: Boolean = true) =
    TextButton(onClick, modifier, enabled, contentPadding = PaddingValues(horizontal = 4.dp)) {
        if (icon != null) TIcon(icon, null, Modifier.padding(end = 8.dp).size(22.dp))
        Text(text, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (goes) TIcon(TIcons.Arrow, null, Modifier.padding(start = 4.dp).size(20.dp))
    }

/** For an icon in front of the words of a button. */
@Composable
fun ButtonIcon(@DrawableRes icon: Int) = TIcon(icon, null, Modifier.padding(end = 8.dp).size(22.dp))

/** An icon that you can tap. */
@Composable
fun IconAction(@DrawableRes icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface, enabled: Boolean = true) =
    IconButton(onClick, modifier.size(48.dp), enabled) { TIcon(icon, description, tint = if (enabled) tint else MaterialTheme.colorScheme.outlineVariant) }
