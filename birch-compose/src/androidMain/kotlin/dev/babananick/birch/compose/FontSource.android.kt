package dev.babananick.birch.compose

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import dev.babananick.birch.core.ui.FontSource
import java.io.File

@Composable
internal actual fun FontSource.toComposeFontFamily(): FontFamily {
    val context = LocalContext.current
    return remember(this, context) {
        when (val source = this@toComposeFontFamily) {
            is FontSource.System -> source.family.toCompose()
            is FontSource.Named -> FontFamily(Typeface.create(source.familyName, Typeface.NORMAL))
            is FontSource.Bytes -> {
                val file = File.createTempFile("birch-font-${source.hashCode()}", ".ttf", context.cacheDir)
                file.writeBytes(source.data)
                file.deleteOnExit()
                FontFamily(Typeface.createFromFile(file))
            }
            is FontSource.FilePath -> FontFamily(Typeface.createFromFile(source.path))
            is FontSource.PlatformHandle -> when (val handle = source.handle) {
                is Typeface -> FontFamily(handle)
                else -> FontFamily.Default
            }
        }
    }
}
