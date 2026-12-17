@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.platform.Typeface
import dev.babananick.birch.core.ui.FontSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Typeface as SkiaTypeface

@Composable
internal actual fun FontSource.toComposeFontFamily(): FontFamily = when (val source = this) {
    // Local files are read off the main thread; the default family renders the
    // first frame and the loaded font swaps in when it lands.
    is FontSource.FilePath -> asyncFileFontFamily(source)
    else -> remember(this) { skiaFontFamily(this) }
}

@Composable
private fun FontSource.asyncFileFontFamily(source: FontSource.FilePath): FontFamily {
    val family = produceState<FontFamily>(FontFamily.Default, source.path) {
        // Kotlin/Native has no Dispatchers.IO; Default is the off-main pool.
        value = withContext(Dispatchers.Default) {
            try {
                readLocalImageFile(source.path)
                    ?.let { FontFamily(Font(source.fontIdentity(), it)) }
                    ?: FontFamily.Default
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                FontFamily.Default
            }
        }
    }
    return family.value
}

private fun skiaFontFamily(source: FontSource): FontFamily = when (source) {
    is FontSource.System -> source.family.toCompose()
    is FontSource.Named -> FontFamily(SystemFont(source.familyName))
    is FontSource.Bytes -> FontFamily(Font(source.fontIdentity(), source.data))
    is FontSource.FilePath -> FontFamily.Default
    is FontSource.PlatformHandle -> when (val handle = source.handle) {
        is SkiaTypeface -> FontFamily(Typeface(handle))
        is androidx.compose.ui.text.font.Typeface -> FontFamily(handle)
        else -> FontFamily.Default
    }
}

private fun FontSource.fontIdentity(): String = when (this) {
    is FontSource.Bytes -> "${familyHint ?: "BirchFont"}-${data.contentHashCode()}-${data.size}"
    is FontSource.FilePath -> path
    else -> "BirchFont-${hashCode()}"
}
