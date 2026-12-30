package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchContent
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.findLast
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size

/** Placement of an outlined text field's label. */
public enum class TextFieldLabelPosition {
    /** Overlaps the top edge of the outline with a chip painted to match the surface. */
    Floating,

    /** Sits above the outline, leaving the background visible around the label. */
    Above,
}

/** Filled text field controlled by [value] and [onValueChange]. */
@Composable
@BirchComposable
public fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: BirchContent? = null,
    placeholder: BirchContent? = null,
    leadingIcon: BirchContent? = null,
    trailingIcon: BirchContent? = null,
    prefix: BirchContent? = null,
    suffix: BirchContent? = null,
    supportingText: BirchContent? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
): Unit = DecoratedTextField(
    value = value,
    onValueChange = onValueChange,
    state = null,
    labelPosition = null,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    label = label,
    placeholder = placeholder,
    leadingIcon = leadingIcon,
    trailingIcon = trailingIcon,
    prefix = prefix,
    suffix = suffix,
    supportingText = supportingText,
    isError = isError,
    visualTransformation = visualTransformation,
    inputTransformation = inputTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    colors = colors,
    contentDescription = contentDescription,
    focusRequester = focusRequester,
    onFocusChanged = onFocusChanged,
    style = style,
)

/** Filled text field backed by [state]. */
@Composable
@BirchComposable
public fun TextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: BirchContent? = null,
    placeholder: BirchContent? = null,
    leadingIcon: BirchContent? = null,
    trailingIcon: BirchContent? = null,
    prefix: BirchContent? = null,
    suffix: BirchContent? = null,
    supportingText: BirchContent? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    style: StyleSpec? = null,
): Unit = DecoratedTextField(
    value = state.text,
    onValueChange = null,
    state = state,
    labelPosition = null,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    label = label,
    placeholder = placeholder,
    leadingIcon = leadingIcon,
    trailingIcon = trailingIcon,
    prefix = prefix,
    suffix = suffix,
    supportingText = supportingText,
    isError = isError,
    visualTransformation = visualTransformation,
    inputTransformation = inputTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    colors = colors,
    contentDescription = contentDescription,
    focusRequester = state.focusRequester,
    onFocusChanged = null,
    style = style,
)

/** Outlined text field controlled by [value] and [onValueChange]. */
@Composable
@BirchComposable
public fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: BirchContent? = null,
    placeholder: BirchContent? = null,
    leadingIcon: BirchContent? = null,
    trailingIcon: BirchContent? = null,
    prefix: BirchContent? = null,
    suffix: BirchContent? = null,
    supportingText: BirchContent? = null,
    isError: Boolean = false,
    labelPosition: TextFieldLabelPosition = TextFieldLabelPosition.Floating,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    focusRequester: TextFieldFocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    style: StyleSpec? = null,
): Unit = DecoratedTextField(
    value = value,
    onValueChange = onValueChange,
    state = null,
    labelPosition = labelPosition,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    label = label,
    placeholder = placeholder,
    leadingIcon = leadingIcon,
    trailingIcon = trailingIcon,
    prefix = prefix,
    suffix = suffix,
    supportingText = supportingText,
    isError = isError,
    visualTransformation = visualTransformation,
    inputTransformation = inputTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    colors = colors,
    contentDescription = contentDescription,
    focusRequester = focusRequester,
    onFocusChanged = onFocusChanged,
    style = style,
)

/** Outlined text field backed by [state]. */
@Composable
@BirchComposable
public fun OutlinedTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle(),
    label: BirchContent? = null,
    placeholder: BirchContent? = null,
    leadingIcon: BirchContent? = null,
    trailingIcon: BirchContent? = null,
    prefix: BirchContent? = null,
    suffix: BirchContent? = null,
    supportingText: BirchContent? = null,
    isError: Boolean = false,
    labelPosition: TextFieldLabelPosition = TextFieldLabelPosition.Floating,
    visualTransformation: VisualTransformation = VisualTransformations.None,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    colors: TextFieldColors? = null,
    contentDescription: String? = null,
    style: StyleSpec? = null,
): Unit = DecoratedTextField(
    value = state.text,
    onValueChange = null,
    state = state,
    labelPosition = labelPosition,
    modifier = modifier,
    enabled = enabled,
    readOnly = readOnly,
    textStyle = textStyle,
    label = label,
    placeholder = placeholder,
    leadingIcon = leadingIcon,
    trailingIcon = trailingIcon,
    prefix = prefix,
    suffix = suffix,
    supportingText = supportingText,
    isError = isError,
    visualTransformation = visualTransformation,
    inputTransformation = inputTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    colors = colors,
    contentDescription = contentDescription,
    focusRequester = state.focusRequester,
    onFocusChanged = null,
    style = style,
)

