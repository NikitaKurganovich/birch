@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.resources

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.get
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response

internal actual suspend fun fetchResourceBytes(url: String): ByteArray {
    val response: Response = window.fetch(url, emptyRequestInit()).await()
    check(response.ok) { "Birch resource fetch failed for '$url': HTTP ${response.status}" }
    val buffer: ArrayBuffer = response.arrayBuffer().await()
    val view = Int8Array(buffer, 0, buffer.byteLength)
    return ByteArray(view.length) { view[it] }
}

internal actual fun resolveResourceUrl(url: String): String {
    if (url.isBlank() || isAbsoluteResourceUrl(url)) return url
    val base = BirchAsyncResources.currentAssetBaseUrl() ?: documentBaseUri() ?: return url
    return resolveUrlJs(url.toJsString(), base.toJsString()).toString()
}

private fun emptyRequestInit(): RequestInit = js("({})")

private fun resolveUrlJs(url: JsString, base: JsString): JsString = js("new URL(url, base).toString()")

private fun documentBaseUri(): String? = document.baseURI.takeIf { it.isNotBlank() }

private fun isAbsoluteResourceUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || url.contains(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:"))
