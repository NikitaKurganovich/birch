@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.babananick.birch.compose

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.await
import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.Int8Array
import org.w3c.fetch.RequestInit

internal actual suspend fun fetchImageBytes(url: String): ByteArray? {
    return try {
        val absolute = resolveImageUrl(url)
        val response = window.fetch(absolute, undefinedRequestInit()).await()
        if (!response.ok) return null
        val buffer = response.arrayBuffer().await()
        Int8Array(buffer).unsafeCast<ByteArray>()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Throwable) {
        null
    }
}

internal actual suspend fun decodeSvgBytesToPng(bytes: ByteArray): ByteArray {
    val dataUrl = "data:image/svg+xml;base64," + kotlin.io.encoding.Base64.Default.encode(bytes)
    val base64Png = svgDataUrlToPngBase64(dataUrl).await()
    return kotlin.io.encoding.Base64.Default.decode(base64Png)
}

private val svgDataUrlToPngBase64Fn: (String) -> kotlin.js.Promise<String> = js(
    """
    function(dataUrl) {
        return new Promise(function(resolve, reject) {
            var img = new Image();
            img.onload = function() {
                try {
                    var width = img.naturalWidth || img.width || 1;
                    var height = img.naturalHeight || img.height || 1;
                    var canvas = document.createElement('canvas');
                    canvas.width = width;
                    canvas.height = height;
                    var ctx = canvas.getContext('2d');
                    if (!ctx) { reject(new Error('SVG decode: 2d canvas context unavailable')); return; }
                    ctx.drawImage(img, 0, 0, width, height);
                    var pngUrl = canvas.toDataURL('image/png');
                    var comma = pngUrl.indexOf(',');
                    if (comma < 0) { reject(new Error('SVG decode: canvas returned no PNG data')); return; }
                    resolve(pngUrl.substring(comma + 1));
                } catch (e) {
                    reject(e);
                }
            };
            img.onerror = function() { reject(new Error('SVG decode failed')); };
            img.src = dataUrl;
        });
    }
    """,
)

private fun svgDataUrlToPngBase64(dataUrl: String): kotlin.js.Promise<String> =
    svgDataUrlToPngBase64Fn(dataUrl)

private fun undefinedRequestInit(): RequestInit = js("undefined")

private fun resolveImageUrl(url: String): String {
    if (url.isBlank() || isAbsoluteImageUrl(url)) return url
    val base = document.baseURI.takeIf { it.isNotBlank() } ?: return url
    return resolveUrlJs(url, base)
}

private fun resolveUrlJs(url: String, base: String): String = js("new URL(url, base).toString()")

private fun isAbsoluteImageUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || url.contains(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:"))
