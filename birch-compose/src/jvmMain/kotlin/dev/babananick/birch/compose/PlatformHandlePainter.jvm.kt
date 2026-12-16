package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is ImageBitmap -> remember(handle) { BitmapPainter(handle) }
    is Image -> remember(handle) { BitmapPainter(handle.toComposeImageBitmap()) }
    // Desktop resource catalogs supply filesystem paths (`birch-resources/...`
    // or an absolute executable-relative path); decode them off the main thread.
    is String -> asyncPathPainter(handle)
    else -> null
}

@Composable
private fun asyncPathPainter(path: String): Painter? {
    val painter = produceState<Painter?>(null, path) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                val loader = object {}.javaClass.classLoader
                val bytes = File(path).takeIf { it.isFile }?.readBytes()
                    ?: loader?.getResourceAsStream(path)?.use { it.readBytes() }
                if (bytes == null || bytes.isEmpty()) {
                    null
                } else {
                    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }
    return painter.value
}
