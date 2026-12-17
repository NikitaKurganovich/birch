package dev.babananick.birch.compose

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import dev.babananick.birch.core.ui.FontSource
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_CACHED_TYPEFACES = 64
private val cachedTypefaces = ConcurrentHashMap<String, Typeface>()

@Composable
internal actual fun FontSource.toComposeFontFamily(): FontFamily {
    val context = LocalContext.current
    return when (val source = this) {
        is FontSource.System -> remember(this) { source.family.toCompose() }
        is FontSource.Named -> remember(this) { FontFamily(Typeface.create(source.familyName, Typeface.NORMAL)) }
        is FontSource.Bytes -> cachedBytesFontFamily(source, context)
        is FontSource.FilePath -> asyncFileFontFamily(source.path)
        is FontSource.PlatformHandle -> remember(context, source.handle) {
            when (val handle = source.handle) {
                is Typeface -> FontFamily(handle)
                is Int -> {
                    val isFont = try {
                        context.resources.getResourceTypeName(handle) == "font"
                    } catch (_: Resources.NotFoundException) {
                        false
                    }
                    if (isFont) FontFamily(Font(handle)) else FontFamily.Default
                }
                else -> FontFamily.Default
            }
        }
    }
}

@Composable
private fun asyncFileFontFamily(path: String): FontFamily {
    val family = produceState<FontFamily>(FontFamily.Default, path) {
        value = FontFamily.Default
        value = withContext(Dispatchers.IO) {
            try {
                FontFamily(Typeface.createFromFile(path))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                FontFamily.Default
            }
        }
    }
    return family.value
}

/**
 * Custom font bytes need a real file for `Typeface.createFromFile`, but font
 * I/O must not run on the main thread and must not mint a new temp file per
 * composition. The cache file is content-addressed inside the app cache dir,
 * written atomically via a temp file + rename, and backed by a bounded
 * in-memory cache so recompositions don't flash [FontFamily.Default].
 */
@Composable
private fun cachedBytesFontFamily(source: FontSource.Bytes, context: Context): FontFamily {
    val data = source.data
    if (data.isEmpty()) return FontFamily.Default

    val cacheKey = remember(source) { fontCacheKey(data) }
    cachedTypefaces[cacheKey]?.let { cached ->
        return remember(cacheKey, cached) { FontFamily(cached) }
    }

    val family = produceState<FontFamily>(FontFamily.Default, cacheKey, context) {
        value = withContext(Dispatchers.IO) {
            cachedTypefaces[cacheKey]?.let { return@withContext FontFamily(it) }
            val file = File(context.cacheDir, "birch-font-$cacheKey.ttf")
            try {
                if (!file.isFile || file.length() != data.size.toLong()) {
                    file.parentFile?.mkdirs()
                    val tempFile = File.createTempFile("birch-font-$cacheKey-", ".tmp", file.parentFile)
                    try {
                        tempFile.writeBytes(data)
                        if (!tempFile.renameTo(file)) {
                            // Another thread may have won the race; if target still doesn't exist, fall back.
                            if (!file.isFile || file.length() != data.size.toLong()) {
                                file.writeBytes(data)
                            }
                        }
                    } finally {
                        tempFile.delete()
                    }
                }
                val typeface = Typeface.createFromFile(file)
                if (cachedTypefaces.size >= MAX_CACHED_TYPEFACES) {
                    cachedTypefaces.keys.firstOrNull()?.let { cachedTypefaces.remove(it) }
                }
                val resolved = cachedTypefaces.putIfAbsent(cacheKey, typeface) ?: typeface
                FontFamily(resolved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed cache write or unparseable font must not crash
                // composition; render with the default family instead.
                FontFamily.Default
            }
        }
    }
    return family.value
}

private fun fontCacheKey(data: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(data)
    val hex = digest.joinToString("") { "%02x".format(it) }
    return "$hex-${data.size}"
}
