@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is ImageBitmap -> remember(handle) { BitmapPainter(handle) }
    is Image -> remember(handle) { BitmapPainter(handle.toComposeImageBitmap()) }
    // Apple resource catalogs hand out `UIImage` handles (`ResAppleIos.toUIImage`).
    is UIImage -> remember(handle) { uiImagePainter(handle) }
    else -> null
}

private fun uiImagePainter(image: UIImage): Painter? {
    val bytes = UIImagePNGRepresentation(image)?.toByteArray() ?: return null
    if (bytes.isEmpty()) return null
    return runCatching { BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap()) }.getOrNull()
}
