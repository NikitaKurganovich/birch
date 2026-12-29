@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.browser.document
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
        value = try {
            fetchImageBytes(url)?.let { bytes -> decodeFetchedImageBitmap(bytes) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
    }
    return image?.let { bitmap -> remember(bitmap) { BitmapPainter(bitmap) } }
}

/** Fetches the bytes behind a (possibly relative) resource URL on Web. */
internal expect suspend fun fetchImageBytes(url: String): ByteArray?

/**
 * Decodes fetched image bytes. Skia decodes raster formats directly; SVG
 * payloads (shipped as `PlatformHandle` URLs by the Web resource emitter) are
 * rasterized through the browser's `HTMLImageElement` + canvas pipeline so
 * vector resources render on JS and Wasm alike.
 */
internal suspend fun decodeFetchedImageBitmap(
    bytes: ByteArray,
    svgDecoder: suspend (ByteArray) -> ByteArray = ::decodeSvgBytesToPng,
): ImageBitmap? {
    try {
        return Image.makeFromEncoded(bytes).toComposeImageBitmap()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Throwable) {
        // Fall through: the payload may be an SVG rather than a raster image.
    }
    if (!looksLikeSvg(bytes)) return null
    return try {
        val pngBytes = svgDecoder(bytes)
        Image.makeFromEncoded(pngBytes).toComposeImageBitmap()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Throwable) {
        null
    }
}

internal expect suspend fun decodeSvgBytesToPng(bytes: ByteArray): ByteArray

private val IMAGE_URL_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

internal fun resolveImageUrl(url: String): String {
    if (url.isBlank() || url.startsWith("//") || url.startsWith("/") || IMAGE_URL_SCHEME_REGEX.containsMatchIn(url)) {
        return url
    }
    val base = document.baseURI.takeIf { it.isNotBlank() } ?: return url
    return resolveUrlJs(url, base)
}

private fun resolveUrlJs(url: String, base: String): String = js("new URL(url, base).toString()")

private fun looksLikeSvg(bytes: ByteArray): Boolean {
    val prefix = bytes.copyOfRange(0, minOf(bytes.size, 1024)).decodeToString(throwOnInvalidSequence = false)
    return prefix.contains("<svg", ignoreCase = true)
}
