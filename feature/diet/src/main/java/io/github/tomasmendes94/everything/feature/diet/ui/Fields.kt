package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TTextField

/** A short amount. What is in it is selected when it opens, so that typing replaces it. */
@Composable
internal fun AmountField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Number,
    placeholder: String? = null,
    /** Behind the amount. */
    unit: String? = null,
    /** What the keyboard's button does. Without it, the button goes to the next field. */
    onDone: (() -> Unit)? = null,
) {
    var typed by remember { mutableStateOf(TextFieldValue(value)) }
    // The value can also change from outside: other grams change the calories.
    val shown = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length))
    TTextField(
        shown,
        {
            typed = it
            if (it.text != value) onChange(it.text)
        },
        modifier.onFocusChanged { if (it.isFocused) typed = shown.copy(selection = TextRange(0, value.length)) },
        label = { Text(label) }, singleLine = true, isError = isError, enabled = enabled,
        placeholder = placeholder?.let { { Text(it) } }, trailingIcon = unit?.let { { Quiet(it, Modifier.padding(end = 10.dp)) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    )
}

/** Whole numbers only. */
@Composable
internal fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    unit: String? = null,
    onDone: (() -> Unit)? = null,
) = AmountField(label, value, { text -> onChange(text.filter(Char::isDigit).take(5)) }, modifier, enabled = enabled, placeholder = placeholder, unit = unit, onDone = onDone)
