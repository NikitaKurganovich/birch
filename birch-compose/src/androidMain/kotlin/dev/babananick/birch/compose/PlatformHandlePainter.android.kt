package dev.babananick.birch.compose

import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.babananick.birch.core.image.AndroidDrawableHandle

/** Resource type names a `@DrawableRes`-style Int can actually render. */
private val DRAWABLE_RESOURCE_TYPES = setOf("drawable", "mipmap")

@Composable
internal actual fun platformHandlePainter(handle: Any): Painter? = when (handle) {
    is Int -> resourcePainter(id = handle, darkMode = null)
    is AndroidDrawableHandle -> resourcePainter(id = handle.resId, darkMode = handle.darkMode)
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
private fun resourcePainter(id: Int, darkMode: Boolean?): Painter? {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val typeName = remember(id, context) {
        try {
            context.resources.getResourceTypeName(id)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }
    if (typeName !in DRAWABLE_RESOURCE_TYPES) return null

    val localeKey: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        config.locales
    } else {
        @Suppress("DEPRECATION")
        config.locale
    }

    val drawable = remember(
        id,
        typeName,
        darkMode,
        context,
        context.theme,
        config.uiMode,
        config.densityDpi,
        localeKey,
        config.layoutDirection,
    ) {
        try {
            val targetResources = if (darkMode != null) {
                val overrideConfig = Configuration(config).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        if (darkMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
                context.createConfigurationContext(overrideConfig).resources
            } else {
                context.resources
            }
            targetResources.getDrawable(id, context.theme)
        } catch (_: Exception) {
            // NotFoundException (stale/foreign id) or a malformed drawable XML.
            null
        }
    }
    return drawable?.let { nonNullDrawable -> remember(nonNullDrawable) { nonNullDrawable.rasterizedPainter() } }
}

private fun Drawable.rasterizedPainter(): BitmapPainter {
    if (this is BitmapDrawable) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            return BitmapPainter(bmp.asImageBitmap())
        }
    }
    val width = intrinsicWidth.coerceAtLeast(1)
    val height = intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val savedBounds = copyBounds()
    try {
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
    } finally {
        bounds = savedBounds
    }
    return BitmapPainter(bitmap.asImageBitmap())
}
