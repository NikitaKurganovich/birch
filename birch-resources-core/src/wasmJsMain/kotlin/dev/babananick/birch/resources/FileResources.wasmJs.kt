package dev.babananick.birch.resources

/**
 * Web file payloads are emitted as static assets and registered into
 * [BirchAsyncResources] by the Web resource exporter (R4); reads go through
 * `fetch` against the resolved asset URL.
 */
public actual suspend fun FileResource.readBytes(): ByteArray {
    val url = BirchAsyncResources.fileUrl(key, moduleAnchor)
        ?: throw IllegalStateException(
            "No Web file asset is registered for file resource '$key'. " +
                "Static file payloads are emitted and registered by the Web resource exporter.",
        )
    return fetchResourceBytes(resolveResourceUrl(url))
}
