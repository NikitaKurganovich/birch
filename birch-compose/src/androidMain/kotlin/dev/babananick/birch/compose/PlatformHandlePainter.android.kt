package dev.babananick.birch.compose

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is Int -> {
        val resources = LocalContext.current.resources
        val valid = try {
            resources.getResourceTypeName(handle) != null
        } catch (_: Resources.NotFoundException) {
            false
        }
        if (valid) painterResource(handle) else null
    }
    is Bitmap -> BitmapPainter(handle.asImageBitmap())
    is ImageBitmap -> BitmapPainter(handle)
    is Drawable -> {
        val width = handle.intrinsicWidth.coerceAtLeast(1)
        val height = handle.intrinsicHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        handle.setBounds(0, 0, canvas.width, canvas.height)
        handle.draw(canvas)
        BitmapPainter(bitmap.asImageBitmap())
    }
    else -> null
}
