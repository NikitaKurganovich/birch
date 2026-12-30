package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReusableComposeNode
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle

/**
 * Bare native editor controlled by [value]. A user edit flows through [inputTransformation]
 * and single-line filtering before [onValueChange]. Update [value] to accept the edit.
 * [decorationBox] can place the editing leaf alongside custom decoration.
 */
@Composable
@BirchComposable
public fun BasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    inputTransformation: InputTransformation? = null,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    cursorColor: Color? = null,
    selectionColor: Color? = null,
    placeholder: String? = null,
    placeholderColor: Color? = null,
    contentDescription: String? = null,
    isError: Boolean = false,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
    decorationBox: (@Composable @BirchComposable (innerTextField: @Composable @BirchComposable () -> Unit) -> Unit)? = null,
): Unit = BasicTextFieldImpl(
    value = value,
    onValueChange = onValueChange,
    state = null,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    inputTransformation = inputTransformation,
    visualTransformation = visualTransformation,
    cursorColor = cursorColor,
    selectionColor = selectionColor,
    placeholder = placeholder,
    placeholderColor = placeholderColor,
    contentDescription = contentDescription,
    isError = isError,
    focusRequester = focusRequester,
    onFocusChanged = onFocusChanged,
    style = style,
    decorationBox = decorationBox,
)

/**
 * Bare native editor backed by [state]. User edits update text and selection immediately.
 * Programmatic [TextFieldState.edit] calls bypass input transformations.
 */
@Composable
@BirchComposable
public fun BasicTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    inputTransformation: InputTransformation? = null,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    cursorColor: Color? = null,
    selectionColor: Color? = null,
    placeholder: String? = null,
    placeholderColor: Color? = null,
    contentDescription: String? = null,
    isError: Boolean = false,
    style: StyleSpec? = null,
    decorationBox: (@Composable @BirchComposable (innerTextField: @Composable @BirchComposable () -> Unit) -> Unit)? = null,
): Unit = BasicTextFieldImpl(
    value = state.text,
    onValueChange = null,
    state = state,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    inputTransformation = inputTransformation,
    visualTransformation = visualTransformation,
    cursorColor = cursorColor,
    selectionColor = selectionColor,
    placeholder = placeholder,
    placeholderColor = placeholderColor,
    contentDescription = contentDescription,
    isError = isError,
    focusRequester = state.focusRequester,
    onFocusChanged = null,
    style = style,
    decorationBox = decorationBox,
)

