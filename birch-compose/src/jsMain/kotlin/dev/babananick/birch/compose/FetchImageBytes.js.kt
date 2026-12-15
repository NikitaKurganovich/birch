package dev.babananick.birch.compose

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.w3c.fetch.RequestInit

internal actual suspend fun fetchImageBytes(url: String): ByteArray? {
    val absolute = resolveImageUrl(url)
    val response = window.fetch(absolute, undefinedRequestInit()).await()
    if (!response.ok) return null
    val buffer = response.arrayBuffer().await()
    return Int8Array(buffer).unsafeCast<ByteArray>()
}

private fun undefinedRequestInit(): RequestInit = js("undefined")

private fun resolveImageUrl(url: String): String {
    if (url.isBlank() || isAbsoluteImageUrl(url)) return url
    val base = document.baseURI.takeIf { it.isNotBlank() } ?: return url
    return js("new URL(url, base).toString()")
}

private fun isAbsoluteImageUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || url.contains(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:"))
