@file:JvmName("WebResourcePlatformKt")

package dev.babananick.birch.resources

internal actual suspend fun fetchResourceBytes(url: String): ByteArray =
    throw UnsupportedOperationException(
        "Birch async resource loading (preloadLocale, Web file assets) has no Android backend. " +
            "Android resource packs resolve payloads through platform res/assets handles.",
    )

internal actual fun resolveResourceUrl(url: String): String = url
