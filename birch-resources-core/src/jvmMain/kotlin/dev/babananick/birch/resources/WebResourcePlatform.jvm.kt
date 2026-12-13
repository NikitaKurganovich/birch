@file:JvmName("WebResourcePlatformKt")

package dev.babananick.birch.resources

internal actual suspend fun fetchResourceBytes(url: String): ByteArray =
    throw UnsupportedOperationException(
        "Birch async resource loading (preloadLocale, Web file assets) has no JVM backend. " +
            "JVM resource packs inline every locale into the generated catalog.",
    )

internal actual fun resolveResourceUrl(url: String): String = url
