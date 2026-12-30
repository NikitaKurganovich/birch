package dev.babananick.birch.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions as ComposeKeyboardActions
import androidx.compose.foundation.text.KeyboardOptions as ComposeKeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange as ComposeTextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction as ComposeImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization as ComposeKeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType as ComposeKeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation as ComposeVisualTransformation
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.TextContentType
import dev.babananick.birch.core.widgets.TextFieldBuffer
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformation
import dev.babananick.birch.core.widgets.VisualTransformations

@Composable
@UiComposable
internal fun ComposeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    readOnly: Boolean,
    isError: Boolean,
    singleLine: Boolean,
    minLines: Int,
    maxLines: Int,
    textStyle: TextStyle,
    keyboardOptions: KeyboardOptions,
    onImeAction: (ImeAction) -> Boolean,
    inputTransformation: InputTransformation?,
    visualTransformation: VisualTransformation,
    placeholder: String?,
    placeholderColor: Color?,
    cursorColor: Color?,
    selectionColor: Color?,
    contentDescription: String?,
    selection: TextRange?,
    onSelectionChange: ((TextRange) -> Unit)?,
    onFocusChanged: (Boolean) -> Unit,
    requestFocusVersion: Int,
    clearFocusVersion: Int,
) {
    var editor by remember {
        mutableStateOf(TextFieldValue(value, selection?.toCompose() ?: ComposeTextRange(value.length)))
    }
    var committed by remember { mutableStateOf(editor) }
    // Keep the IME's preedit intact. An accepted echo already has the editor's selection.
    val display = if (editor.composition != null) editor else editor.copy(
        text = value,
        selection = selection?.toCompose() ?: editor.selection,
    )
    SideEffect {
        if (display.composition == null) {
            editor = display
            committed = display
        }
    }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val reportFocus by rememberUpdatedState(onFocusChanged)
    var focused by remember { mutableStateOf(false) }
    var lastFocusRequest by remember { mutableIntStateOf(0) }
    var lastFocusClear by remember { mutableIntStateOf(0) }
    LaunchedEffect(requestFocusVersion, clearFocusVersion) {
        val request = requestFocusVersion != 0 && lastFocusRequest != requestFocusVersion
        val clear = clearFocusVersion != 0 && lastFocusClear != clearFocusVersion
        lastFocusRequest = requestFocusVersion
        lastFocusClear = clearFocusVersion
        if (clear) {
            if (focused) focusManager.clearFocus()
        } else if (request && enabled) {
            focusRequester.requestFocus()
        }
    }

    val dispatchImeAction by rememberUpdatedState(onImeAction)
    val keyboardActions = remember {
        ComposeKeyboardActions(
            onDone = { if (!dispatchImeAction(ImeAction.Done)) defaultKeyboardAction(ComposeImeAction.Done) },
            onGo = { if (!dispatchImeAction(ImeAction.Go)) defaultKeyboardAction(ComposeImeAction.Go) },
            onNext = { if (!dispatchImeAction(ImeAction.Next)) defaultKeyboardAction(ComposeImeAction.Next) },
            onPrevious = { if (!dispatchImeAction(ImeAction.Previous)) defaultKeyboardAction(ComposeImeAction.Previous) },
            onSearch = { if (!dispatchImeAction(ImeAction.Search)) defaultKeyboardAction(ComposeImeAction.Search) },
            onSend = { if (!dispatchImeAction(ImeAction.Send)) defaultKeyboardAction(ComposeImeAction.Send) },
        )
    }
    // The value-based editor only exposes named IME actions in KeyboardActions.
    val defaultSubmit = if (
        singleLine && keyboardOptions.imeAction == ImeAction.Default && keyboardOptions.keyboardType != KeyboardType.Search
    ) {
        Modifier.onPreviewKeyEvent {
            editor.composition == null && it.type == KeyEventType.KeyDown &&
                (it.key == Key.Enter || it.key == Key.NumPadEnter) && dispatchImeAction(ImeAction.Default)
        }
    } else {
        Modifier
    }

    val password = visualTransformation is VisualTransformations.Password
    val composeTransformation = remember(visualTransformation, singleLine) {
        visualTransformation.toCompose(singleLine)
    }
    val editorColor = textStyle.color.takeUnless { it == Color.Unspecified } ?: LocalContentColor.current
    val defaultSelection = LocalTextSelectionColors.current
    val selectionColors = if (selectionColor == null) defaultSelection else TextSelectionColors(
        handleColor = cursorColor ?: defaultSelection.handleColor,
        backgroundColor = selectionColor,
    )
    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        BasicTextField(
            value = display,
            onValueChange = { proposed ->
                if (enabled && (!readOnly || proposed.text == committed.text)) {
                    if (proposed.composition != null) {
                        editor = proposed
                    } else {
                        val previous = committed
                        val (text, range) = TextFieldBuffer.prepareUserEdit(
                            previousText = previous.text,
                            previousSelection = previous.selection.toBirch(),
                            proposedText = proposed.text,
                            proposedSelection = proposed.selection.toBirch(),
                            inputTransformation = inputTransformation,
                            singleLine = singleLine,
                        )
                        val accepted = proposed.copy(text = text, selection = range.toCompose())
                        editor = accepted
                        committed = accepted
                        if (text != previous.text) onValueChange(text)
                        if (accepted.selection != previous.selection) onSelectionChange?.invoke(range)
                    }
                }
            },
            modifier = modifier
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        reportFocus(focused)
                    }
                }
                .then(defaultSubmit)
                .semantics {
                    contentDescription?.let { this.contentDescription = it }
                    if (isError) error("")
                    keyboardOptions.contentType.toCompose(password)?.let { contentType = it }
                },
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = textStyle.copy(color = editorColor),
            cursorBrush = SolidColor(cursorColor ?: editorColor),
            visualTransformation = composeTransformation,
            keyboardOptions = keyboardOptions.toCompose(password),
            keyboardActions = keyboardActions,
            decorationBox = { innerTextField ->
                if (placeholder == null) {
                    innerTextField()
                } else {
                    Box(propagateMinConstraints = true) {
                        if (display.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = textStyle.copy(
                                    color = placeholderColor ?: editorColor.copy(alpha = editorColor.alpha * 0.6f),
                                ),
                                maxLines = maxLines,
                                softWrap = !singleLine,
                            )
                        }
                        innerTextField()
                    }
                }
            },
        )
    }
}

