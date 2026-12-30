package dev.babananick.birch.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.Dp as ComposeDp
import androidx.compose.ui.unit.dp as composeDp
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.ThemeBuilder
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.widgets.TextFieldDefaults

/**
 * Converts a [BirchTheme] to a Material 3 [ColorScheme] using [BirchPresetThemes]
 * tokens and default component style slots as fallbacks.
 */
public fun BirchTheme.toMaterialColorScheme(isDark: Boolean): ColorScheme {
    val fallback = if (isDark) BirchPresetThemes.Dark else BirchPresetThemes.Light
    val surfaceStyle = style(DefaultStyleKeys.Surface)
    val buttonStyle = style(DefaultStyleKeys.Button)
    val textStyle = style(DefaultStyleKeys.Text)

    val accent = getOrNull(BirchPresetThemes.Accent)?.toComposeColor()
        ?: (buttonStyle?.background as? Paint.Solid)?.color?.toComposeColor()
        ?: fallback[BirchPresetThemes.Accent].toComposeColor()

    val onAccent = buttonStyle?.foreground?.toComposeColor()
        ?: (fallback.style(DefaultStyleKeys.Button)?.foreground?.toComposeColor())
        ?: if (isDark) ComposeColor(0xFF10131A) else ComposeColor.White

    val surface = getOrNull(BirchPresetThemes.Surface)?.toComposeColor()
        ?: (surfaceStyle?.background as? Paint.Solid)?.color?.toComposeColor()
        ?: fallback[BirchPresetThemes.Surface].toComposeColor()

    val onSurface = getOrNull(BirchPresetThemes.OnSurface)?.toComposeColor()
        ?: textStyle?.foreground?.toComposeColor()
        ?: surfaceStyle?.foreground?.toComposeColor()
        ?: fallback[BirchPresetThemes.OnSurface].toComposeColor()

    val error = (getOrNull(BirchPresetThemes.Error) ?: fallback[BirchPresetThemes.Error]).toComposeColor()

    return if (isDark) {
        darkColorScheme(
            primary = accent,
            error = error,
            onPrimary = onAccent,
            secondary = accent,
            onSecondary = onAccent,
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surface,
            onSurfaceVariant = onSurface.copy(alpha = 0.78f),
        )
    } else {
        lightColorScheme(
            primary = accent,
            error = error,
            onPrimary = onAccent,
            secondary = accent,
            onSecondary = onAccent,
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surface,
            onSurfaceVariant = onSurface.copy(alpha = 0.74f),
        )
    }
}

/**
 * Convenience composable wrapper for [toMaterialColorScheme] reading [LocalDeviceTheme].
 */
@Composable
public fun BirchTheme.toMaterialColorScheme(): ColorScheme =
    toMaterialColorScheme(isDark = LocalDeviceTheme.current == DeviceTheme.Dark)

private fun ThemeBuilder.applyColorSchemeDefaults(
    colorScheme: ColorScheme,
    corner: Dp,
) {
    val accent = colorScheme.primary.toBirchColor()
    val onAccent = colorScheme.onPrimary.toBirchColor()
    val bg = colorScheme.surface.toBirchColor()
    val fg = colorScheme.onSurface.toBirchColor()

    token(BirchPresetThemes.Accent, accent)
    token(BirchPresetThemes.Surface, bg)
    token(BirchPresetThemes.OnSurface, fg)
    token(BirchPresetThemes.Radius, corner)
    token(BirchPresetThemes.Error, colorScheme.error.toBirchColor())

    style(DefaultStyleKeys.Surface) {
        background = SolidColor(bg)
        foreground = fg
    }
    style(DefaultStyleKeys.Button) {
        background = SolidColor(accent)
        foreground = onAccent
        cornerRadius = corner
        textStyle = TextStyle(fontWeight = FontWeight.Medium)
    }
    style(DefaultStyleKeys.Text) {
        foreground = fg
    }
    style(DefaultStyleKeys.BasicTextField) {
        foreground = fg
    }
    style(DefaultStyleKeys.TextField) {
        background = SolidColor(colorScheme.surfaceVariant.toBirchColor())
        foreground = fg
        cornerRadius = corner
        borderWidth = TextFieldDefaults.IndicatorUnfocusedWidth
        borderColor = colorScheme.onSurfaceVariant.toBirchColor()
    }
    style(DefaultStyleKeys.OutlinedTextField) {
        background = SolidColor(Color.Transparent)
        foreground = fg
        cornerRadius = corner
        borderWidth = TextFieldDefaults.IndicatorUnfocusedWidth
        borderColor = colorScheme.outline.toBirchColor()
    }
}

/**
 * Derives a [BirchTheme] from an enclosing Material 3 [ColorScheme], populating
 * [BirchPresetThemes] tokens and [DefaultStyleKeys] component styles.
 */
public fun ColorScheme.toBirchTheme(radius: ComposeDp = 12.composeDp): BirchTheme =
    birchTheme {
        applyColorSchemeDefaults(this@toBirchTheme, radius.toBirchDp())
    }

/**
 * Remembers a [BirchTheme] derived from the enclosing [MaterialTheme.colorScheme],
 * optionally customized via [customize].
 */
@Composable
public fun rememberBirchThemeFromMaterial(
    customize: (ThemeBuilder.() -> Unit)? = null,
): BirchTheme {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme, customize) {
        birchTheme {
            applyColorSchemeDefaults(colorScheme, 12.composeDp.toBirchDp())
            customize?.invoke(this)
        }
    }
}
