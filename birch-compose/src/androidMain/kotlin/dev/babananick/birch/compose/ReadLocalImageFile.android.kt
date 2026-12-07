package dev.babananick.birch.compose

internal actual fun readLocalImageFile(path: String): ByteArray? =
    runCatching {
        // `ImageSource.LocalFile` accepts a plain path or a `file://` URL;
        // (`content://` scoped-storage URIs are not plain files — see note).
        val cleaned = if (path.startsWith("file://")) path.removePrefix("file://") else path
        java.io.File(java.net.URI(cleaned).path ?: cleaned).readBytes()
    }.getOrNull().let { it ?: runCatching { java.io.File(path.removePrefix("file://")).readBytes() }.getOrNull() }