/**
 * Requests focus for an enabled decorated text field whose chrome received a tap.
 * Renderers call this on the field container's modifier after child tap handlers
 * have had the opportunity to consume the event. Returns true when handled.
 */
public fun Modifier.requestTextFieldFocusOnTap(): Boolean {
    val tap = findLast<TextFieldTapToFocus>() ?: return false
    tap.requester.requestFocus()
    return true
}

/** Indicates that a renderer should handle unconsumed taps to focus the attached text field. */
public val Modifier.hasTextFieldTapToFocus: Boolean get() = findLast<TextFieldTapToFocus>() != null

private data class TextFieldTapToFocus(val requester: TextFieldFocusRequester) : Modifier.Element

private val StructuralStyle = StyleSpec(
    background = SolidColor(Color.Transparent),
    cornerRadius = Dp.Zero,
    borderWidth = Dp.Zero,
    borderColor = Color.Transparent,
    opacity = 1f,
)

private enum class TextFieldInteraction {
    Disabled, Error, Focused, Unfocused;

    fun color(focused: Color, unfocused: Color, disabled: Color, error: Color): Color = when (this) {
        Disabled -> disabled
        Error -> error
        Focused -> focused
        Unfocused -> unfocused
    }
}

@Composable
@BirchComposable
private fun DecoratedTextField(
    value: String,
    onValueChange: ((String) -> Unit)?,
    state: TextFieldState?,
    labelPosition: TextFieldLabelPosition?,
    modifier: Modifier,
    enabled: Boolean,
    readOnly: Boolean,
    textStyle: TextStyle,
    label: BirchContent?,
    placeholder: BirchContent?,
    leadingIcon: BirchContent?,
    trailingIcon: BirchContent?,
    prefix: BirchContent?,
    suffix: BirchContent?,
    supportingText: BirchContent?,
    isError: Boolean,
    visualTransformation: VisualTransformation,
    inputTransformation: InputTransformation?,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    singleLine: Boolean,
    minLines: Int,
    maxLines: Int,
    colors: TextFieldColors?,
    contentDescription: String?,
    focusRequester: TextFieldFocusRequester?,
    onFocusChanged: ((Boolean) -> Unit)?,
    style: StyleSpec?,
) {
    val requester = focusRequester ?: remember { TextFieldFocusRequester() }
    var controlledFocus by remember { mutableStateOf(false) }
    val focused = state?.isFocused ?: controlledFocus
    val interaction = when {
        !enabled -> TextFieldInteraction.Disabled
        isError -> TextFieldInteraction.Error
        focused -> TextFieldInteraction.Focused
        else -> TextFieldInteraction.Unfocused
    }
    val outlined = labelPosition != null
    val key = if (outlined) DefaultStyleKeys.OutlinedTextField else DefaultStyleKeys.TextField
    val themed = componentStyle(key, null)
    val palette = colors ?: if (outlined) TextFieldDefaults.outlinedColors() else TextFieldDefaults.colors()
    val textColor = style?.foreground ?: textStyle.color ?: style?.textStyle?.color ?: interaction.color(
        palette.focusedTextColor, palette.unfocusedTextColor, palette.disabledTextColor, palette.errorTextColor,
    )
    val containerColor = interaction.color(
        palette.focusedContainerColor, palette.unfocusedContainerColor,
        palette.disabledContainerColor, palette.errorContainerColor,
    )
    val indicatorColor = style?.borderColor ?: interaction.color(
        palette.focusedIndicatorColor, palette.unfocusedIndicatorColor,
        palette.disabledIndicatorColor, palette.errorIndicatorColor,
    )
    val labelColor = interaction.color(
        palette.focusedLabelColor, palette.unfocusedLabelColor, palette.disabledLabelColor, palette.errorLabelColor,
    )

    val background = style?.background
        ?: themed.background?.takeIf { colors == null && it !is Paint.Solid }
        ?: SolidColor(containerColor)
    val unfocusedWidth = themed.borderWidth ?: TextFieldDefaults.IndicatorUnfocusedWidth
    val activeWidth = maxOf(unfocusedWidth.value, TextFieldDefaults.IndicatorFocusedWidth.value).dp
    val indicatorWidth = style?.borderWidth ?: when (interaction) {
        TextFieldInteraction.Disabled, TextFieldInteraction.Unfocused -> unfocusedWidth
        TextFieldInteraction.Error, TextFieldInteraction.Focused -> activeWidth
    }
    val indicatorSpace = style?.borderWidth ?: activeWidth
    val surface = StructuralStyle.copy(
        background = background,
        cornerRadius = style?.cornerRadius ?: themed.cornerRadius ?: TextFieldDefaults.CornerRadius,
        borderWidth = if (outlined) indicatorWidth else Dp.Zero,
        borderColor = if (outlined) indicatorColor else Color.Transparent,
    )
    val editorStyle = StructuralStyle.copy(
        foreground = textColor,
        textStyle = (themed.textStyle ?: TextStyle()).merge(style?.textStyle ?: TextStyle()),
    )
    val contentPadding = TextFieldDefaults.ContentPadding
    val floatingLabel = if (labelPosition == TextFieldLabelPosition.Floating) label else null
    val floatingLabelInset = if (floatingLabel != null) 12.dp else Dp.Zero
    val inputTopPadding = if (floatingLabel != null) 12.dp else contentPadding.top

    BasicTextFieldImpl(
        value = value,
        onValueChange = onValueChange,
        state = state,
        modifier = Modifier.grow(),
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
        cursorColor = if (interaction == TextFieldInteraction.Error) palette.errorCursorColor else palette.cursorColor,
        selectionColor = palette.selectionBackgroundColor,
        placeholder = null,
        placeholderColor = null,
        contentDescription = contentDescription,
        isError = isError,
        focusRequester = requester,
        onFocusChanged = if (state != null) null else { hasFocus ->
            controlledFocus = hasFocus
            onFocusChanged?.invoke(hasFocus)
        },
        style = editorStyle,
        decorationBox = { innerTextField ->
            Column(
                modifier = modifier,
                style = StructuralStyle.copy(opacity = style?.opacity ?: themed.opacity ?: 1f),
            ) {
                Column(
                    modifier = if (enabled) Modifier.then(TextFieldTapToFocus(requester)) else Modifier,
                    style = StructuralStyle,
                ) {
                    if (label != null && labelPosition == TextFieldLabelPosition.Above) {
                        Box(
                            modifier = Modifier.padding(start = contentPadding.start, bottom = 4.dp),
                            style = StructuralStyle.copy(foreground = labelColor),
                        ) { label() }
                    }
                    Box(style = StructuralStyle) {
                        // Insetting only the surface lets the foreground chip cross its top border.
                        Column(
                            modifier = Modifier.grow().padding(top = floatingLabelInset),
                            style = if (outlined) StructuralStyle else surface,
                        ) {
                            Box(
                                alignment = Alignment2D.CenterStart,
                                style = if (outlined) surface else StructuralStyle,
                            ) {
                                Spacer(Modifier.size(
                                    TextFieldDefaults.MinWidth,
                                    if (outlined) TextFieldDefaults.MinHeight
                                    else TextFieldDefaults.MinHeight - indicatorSpace,
                                ))
                                Column(
                                    modifier = Modifier.grow().padding(
                                        start = contentPadding.start,
                                        top = inputTopPadding,
                                        end = contentPadding.end,
                                        bottom = contentPadding.bottom,
                                    ),
                                    arrangement = Arrangement.Center,
                                    style = StructuralStyle,
                                ) {
                                    if (!outlined) FieldSlot(label, labelColor)
                                    FieldInputRow(
                                        leadingIcon = leadingIcon,
                                        prefix = prefix,
                                        placeholder = placeholder,
                                        suffix = suffix,
                                        trailingIcon = trailingIcon,
                                        showPlaceholder = value.isEmpty(),
                                        palette = palette,
                                        interaction = interaction,
                                        innerTextField = innerTextField,
                                    )
                                }
                            }
                            if (!outlined) {
                                Column(
                                    modifier = Modifier.padding(top = indicatorSpace - indicatorWidth),
                                    style = StructuralStyle,
                                ) {
                                    Box(
                                        modifier = Modifier.height(indicatorWidth),
                                        style = StructuralStyle.copy(background = SolidColor(indicatorColor)),
                                    )
                                }
                            }
                        }
                        if (floatingLabel != null) {
                            Box(
                                modifier = Modifier.padding(start = contentPadding.start),
                                style = StructuralStyle,
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                    style = StructuralStyle.copy(
                                        background = SolidColor(labelChipColor(background)),
                                        foreground = labelColor,
                                    ),
                                ) { floatingLabel() }
                            }
                        }
                    }
                }
                if (supportingText != null) {
                    Box(
                        modifier = Modifier.padding(
                            start = contentPadding.start, top = 4.dp, end = contentPadding.end,
                        ),
                        style = StructuralStyle.copy(foreground = interaction.color(
                            palette.focusedSupportingTextColor, palette.unfocusedSupportingTextColor,
                            palette.disabledSupportingTextColor, palette.errorSupportingTextColor,
                        )),
                    ) { supportingText() }
                }
            }
        },
    )
}

