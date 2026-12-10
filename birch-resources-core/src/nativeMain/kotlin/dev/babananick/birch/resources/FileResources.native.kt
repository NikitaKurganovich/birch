package dev.babananick.birch.resources

/**
 * Native file payloads are emitted by the Stage 2 desktop/Apple emitters
 * (R5/R6). Until then, generated native packs have no file backend.
 */
public actual suspend fun FileResource.readBytes(): ByteArray =
    throw IllegalStateException(
        "No native file backend is registered for file resource '$key'. " +
            "Platform file payloads are emitted by the native resource exporters.",
    )
