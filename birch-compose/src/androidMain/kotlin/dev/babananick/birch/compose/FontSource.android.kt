package dev.babananick.birch.compose

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import dev.babananick.birch.core.ui.FontSource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun FontSource.toComposeFontFamily(): FontFamily {
    val context = LocalContext.current
    return when (val source = this) {
        is FontSource.System -> remember(this) { source.family.toCompose() }
        is FontSource.Named -> remember(this) { FontFamily(Typeface.create(source.familyName, Typeface.NORMAL)) }
        is FontSource.Bytes -> cachedBytesFontFamily(source, context)
        is FontSource.FilePath -> remember(this) { FontFamily(Typeface.createFromFile(source.path)) }
        is FontSource.PlatformHandle -> remember(this) {
            when (val handle = source.handle) {
                is Typeface -> FontFamily(handle)
                else -> FontFamily.Default
            }
        }
    }
}

/**
 * Custom font bytes need a real file for `Typeface.createFromFile`, but font
 * I/O must not run on the main thread and must not mint a new temp file per
 * composition. The cache file is content-addressed inside the app cache dir,
 * (re)written at most once per distinct payload, and left to the OS to evict
 * (`deleteOnExit` never runs on Android).
 */
@Composable
private fun cachedBytesFontFamily(source: FontSource.Bytes, context: Context): FontFamily {
    val family = produceState<FontFamily>(FontFamily.Default, source, context) {
        value = withContext(Dispatchers.IO) {
            val data = source.data
            if (data.isEmpty()) {
                FontFamily.Default
            } else {
                val file = File(context.cacheDir, "birch-font-${data.contentHashCode()}-${data.size}.ttf")
                try {
                    if (!file.isFile || file.length() != data.size.toLong()) {
                        file.parentFile?.mkdirs()
                        file.writeBytes(data)
                    }
                    FontFamily(Typeface.createFromFile(file))
                } catch (_: Exception) {
                    // A failed cache write or unparseable font must not crash
                    // composition; render with the default family instead.
                    FontFamily.Default
                }
            }
        }
    }
    return family.value
}