@Composable
@BirchComposable
internal fun BasicTextFieldImpl(
    value: String,
    onValueChange: ((String) -> Unit)?,
    state: TextFieldState?,
    modifier: Modifier,
    enabled: Boolean,
    readOnly: Boolean,
    textStyle: TextStyle,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    singleLine: Boolean,
    minLines: Int,
    maxLines: Int,
    inputTransformation: InputTransformation?,
    visualTransformation: VisualTransformation,
    cursorColor: Color?,
    selectionColor: Color?,
    placeholder: String?,
    placeholderColor: Color?,
    contentDescription: String?,
    isError: Boolean,
    focusRequester: TextFieldFocusRequester?,
    onFocusChanged: ((Boolean) -> Unit)?,
    style: StyleSpec?,
    decorationBox: (@Composable @BirchComposable (innerTextField: @Composable @BirchComposable () -> Unit) -> Unit)?,
) {
    val effectiveMaxLines = if (singleLine) 1 else maxLines
    require(minLines >= 1 && minLines <= maxLines && minLines <= effectiveMaxLines) {
        "Expected 1 <= minLines <= maxLines, with one line in single-line mode."
    }

    val innerTextField: @Composable @BirchComposable () -> Unit = {
        val theme = LocalBirchTheme.current
        val inherited = LocalContentTextStyle.current
        val resolved = componentStyle(DefaultStyleKeys.BasicTextField, style)
        val themeText = theme.style(DefaultStyleKeys.Text)
        val foreground = style?.foreground
            ?: textStyle.color
            ?: style?.textStyle?.color
            ?: resolved.foreground
            ?: resolved.textStyle?.color
            ?: LocalContentForeground.current
            ?: inherited?.color
            ?: themeText?.foreground
            ?: themeText?.textStyle?.color
            ?: theme.getOrNull(BirchPresetThemes.OnSurface)
        val resolvedTextStyle = (inherited ?: TextStyle())
            .merge(resolved.textStyle ?: TextStyle())
            .merge(textStyle)
            .copy(color = foreground)
        val effectiveStyle = resolved.copy(foreground = foreground, textStyle = resolvedTextStyle)

        val selection = state?.selection
        val requestFocusVersion = focusRequester?.requestFocusVersion ?: 0
        val clearFocusVersion = focusRequester?.clearFocusVersion ?: 0
        val currentFocusListener = rememberUpdatedState(onFocusChanged)
        val focus = remember { FieldFocus() }
        val reportFocus: (Boolean) -> Unit = remember(focus) {
            { focused ->
                if (focus.active && focus.focused != focused) {
                    focus.focused = focused
                    focus.state?.isFocused = focused
                    currentFocusListener.value?.invoke(focused)
                }
            }
        }
        SideEffect {
            if (focus.state !== state) {
                focus.state?.isFocused = false
                focus.state = state
                state?.isFocused = focus.focused
            }
        }
        DisposableEffect(focus) {
            focus.active = true
            onDispose {
                focus.active = false
                if (focus.focused) {
                    focus.focused = false
                    focus.state?.isFocused = false
                    currentFocusListener.value?.invoke(false)
                }
                focus.state = null
            }
        }

        val changeValue: (String) -> Unit = remember(enabled, readOnly, state, onValueChange) {
            { acceptedText ->
                if (enabled && !readOnly) {
                    if (state != null) {
                        state.commitText(acceptedText)
                    } else {
                        onValueChange?.invoke(acceptedText)
                    }
                }
            }
        }
        val changeSelection: ((TextRange) -> Unit)? = if (state == null) null else remember(state, enabled) {
            { requested -> if (enabled) state.selection = requested.coercedIn(0, state.text.length) }
        }
        val imeAction: (ImeAction) -> Boolean = remember(enabled, readOnly, keyboardActions) {
            { action -> enabled && !readOnly && keyboardActions.dispatch(action) }
        }

        val direct = LocalBirchDirectRenderer.current
        if (direct != null) {
            direct.TextField(
                value = value,
                onValueChange = changeValue,
                modifier = modifier,
                style = effectiveStyle,
                enabled = enabled,
                readOnly = readOnly,
                isError = isError,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = effectiveMaxLines,
                textStyle = resolvedTextStyle,
                keyboardOptions = keyboardOptions,
                onImeAction = imeAction,
                inputTransformation = inputTransformation,
                visualTransformation = visualTransformation,
                placeholder = placeholder,
                placeholderColor = placeholderColor,
                cursorColor = cursorColor,
                selectionColor = selectionColor,
                contentDescription = contentDescription,
                selection = selection,
                onSelectionChange = changeSelection,
                onFocusChanged = reportFocus,
                requestFocusVersion = requestFocusVersion,
                clearFocusVersion = clearFocusVersion,
            )
        } else {
            val factory = LocalWidgetFactory.current
            val editRevision = if (state == null) remember { mutableIntStateOf(0) } else null
            val nodeChangeValue: (String) -> Unit = if (editRevision == null) changeValue else remember(changeValue, editRevision) {
                { acceptedText: String ->
                    changeValue(acceptedText)
                    editRevision.intValue += 1
                }
            }
            val revision = editRevision?.intValue
            ReusableComposeNode<BirchTextFieldNode, BirchApplier>(
                factory = { factory.textField() },
                update = {
                    set(value) { this.value = it }
                    set(nodeChangeValue) { this.onValueChange = it }
                    // The controlled value can remain unchanged when the model rejects an edit.
                    update(revision) { if (it != null) reconcileControlledValue() }
                    set(modifier) { this.modifier = it }
                    set(effectiveStyle) { this.style = it }
                    set(enabled) { this.enabled = it }
                    set(readOnly) { this.readOnly = it }
                    set(isError) { this.isError = it }
                    set(singleLine) { this.singleLine = it }
                    set(minLines) { this.minLines = it }
                    set(effectiveMaxLines) { this.maxLines = it }
                    set(resolvedTextStyle) { this.textStyle = it }
                    set(keyboardOptions) { this.keyboardOptions = it }
                    set(imeAction) { this.onImeAction = it }
                    set(inputTransformation) { this.inputTransformation = it }
                    set(visualTransformation) { this.visualTransformation = it }
                    set(placeholder) { this.placeholder = it }
                    set(placeholderColor) { this.placeholderColor = it }
                    set(cursorColor) { this.cursorColor = it }
                    set(selectionColor) { this.selectionColor = it }
                    set(contentDescription) { this.contentDescription = it }
                    set(selection) { this.selection = it }
                    set(changeSelection) { this.onSelectionChange = it }
                    set(reportFocus) { this.onFocusChanged = it }
                    set(requestFocusVersion) { this.requestFocusVersion = it }
                    set(clearFocusVersion) { this.clearFocusVersion = it }
                },
            )
        }
    }
    if (decorationBox == null) innerTextField() else decorationBox(innerTextField)
}

private class FieldFocus {
    var active = true
    var focused = false
    var state: TextFieldState? = null
}
