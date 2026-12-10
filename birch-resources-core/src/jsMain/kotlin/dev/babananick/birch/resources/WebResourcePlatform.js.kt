package dev.babananick.birch.resources

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.w3c.dom.Document
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response

internal actual suspend fun fetchResourceBytes(url: String): ByteArray {
    val response: Response = window.fetch(url, undefinedRequestInit()).await()
    check(response.ok) { "Birch resource fetch failed for '$url': HTTP ${response.status}" }
    val buffer = response.arrayBuffer().await()
    // On Kotlin/JS a ByteArray is an Int8Array at runtime; no copy needed.
    return Int8Array(buffer).unsafeCast<ByteArray>()
}

internal actual fun resolveResourceUrl(url: String): String {
    if (url.isBlank() || isAbsoluteResourceUrl(url)) return url
    val base = BirchAsyncResources.currentAssetBaseUrl() ?: documentBaseUri() ?: return url
    return resolveUrlJs(url, base)
}

private fun undefinedRequestInit(): RequestInit = js("undefined")

private fun documentBaseUri(): String? =
    (document as? Document)?.baseURI?.takeIf { it.isNotBlank() }

private fun resolveUrlJs(url: String, base: String): String = js("new URL(url, base).toString()")

private fun isAbsoluteResourceUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || url.contains(Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:"))
