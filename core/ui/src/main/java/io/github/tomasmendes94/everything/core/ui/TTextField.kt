package io.github.tomasmendes94.everything.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** The field of T: its name above it, a line around it that turns blue while you type. */
@Composable
fun TTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value, onValueChange, modifier.fieldSize(isError), enabled, textStyle = textStyle.copy(color = textColor(enabled)),
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        visualTransformation = visualTransformation, interactionSource = interaction, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    ) { Around(it, value.isEmpty(), focused, isError, enabled, label, placeholder, leadingIcon, trailingIcon, supportingText) }
}

@Composable
fun TTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value, onValueChange, modifier.fieldSize(isError), enabled, textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor(enabled)),
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine,
        interactionSource = interaction, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    ) { Around(it, value.text.isEmpty(), focused, isError, enabled, label, placeholder, null, trailingIcon, null) }
}

private fun Modifier.fieldSize(isError: Boolean) = defaultMinSize(minWidth = 160.dp).semantics { if (isError) error("Not right yet") }

@Composable
private fun textColor(enabled: Boolean) = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

/** The label is part of the field, so that a screen reader says it, and a tap on it starts the typing. */
@Composable
private fun Around(
    text: @Composable () -> Unit, isEmpty: Boolean, focused: Boolean, isError: Boolean, enabled: Boolean, label: @Composable (() -> Unit)?, placeholder: @Composable (() -> Unit)?,
    leading: @Composable (() -> Unit)?, trailing: @Composable (() -> Unit)?, supporting: @Composable (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val line = if (isError) colors.error else if (focused) colors.primary else if (enabled) colors.outline else colors.outlineVariant
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        label?.let { ProvideTextStyle(MaterialTheme.typography.labelMedium, it) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).background(if (enabled) colors.surface else colors.surfaceVariant, ControlShape)
                .border(if (isError || focused) 2.dp else 1.dp, line, ControlShape).padding(start = 14.dp, end = if (trailing == null) 14.dp else 4.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { leading?.invoke() }
            Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                if (isEmpty && placeholder != null) CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { ProvideTextStyle(MaterialTheme.typography.bodyLarge, placeholder) }
                text()
            }
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) { trailing?.invoke() }
        }
        supporting?.let {
            CompositionLocalProvider(LocalContentColor provides if (isError) colors.error else colors.onSurfaceVariant) { ProvideTextStyle(MaterialTheme.typography.bodySmall, it) }
        }
    }
}
