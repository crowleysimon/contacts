package com.crowleysimon.contacts.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.ui.components.literalDigitChar
import com.crowleysimon.family.ui.input.literalDigit

/**
 * A focus-ringed single-line editor row. Up/Down hand focus back to the screen;
 * OK (or the IME's Done action) saves the draft. [numeric] fields consume
 * hardware digits literally so a T9 IME cannot turn a phone number into letters.
 */
@Composable
fun EditField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    onMoveFocus: (Int) -> Unit,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    testTag: String = "edit-field",
    onFocused: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface,
    )

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, bottom = 3.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    onFocused(it.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    val digit = event.nativeKeyEvent.literalDigitChar() ?: event.key.literalDigit()
                    if (digit != null) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            onValueChange(value.insertLiteralDigit(digit))
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> {
                            onMoveFocus(-1)
                            true
                        }

                        Key.DirectionDown -> {
                            onMoveFocus(1)
                            true
                        }

                        Key.DirectionCenter, Key.Enter -> {
                            onDone()
                            true
                        }

                        else -> false
                    }
                }
                .background(
                    color = if (focused) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = shape,
                )
                .border(
                    width = 2.dp,
                    color = if (focused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        androidx.compose.ui.graphics.Color.Transparent
                    },
                    shape = shape,
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
        )
    }
}

internal fun TextFieldValue.insertLiteralDigit(digit: Char): TextFieldValue {
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(start, text.length)
    val updated = text.substring(0, start) + digit + text.substring(end)
    return TextFieldValue(updated, selection = TextRange(start + 1))
}
