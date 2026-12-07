@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.core.image

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Apple actual: `NSURLSession` shared session. */
public actual val DefaultImageNetworkEngine: ImageNetworkEngine? =
    ImageNetworkEngine { url, headers -> fetchViaNSURLSession(url, headers) }

private suspend fun fetchViaNSURLSession(url: String, headers: Map<String, String>): ByteArray =
    suspendCancellableCoroutine { cont ->
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            cont.resumeWithException(IllegalArgumentException("Invalid URL: $url"))
            return@suspendCancellableCoroutine
        }
        val request = NSMutableURLRequest.requestWithURL(nsUrl)
        headers.forEach { (name, value) -> request.setValue(value, forHTTPHeaderField = name) }
        val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
            if (!cont.isActive) return@dataTaskWithRequest
            if (error != null) {
                cont.resumeWithException(IllegalStateException("Image fetch failed for $url: ${error.localizedDescription}"))
                return@dataTaskWithRequest
            }
            val httpCode = (response as? NSHTTPURLResponse)?.statusCode?.toInt()
            if (httpCode != null && httpCode !in 200..299) {
                cont.resumeWithException(IllegalStateException("Image fetch failed: HTTP $httpCode for $url"))
                return@dataTaskWithRequest
            }
            cont.resume(data.toByteArray())
        }
        cont.invokeOnCancellation { task.cancel() }
        task.resume()
    }

private fun NSData?.toByteArray(): ByteArray {
    if (this == null) return ByteArray(0)
    val length = length.toInt()
    if (length == 0) return ByteArray(0)
    val source = bytes?.reinterpret<ByteVar>() ?: return ByteArray(0)
    return source.readBytes(length)
}
