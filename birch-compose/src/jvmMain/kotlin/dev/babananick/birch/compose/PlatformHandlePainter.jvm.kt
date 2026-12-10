package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is ImageBitmap -> BitmapPainter(handle)
    is Image -> BitmapPainter(handle.toComposeImageBitmap())
    else -> null
}
