package com.checkit.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import checkit.shared.generated.resources.Res
import checkit.shared.generated.resources.clear_text
import com.checkit.ui.tasks.views.ContentContainerAlpha

@Composable
fun AppOutlinedTextField(
    state: TextFieldState,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface
    ),
    placeholder: String? = null,
    placeholderStyle: TextStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = ContentContainerAlpha)),
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    clearEnabled: Boolean = false,
    readOnly: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    trailingIcon: @Composable (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
    isError: Boolean = false
) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        focusedBorderColor = Color.Transparent,
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        errorBorderColor = MaterialTheme.colorScheme.error,
        errorContainerColor = Color.Transparent,
        cursorColor = MaterialTheme.colorScheme.primary
    )
    val lineLimits = if (maxLines == 1) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines)
    }
    BasicTextField(
        state = state,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        interactionSource = interactionSource,
        textStyle = textStyle,
        lineLimits = lineLimits,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorator = TextFieldDecorator { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = state.text.toString(),
                innerTextField = innerTextField,
                enabled = enabled,
                singleLine = maxLines == 1,
                isError = isError,
                placeholder = if (placeholder != null) {
                    {
                        Text(
                            text = placeholder,
                            style = placeholderStyle
                        )
                    }
                } else null,
                trailingIcon = trailingIcon ?: if (clearEnabled) {
                    {
                        if (state.text.isNotEmpty()) {
                            IconButton(
                                onClick = { state.setTextAndPlaceCursorAtEnd("") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(Res.string.clear_text),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else null,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactionSource,
                contentPadding = contentPadding,
                colors = colors,
            )
        }
    )
}

@Composable
private fun rememberKeyboardActionHandler(keyboardActions: KeyboardActions): KeyboardActionHandler? {
    val scope = remember {
        object : androidx.compose.foundation.text.KeyboardActionScope {
            override fun defaultKeyboardAction(imeAction: androidx.compose.ui.text.input.ImeAction) {}
        }
    }
    return remember(keyboardActions) {
        if (keyboardActions == KeyboardActions.Default) null
        else KeyboardActionHandler { performDefault ->
            val handler = keyboardActions.onDone
                ?: keyboardActions.onSend
                ?: keyboardActions.onGo
                ?: keyboardActions.onNext
                ?: keyboardActions.onPrevious
                ?: keyboardActions.onSearch
            if (handler != null) {
                scope.handler()
            } else {
                performDefault()
            }
        }
    }
}

@Composable
fun AppOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface
    ),
    placeholder: String? = null,
    placeholderStyle: TextStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = ContentContainerAlpha)),
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    clearEnabled: Boolean = false,
    readOnly: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: @Composable (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
    isError: Boolean = false
) {
    val state = rememberTextFieldState(value)
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { newText ->
                if (newText != value) {
                    onValueChange(newText)
                }
            }
    }
    val onKeyboardAction = rememberKeyboardActionHandler(keyboardActions)
    AppOutlinedTextField(
        state = state,
        textStyle = textStyle,
        placeholder = placeholder,
        placeholderStyle = placeholderStyle,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        modifier = modifier,
        enabled = enabled,
        clearEnabled = clearEnabled,
        readOnly = readOnly,
        interactionSource = interactionSource,
        trailingIcon = trailingIcon,
        contentPadding = contentPadding,
        isError = isError
    )
}

@Composable
fun AppOutlinedTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface
    ),
    placeholder: String? = null,
    placeholderStyle: TextStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = ContentContainerAlpha)),
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    readOnly: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    visualTransformation: VisualTransformation = VisualTransformation.None,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
    isError: Boolean = false
) {
    val state = rememberTextFieldState(value.text, value.selection)
    LaunchedEffect(value.text, value.selection) {
        if (state.text.toString() != value.text || state.selection != value.selection) {
            state.edit {
                replace(0, length, value.text)
                selection = value.selection
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { TextFieldValue(state.text.toString(), state.selection) }
            .collect { newValue ->
                if (newValue != value) {
                    onValueChange(newValue)
                }
            }
    }
    val onKeyboardAction = rememberKeyboardActionHandler(keyboardActions)
    AppOutlinedTextField(
        state = state,
        textStyle = textStyle,
        placeholder = placeholder,
        placeholderStyle = placeholderStyle,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        interactionSource = interactionSource,
        contentPadding = contentPadding,
        isError = isError
    )
}
