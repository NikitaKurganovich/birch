@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.resources

import kotlinx.coroutines.await
import kotlinx.coroutines.suspendCancellableCoroutine
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int32Array
import org.khronos.webgl.Int8Array
import org.khronos.webgl.get
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val URL_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

internal actual suspend fun fetchResourceBytes(url: String): ByteArray = suspendCancellableCoroutine { cont ->
    val controller = createAbortController()
    cont.invokeOnCancellation {
        if (controller != null) abortController(controller)
    }
    val init = if (controller != null) requestInitWithSignal(controller) else emptyRequestInit()
    fetchWithInit(url.toJsString(), init).then(
        onFulfilled = { response ->
            if (!response.ok) {
                cont.resumeWithException(IllegalStateException("Birch resource fetch failed for '$url': HTTP ${response.status}"))
            } else {
                response.arrayBuffer().then(
                    onFulfilled = { buffer ->
                        cont.resume(copyArrayBufferToByteArray(buffer))
                        null
                    },
                    onRejected = { err ->
                        cont.resumeWithException(IllegalStateException(err.toString()))
                        null
                    },
                )
            }
            null
        },
        onRejected = { err ->
            cont.resumeWithException(IllegalStateException(err.toString()))
            null
        },
    )
}

private fun copyArrayBufferToByteArray(buffer: ArrayBuffer): ByteArray {
    val total = buffer.byteLength
    val out = ByteArray(total)
    val wordCount = total / 4
    if (wordCount > 0) {
        val words = Int32Array(buffer, 0, wordCount)
        for (i in 0 until wordCount) {
            val w = words[i]
            val base = i * 4
            out[base] = (w and 0xFF).toByte()
            out[base + 1] = ((w ushr 8) and 0xFF).toByte()
            out[base + 2] = ((w ushr 16) and 0xFF).toByte()
            out[base + 3] = ((w ushr 24) and 0xFF).toByte()
        }
    }
    val tailOffset = wordCount * 4
    val tailLen = total - tailOffset
    if (tailLen > 0) {
        val tail = Int8Array(buffer, tailOffset, tailLen)
        for (i in 0 until tailLen) {
            out[tailOffset + i] = tail[i]
        }
    }
    return out
}

internal actual fun resolveResourceUrl(url: String): String {
    if (url.isBlank() || isAbsoluteResourceUrl(url)) return url
    val base = BirchAsyncResources.currentAssetBaseUrl() ?: documentBaseUri() ?: return url
    return resolveUrlJs(url.toJsString(), base.toJsString()).toString()
}

private fun createAbortController(): JsAny? =
    js("typeof AbortController !== 'undefined' ? new AbortController() : null")

private fun abortController(controller: JsAny) {
    js("controller.abort()")
}

private fun requestInitWithSignal(controller: JsAny): RequestInit =
    js("({ signal: controller.signal })")

private fun emptyRequestInit(): RequestInit = js("({})")

private fun fetchWithInit(url: JsString, init: RequestInit): kotlin.js.Promise<Response> =
    js("fetch(url, init)")

private fun resolveUrlJs(url: JsString, base: JsString): JsString =
    js("(() => { try { return new URL(url, base).toString(); } catch (_) { return url; } })()")

private fun documentBaseUriRaw(): JsString? =
    js("typeof document !== 'undefined' && document.baseURI ? document.baseURI : null")

private fun documentBaseUri(): String? =
    documentBaseUriRaw()?.toString()?.takeIf { it.isNotBlank() }

private fun isAbsoluteResourceUrl(url: String): Boolean =
    url.startsWith("//") || url.startsWith("/") || URL_SCHEME_REGEX.containsMatchIn(url)
