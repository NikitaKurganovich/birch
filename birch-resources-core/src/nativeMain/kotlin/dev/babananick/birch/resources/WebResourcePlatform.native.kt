package dev.babananick.birch.resources

internal actual suspend fun fetchResourceBytes(url: String): ByteArray =
    throw UnsupportedOperationException(
        "Birch async resource loading (preloadLocale, Web file assets) has no native backend. " +
            "Native resource packs are emitted by the desktop/Apple resource exporters.",
    )

internal actual fun resolveResourceUrl(url: String): String = url
