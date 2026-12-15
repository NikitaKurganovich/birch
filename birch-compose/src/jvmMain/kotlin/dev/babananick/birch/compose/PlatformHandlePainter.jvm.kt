package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import org.jetbrains.skia.Image

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is ImageBitmap -> remember(handle) { BitmapPainter(handle) }
    is Image -> remember(handle) { BitmapPainter(handle.toComposeImageBitmap()) }
    // Desktop resource catalogs supply filesystem paths (`birch-resources/...`
    // or an absolute executable-relative path); decode them into a painter.
    is String -> remember(handle) { pathPainter(handle) }
    else -> null
}

private fun pathPainter(path: String): Painter? {
    val loader = object {}.javaClass.classLoader
    val bytes = runCatching {
        File(path).takeIf { it.isFile }?.readBytes()
            ?: loader?.getResourceAsStream(path)?.use { it.readBytes() }
    }.getOrNull() ?: return null
    if (bytes.isEmpty()) return null
    return runCatching { BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap()) }.getOrNull()
}
