@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.babananick.birch.core.image

import kotlinx.coroutines.await

/** JS actual: native `fetch`, response `arrayBuffer` -> base64 -> [kotlin.io.encoding.Base64]. */
public actual val DefaultImageNetworkEngine: ImageNetworkEngine? =
    ImageNetworkEngine { url, headers -> kotlin.io.encoding.Base64.Default.decode(fetchToBase64(url, headers)) }

private val fetchToBase64Fn: (String, Array<Array<String>>) -> kotlin.js.Promise<String> = js(
    """
    function(url, headerPairs) {
        var init = { headers: {} };
        for (var i = 0; i < headerPairs.length; i++) { init.headers[headerPairs[i][0]] = headerPairs[i][1]; }
        return fetch(url, init).then(function(r) {
            if (!r.ok) throw new Error('Image fetch failed: HTTP ' + r.status + ' for ' + url);
            return r.arrayBuffer();
        }).then(function(buf) {
            var bytes = new Uint8Array(buf);
            var binary = '';
            var chunk = 0x8000;
            for (var i = 0; i < bytes.length; i += chunk) {
                binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
            }
            return btoa(binary);
        });
    }
    """,
)

private suspend fun fetchToBase64(url: String, headers: Map<String, String>): String {
    val pairs = headers.entries.map { arrayOf(it.key, it.value) }.toTypedArray()
    return fetchToBase64Fn(url, pairs).await()
}
