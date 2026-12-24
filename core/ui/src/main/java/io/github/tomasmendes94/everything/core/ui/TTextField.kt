package io.github.tomasmendes94.everything.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

private val FieldShape = RoundedCornerShape(18.dp)

/** A soft field, with a line around it only while you type in it. */
@Composable
private fun fieldColors() = softColor().let { soft ->
    OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = soft, focusedContainerColor = MaterialTheme.colorScheme.surface, disabledContainerColor = soft, errorContainerColor = soft,
        unfocusedBorderColor = Color.Transparent, disabledBorderColor = Color.Transparent,
    )
}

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
) = OutlinedTextField(
    value, onValueChange, modifier, enabled, label = label?.let { { it() } }, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
    supportingText = supportingText, isError = isError, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
    singleLine = singleLine, maxLines = maxLines, minLines = minLines, shape = FieldShape, colors = fieldColors(),
)

@Composable
fun TTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
) = OutlinedTextField(
    value, onValueChange, modifier, enabled, label = label?.let { { it() } }, isError = isError, keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions, singleLine = singleLine, shape = FieldShape, colors = fieldColors(),
)
