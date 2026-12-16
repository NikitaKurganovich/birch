package dev.babananick.birch.resources

import kotlinx.coroutines.await
import kotlinx.coroutines.suspendCancellableCoroutine
import org.khronos.webgl.Int8Array
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val URL_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

internal actual suspend fun fetchResourceBytes(url: String): ByteArray = suspendCancellableCoroutine { cont ->
    val controller = createAbortController()
    cont.invokeOnCancellation { abortController(controller) }
    val init = requestInitWithSignal(controller)
    fetchWithInit(url, init).then(
        onFulfilled = { response ->
            if (!response.ok) {
                cont.resumeWithException(IllegalStateException("Birch resource fetch failed for '$url': HTTP ${response.status}"))
            } else {
                response.arrayBuffer().then(
                    onFulfilled = { buffer ->
                        // On Kotlin/JS a ByteArray is an Int8Array at runtime; no copy needed.
                        cont.resume(Int8Array(buffer).unsafeCast<ByteArray>())
                    },
                    onRejected = { err -> cont.resumeWithException(err.toThrowable()) },
                )
            }
        },
        onRejected = { err -> cont.resumeWithException(err.toThrowable()) },
    )
}

internal actual fun resolveResourceUrl(url: String): String {
    if (url.isBlank() || isAbsoluteResourceUrl(url)) return url
    val base = BirchAsyncResources.currentAssetBaseUrl() ?: documentBaseUri() ?: return url
    return resolveUrlJs(url, base)
}

private fun createAbortController(): dynamic = js("typeof AbortController !== 'undefined' ? new AbortController() : null")

private fun abortController(controller: dynamic) {
    if (controller != null) controller.abort()
}

private fun requestInitWithSignal(controller: dynamic): RequestInit =
    if (controller != null) js("({ signal: controller.signal })") else js("undefined")

private fun fetchWithInit(url: String, init: RequestInit): kotlin.js.Promise<Response> =
    js("fetch(url, init)")

private fun Any?.toThrowable(): Throwable = this as? Throwable ?: IllegalStateException(this?.toString() ?: "Fetch failed")

private fun documentBaseUri(): String? {
    val uri: String? = js("typeof document !== 'undefined' && document.baseURI ? document.baseURI : null")
    return uri?.takeIf { it.isNotBlank() }
}

private fun resolveUrlJs(url: String, base: String): String =
    js("(() => { try { return new URL(url, base).toString(); } catch (_) { return url; } })()")

private fun isAbsoluteResourceUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || URL_SCHEME_REGEX.containsMatchIn(url)
