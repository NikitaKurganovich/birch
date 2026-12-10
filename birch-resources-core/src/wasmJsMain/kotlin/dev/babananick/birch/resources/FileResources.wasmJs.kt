package dev.babananick.birch.resources

/**
 * Web file payloads are emitted as static assets by the Web exporter (R4).
 * Until then, generated Web packs have no file backend.
 */
public actual suspend fun FileResource.readBytes(): ByteArray =
    throw IllegalStateException(
        "No Web file backend is registered for file resource '$key'. " +
            "Platform file payloads are emitted by the Web resource exporter.",
    )
