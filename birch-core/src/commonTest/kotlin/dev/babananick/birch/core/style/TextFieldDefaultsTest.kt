package dev.babananick.birch.core.style

import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.TextFieldDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

class TextFieldDefaultsTest {
    @Test
    fun presetsSupplyErrorTokensAndAllThreeTextFieldSlots() {
        assertEquals(Color(0xFFB3261Eu), BirchPresetThemes.Light[BirchPresetThemes.Error])
        assertEquals(Color(0xFFF2B8B5u), BirchPresetThemes.Dark[BirchPresetThemes.Error])
        for (theme in listOf(BirchPresetThemes.Light, BirchPresetThemes.Dark)) {
            assertEquals(theme[BirchPresetThemes.OnSurface], theme.style(DefaultStyleKeys.BasicTextField)?.foreground)
            assertNotNull(theme.style(DefaultStyleKeys.TextField)?.background)
            assertEquals(SolidColor(Color.Transparent), theme.style(DefaultStyleKeys.OutlinedTextField)?.background)
        }
    }

    @Test
    fun devicePaletteSuppliesDistinctLightDarkAndOutlinedColors() {
        val light = TextFieldDefaults.colors(DeviceTheme.Light)
        val dark = TextFieldDefaults.colors(DeviceTheme.Dark)
        assertNotEquals(light.unfocusedTextColor, dark.unfocusedTextColor)
        assertNotEquals(light.unfocusedContainerColor, dark.unfocusedContainerColor)
        assertNotEquals(light.unfocusedTextColor, light.disabledTextColor)
        assertEquals(BirchPresetThemes.Dark[BirchPresetThemes.Error], dark.errorCursorColor)

        val outlined = TextFieldDefaults.outlinedColors(DeviceTheme.Dark)
        assertEquals(Color.Transparent, outlined.focusedContainerColor)
        assertEquals(Color.Transparent, outlined.unfocusedContainerColor)
        assertEquals(Color.Transparent, outlined.disabledContainerColor)
        assertEquals(Color.Transparent, outlined.errorContainerColor)
        assertNotEquals(Color.Transparent, outlined.unfocusedIndicatorColor)
    }

    @Test
    fun styleSlotsOverrideSemanticColorsAndMissingTokensUseDeviceDefaults() {
        val accent = Color(0xFF111BB3u)
        val surface = Color(0xFF121212u)
        val border = Color(0xFF43654Eu)
        val text = Color(0xFFEEFFEEu)
        val theme = birchTheme {
            token(BirchPresetThemes.Accent, accent)
            token(BirchPresetThemes.OnSurface, Color.Black)
            style(DefaultStyleKeys.TextField) {
                background(surface)
                foreground = text
                borderColor = border
            }
            style(DefaultStyleKeys.OutlinedTextField) {
                textStyle = TextStyle(color = Color.White)
            }
        }
        val colors = TextFieldDefaults.colors(DeviceTheme.Dark, theme)
        assertEquals(accent, colors.cursorColor)
        assertEquals(accent, colors.focusedIndicatorColor)
        assertEquals(surface, colors.unfocusedContainerColor)
        assertEquals(text, colors.unfocusedTextColor)
        assertEquals(border, colors.unfocusedIndicatorColor)
        assertEquals(BirchPresetThemes.Dark[BirchPresetThemes.Error], colors.errorIndicatorColor)

        val outlined = TextFieldDefaults.outlinedColors(DeviceTheme.Dark, theme)
        assertEquals(Color.White, outlined.focusedTextColor)
        assertEquals(Color.Transparent, outlined.unfocusedContainerColor)
    }

    @Test
    fun letterSpacingCanInheritOrOverrideThroughStyleMerge() {
        val inherited = StyleSpec(textStyle = TextStyle(fontSize = 18.dp, letterSpacing = 1.dp))
        assertEquals(inherited, inherited.merge(StyleSpec(textStyle = TextStyle())))
        val override = StyleSpec(textStyle = TextStyle(letterSpacing = 0.dp))
        assertEquals(TextStyle(fontSize = 18.dp, letterSpacing = 0.dp), inherited.merge(override).textStyle)
    }
}