private fun ComposeTextRange.toBirch(): TextRange = TextRange(start, end)

private fun TextRange.toCompose(): ComposeTextRange = ComposeTextRange(start, end)

private fun VisualTransformation.toCompose(singleLine: Boolean): ComposeVisualTransformation {
    if (this is VisualTransformations.Password) return PasswordVisualTransformation(mask)
    if (this === VisualTransformations.None && !singleLine) return ComposeVisualTransformation.None
    return ComposeVisualTransformation { original ->
        val transformed = filter(original.text)
        val displayText = if (singleLine) transformed.text.replace('\n', ' ').replace('\r', ' ') else transformed.text
        TransformedText(
            AnnotatedString(displayText),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    transformed.offsetMapping.originalToTransformed(offset)

                override fun transformedToOriginal(offset: Int): Int =
                    transformed.offsetMapping.transformedToOriginal(offset)
            },
        )
    }
}

private fun KeyboardOptions.toCompose(password: Boolean): ComposeKeyboardOptions = ComposeKeyboardOptions(
    keyboardType = if (password && keyboardType != KeyboardType.NumberPassword) {
        ComposeKeyboardType.Password
    } else {
        when (keyboardType) {
            KeyboardType.Text, KeyboardType.Search -> ComposeKeyboardType.Text
            KeyboardType.Ascii -> ComposeKeyboardType.Ascii
            KeyboardType.Number -> ComposeKeyboardType.Number
            KeyboardType.Decimal -> ComposeKeyboardType.Decimal
            KeyboardType.Phone -> ComposeKeyboardType.Phone
            KeyboardType.Uri -> ComposeKeyboardType.Uri
            KeyboardType.Email -> ComposeKeyboardType.Email
            KeyboardType.Password -> ComposeKeyboardType.Password
            KeyboardType.NumberPassword -> ComposeKeyboardType.NumberPassword
        }
    },
    capitalization = when (capitalization) {
        KeyboardCapitalization.None -> ComposeKeyboardCapitalization.None
        KeyboardCapitalization.Characters -> ComposeKeyboardCapitalization.Characters
        KeyboardCapitalization.Words -> ComposeKeyboardCapitalization.Words
        KeyboardCapitalization.Sentences -> ComposeKeyboardCapitalization.Sentences
    },
    autoCorrectEnabled = if (password) false else autoCorrect ?: spellCheck,
    imeAction = when (imeAction) {
        ImeAction.Default -> if (keyboardType == KeyboardType.Search) ComposeImeAction.Search else ComposeImeAction.Default
        ImeAction.None -> ComposeImeAction.None
        ImeAction.Go -> ComposeImeAction.Go
        ImeAction.Search -> ComposeImeAction.Search
        ImeAction.Send -> ComposeImeAction.Send
        ImeAction.Previous -> ComposeImeAction.Previous
        ImeAction.Next -> ComposeImeAction.Next
        ImeAction.Done -> ComposeImeAction.Done
    },
)

private fun TextContentType?.toCompose(password: Boolean): ContentType? = when (this) {
    null -> if (password) ContentType.Password else null
    TextContentType.None -> null
    TextContentType.Username -> ContentType.Username
    TextContentType.Password -> ContentType.Password
    TextContentType.NewPassword -> ContentType.NewPassword
    TextContentType.EmailAddress -> ContentType.EmailAddress
    TextContentType.PhoneNumber -> ContentType.PhoneNumber
    TextContentType.OneTimeCode -> ContentType.SmsOtpCode
    TextContentType.Name -> ContentType.PersonFullName
    TextContentType.StreetAddress -> ContentType.PostalAddress
    TextContentType.PostalCode -> ContentType.PostalCode
    TextContentType.CreditCardNumber -> ContentType.CreditCardNumber
}
