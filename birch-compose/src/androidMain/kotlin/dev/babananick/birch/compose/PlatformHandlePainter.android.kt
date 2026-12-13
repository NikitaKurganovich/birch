package dev.babananick.birch.compose

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** Resource type names a `@DrawableRes`-style Int can actually render. */
private val DRAWABLE_RESOURCE_TYPES = setOf("drawable", "mipmap")

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is Int -> resourcePainter(handle)
    // Rasterizing a Drawable allocates a bitmap and draws — remember the
    // painter per handle so recompositions don't re-allocate every frame.
    is Bitmap -> remember(handle) { BitmapPainter(handle.asImageBitmap()) }
    is ImageBitmap -> remember(handle) { BitmapPainter(handle) }
    is Drawable -> remember(handle) { handle.rasterizedPainter() }
    else -> null
}

/**
 * Resolves a resource id to a painter, degrading to `null` for anything that
 * cannot render. A bare `Int` is not self-describing: `R.string`, `R.layout`,
 * `R.raw`, `R.color`, ... all pass an existence check, and `painterResource`
 * (or drawable inflation) would throw *from composition* — taking down the
 * whole tree — so the type is checked first and every lookup failure renders
 * the renderer's "unsupported handle" empty state instead.
 */
@Composable
private fun resourcePainter(id: Int): Painter? {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val resources = context.resources
    val typeName = try {
        resources.getResourceTypeName(id)
    } catch (_: Resources.NotFoundException) {
        null
    }
    if (typeName !in DRAWABLE_RESOURCE_TYPES) return null
    val drawable = remember(id, typeName, config.uiMode, config.densityDpi) {
        try {
            resources.getDrawable(id, context.theme)
        } catch (_: Exception) {
            // NotFoundException (stale/foreign id) or a malformed drawable XML.
            null
        }
    }
    return drawable?.let { nonNullDrawable -> remember(nonNullDrawable) { nonNullDrawable.rasterizedPainter() } }
}

private fun Drawable.rasterizedPainter(): BitmapPainter {
    val width = intrinsicWidth.coerceAtLeast(1)
    val height = intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return BitmapPainter(bitmap.asImageBitmap())
}
