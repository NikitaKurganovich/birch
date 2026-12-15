package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is ImageBitmap -> remember(handle) { BitmapPainter(handle) }
    is Image -> remember(handle) { BitmapPainter(handle.toComposeImageBitmap()) }
    // Web resource catalogs supply relative asset URLs (`birch-resources/...`).
    // Fetching is asynchronous, so the painter starts null and updates once the
    // bytes arrive instead of rendering an empty box forever.
    is String -> webUrlPainter(handle)
    else -> null
}

@Composable
private fun webUrlPainter(url: String): Painter? {
    val image by produceState<ImageBitmap?>(initialValue = null, url) {
        value = fetchImageBytes(url)?.let { bytes ->
            runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
        }
    }
    return image?.let { bitmap -> remember(bitmap) { BitmapPainter(bitmap) } }
}

/** Fetches the bytes behind a (possibly relative) resource URL on Web. */
internal expect suspend fun fetchImageBytes(url: String): ByteArray?
