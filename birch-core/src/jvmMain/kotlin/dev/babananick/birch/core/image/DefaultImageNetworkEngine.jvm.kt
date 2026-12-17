@file:JvmName("DefaultImageNetworkEngineKt")

package dev.babananick.birch.core.image

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** JVM actual: `java.net.HttpURLConnection` on [Dispatchers.IO]. */
public actual val DefaultImageNetworkEngine: ImageNetworkEngine? =
    ImageNetworkEngine { url, headers -> fetchViaHttpUrlConnectionJvm(url, headers) }

internal suspend fun fetchViaHttpUrlConnectionJvm(url: String, headers: Map<String, String>): ByteArray =
    withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 30_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) {
                error("Image fetch failed: HTTP $code for $url")
            }
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
