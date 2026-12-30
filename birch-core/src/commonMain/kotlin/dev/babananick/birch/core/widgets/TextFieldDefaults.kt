package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Padding
import dev.babananick.birch.core.ui.dp

/** Colors for the parts and interaction states of a text field. */
@Immutable
public data class TextFieldColors(
    public val focusedTextColor: Color,
    public val unfocusedTextColor: Color,
    public val disabledTextColor: Color,
    public val errorTextColor: Color,
    public val focusedContainerColor: Color,
    public val unfocusedContainerColor: Color,
    public val disabledContainerColor: Color,
    public val errorContainerColor: Color,
    public val cursorColor: Color,
    public val errorCursorColor: Color,
    public val selectionBackgroundColor: Color,
    public val focusedIndicatorColor: Color,
    public val unfocusedIndicatorColor: Color,
    public val disabledIndicatorColor: Color,
    public val errorIndicatorColor: Color,
    public val focusedLabelColor: Color,
    public val unfocusedLabelColor: Color,
    public val disabledLabelColor: Color,
    public val errorLabelColor: Color,
    public val focusedPlaceholderColor: Color,
    public val unfocusedPlaceholderColor: Color,
    public val disabledPlaceholderColor: Color,
    public val errorPlaceholderColor: Color,
    public val focusedLeadingIconColor: Color,
    public val unfocusedLeadingIconColor: Color,
    public val disabledLeadingIconColor: Color,
    public val errorLeadingIconColor: Color,
    public val focusedTrailingIconColor: Color,
    public val unfocusedTrailingIconColor: Color,
    public val disabledTrailingIconColor: Color,
    public val errorTrailingIconColor: Color,
    public val focusedPrefixColor: Color,
    public val unfocusedPrefixColor: Color,
    public val disabledPrefixColor: Color,
    public val errorPrefixColor: Color,
    public val focusedSuffixColor: Color,
    public val unfocusedSuffixColor: Color,
    public val disabledSuffixColor: Color,
    public val errorSuffixColor: Color,
    public val focusedSupportingTextColor: Color,
    public val unfocusedSupportingTextColor: Color,
    public val disabledSupportingTextColor: Color,
    public val errorSupportingTextColor: Color,
)

/** Default dimensions and colors for filled and outlined text fields. */
public object TextFieldDefaults {
    public val MinWidth: Dp = 200.dp
    public val MinHeight: Dp = 48.dp
    public val CornerRadius: Dp = 10.dp
    public val IndicatorUnfocusedWidth: Dp = 1.dp
    public val IndicatorFocusedWidth: Dp = 2.dp
    public val ContentPadding: Padding = Padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)

    /** Resolves the filled palette. Use [TextFieldColors.copy] to override individual colors. */
    @Composable
    public fun colors(): TextFieldColors = colors(LocalDeviceTheme.current, LocalBirchTheme.current)

    public fun colors(deviceTheme: DeviceTheme, theme: BirchTheme = BirchTheme.Empty): TextFieldColors =
        resolveColors(deviceTheme, theme, outlined = false)

    /** Resolves the outlined palette. Use [TextFieldColors.copy] to override individual colors. */
    @Composable
    public fun outlinedColors(): TextFieldColors = outlinedColors(LocalDeviceTheme.current, LocalBirchTheme.current)

    public fun outlinedColors(deviceTheme: DeviceTheme, theme: BirchTheme = BirchTheme.Empty): TextFieldColors =
        resolveColors(deviceTheme, theme, outlined = true)

    private fun resolveColors(deviceTheme: DeviceTheme, theme: BirchTheme, outlined: Boolean): TextFieldColors {
        val preset = when (deviceTheme) {
            DeviceTheme.Light -> BirchPresetThemes.Light
            DeviceTheme.Dark -> BirchPresetThemes.Dark
        }
        val slot = theme.style(if (outlined) DefaultStyleKeys.OutlinedTextField else DefaultStyleKeys.TextField)
        val text = slot?.foreground ?: slot?.textStyle?.color
            ?: theme.getOrNull(BirchPresetThemes.OnSurface) ?: preset[BirchPresetThemes.OnSurface]
        val accent = theme.getOrNull(BirchPresetThemes.Accent) ?: preset[BirchPresetThemes.Accent]
        val error = theme.getOrNull(BirchPresetThemes.Error) ?: preset[BirchPresetThemes.Error]
        val surface = theme.getOrNull(BirchPresetThemes.Surface) ?: preset[BirchPresetThemes.Surface]
        val container = when (val paint = slot?.background) {
            is Paint.Solid -> paint.color
            is Paint.Gradient -> paint.fallbackColor()
            else -> null
        } ?: if (outlined) Color.Transparent else Color(
            alpha = surface.alpha,
            red = surface.red + (text.red - surface.red) * 0.06f,
            green = surface.green + (text.green - surface.green) * 0.06f,
            blue = surface.blue + (text.blue - surface.blue) * 0.06f,
        )
        val indicator = slot?.borderColor ?: text.copy(alpha = text.alpha * 0.55f)
        val secondary = text.copy(alpha = text.alpha * 0.72f)
        val disabled = text.copy(alpha = text.alpha * 0.38f)
        return TextFieldColors(
            focusedTextColor = text,
            unfocusedTextColor = text,
            disabledTextColor = disabled,
            errorTextColor = text,
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container.copy(alpha = container.alpha * 0.6f),
            errorContainerColor = container,
            cursorColor = accent,
            errorCursorColor = error,
            selectionBackgroundColor = accent.copy(alpha = accent.alpha * 0.35f),
            focusedIndicatorColor = accent,
            unfocusedIndicatorColor = indicator,
            disabledIndicatorColor = indicator.copy(alpha = indicator.alpha * 0.38f),
            errorIndicatorColor = error,
            focusedLabelColor = accent,
            unfocusedLabelColor = secondary,
            disabledLabelColor = disabled,
            errorLabelColor = error,
            focusedPlaceholderColor = secondary,
            unfocusedPlaceholderColor = secondary,
            disabledPlaceholderColor = disabled,
            errorPlaceholderColor = secondary,
            focusedLeadingIconColor = secondary,
            unfocusedLeadingIconColor = secondary,
            disabledLeadingIconColor = disabled,
            errorLeadingIconColor = secondary,
            focusedTrailingIconColor = secondary,
            unfocusedTrailingIconColor = secondary,
            disabledTrailingIconColor = disabled,
            errorTrailingIconColor = error,
            focusedPrefixColor = secondary,
            unfocusedPrefixColor = secondary,
            disabledPrefixColor = disabled,
            errorPrefixColor = secondary,
            focusedSuffixColor = secondary,
            unfocusedSuffixColor = secondary,
            disabledSuffixColor = disabled,
            errorSuffixColor = secondary,
            focusedSupportingTextColor = secondary,
            unfocusedSupportingTextColor = secondary,
            disabledSupportingTextColor = disabled,
            errorSupportingTextColor = error,
        )
    }
}