@Composable
@BirchComposable
private fun FieldInputRow(
    leadingIcon: BirchContent?,
    prefix: BirchContent?,
    placeholder: BirchContent?,
    suffix: BirchContent?,
    trailingIcon: BirchContent?,
    showPlaceholder: Boolean,
    palette: TextFieldColors,
    interaction: TextFieldInteraction,
    innerTextField: BirchContent,
) {
    Row(
        alignment = Alignment.Center,
        arrangement = Arrangement.spacedBy(8.dp),
        style = StructuralStyle,
    ) {
        FieldSlot(leadingIcon, interaction.color(
            palette.focusedLeadingIconColor, palette.unfocusedLeadingIconColor,
            palette.disabledLeadingIconColor, palette.errorLeadingIconColor,
        ))
        FieldSlot(prefix, interaction.color(
            palette.focusedPrefixColor, palette.unfocusedPrefixColor,
            palette.disabledPrefixColor, palette.errorPrefixColor,
        ))
        Box(
            modifier = Modifier.grow(),
            alignment = Alignment2D.TopStart,
            style = StructuralStyle,
        ) {
            if (showPlaceholder) FieldSlot(placeholder, interaction.color(
                palette.focusedPlaceholderColor, palette.unfocusedPlaceholderColor,
                palette.disabledPlaceholderColor, palette.errorPlaceholderColor,
            ))
            innerTextField()
        }
        FieldSlot(suffix, interaction.color(
            palette.focusedSuffixColor, palette.unfocusedSuffixColor,
            palette.disabledSuffixColor, palette.errorSuffixColor,
        ))
        FieldSlot(trailingIcon, interaction.color(
            palette.focusedTrailingIconColor, palette.unfocusedTrailingIconColor,
            palette.disabledTrailingIconColor, palette.errorTrailingIconColor,
        ))
    }
}

@Composable
@BirchComposable
private fun FieldSlot(content: BirchContent?, color: Color) {
    if (content != null) ProvideContainerContentStyle(color, null, content)
}

@Composable
private fun labelChipColor(background: Paint): Color {
    val solid = (background as? Paint.Solid)?.color
    if (solid != null && solid.alpha == 1f) return solid
    val theme = LocalBirchTheme.current
    val preset = if (LocalDeviceTheme.current == DeviceTheme.Dark) BirchPresetThemes.Dark else BirchPresetThemes.Light
    val surface = theme.style(DefaultStyleKeys.Surface)?.background as? Paint.Solid
    return surface?.color?.takeIf { it.alpha == 1f }
        ?: theme.getOrNull(BirchPresetThemes.Surface)?.takeIf { it.alpha == 1f }
        ?: preset[BirchPresetThemes.Surface]
}
