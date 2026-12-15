@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.compose

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.get
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response

internal actual suspend fun fetchImageBytes(url: String): ByteArray? {
    val absolute = resolveImageUrl(url)
    val response: Response = window.fetch(absolute, emptyRequestInit()).await()
    if (!response.ok) return null
    val buffer: ArrayBuffer = response.arrayBuffer().await()
    val view = Int8Array(buffer, 0, buffer.byteLength)
    return ByteArray(view.length) { view[it] }
}

private fun emptyRequestInit(): RequestInit = js("({})")

private fun resolveImageUrl(url: String): String {
    if (url.isBlank() || isAbsoluteImageUrl(url)) return url
    val base = document.baseURI.takeIf { it.isNotBlank() } ?: return url
    return newUrl(url.toJsString(), base.toJsString()).toString()
}

private fun newUrl(url: JsString, base: JsString): JsString = js("new URL(url, base).toString()")

private fun isAbsoluteImageUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || url.contains(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:"))
