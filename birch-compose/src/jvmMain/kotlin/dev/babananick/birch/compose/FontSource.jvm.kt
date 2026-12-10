@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.platform.Typeface
import dev.babananick.birch.core.ui.FontSource
import org.jetbrains.skia.Typeface as SkiaTypeface

@Composable
internal actual fun FontSource.toComposeFontFamily(): FontFamily = remember(this) {
    skiaFontFamily(this@toComposeFontFamily)
}

private fun skiaFontFamily(source: FontSource): FontFamily = when (source) {
    is FontSource.System -> source.family.toCompose()
    is FontSource.Named -> FontFamily(SystemFont(source.familyName))
    is FontSource.Bytes -> FontFamily(Font(source.fontIdentity(), source.data))
    is FontSource.FilePath -> readLocalImageFile(source.path)
        ?.let { FontFamily(Font(source.fontIdentity(), it)) }
        ?: FontFamily.Default
    is FontSource.PlatformHandle -> when (val handle = source.handle) {
        is SkiaTypeface -> FontFamily(Typeface(handle))
        is androidx.compose.ui.text.font.Typeface -> FontFamily(handle)
        else -> FontFamily.Default
    }
}

private fun FontSource.fontIdentity(): String = when (this) {
    is FontSource.Bytes -> familyHint ?: "BirchFont-${hashCode()}"
    is FontSource.FilePath -> path
    else -> "BirchFont-${hashCode()}"
}
