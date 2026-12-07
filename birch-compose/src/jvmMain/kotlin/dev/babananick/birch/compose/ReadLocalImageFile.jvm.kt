package dev.babananick.birch.compose

internal actual fun readLocalImageFile(path: String): ByteArray? =
    runCatching {
        val cleaned = if (path.startsWith("file://")) path.removePrefix("file://") else path
        java.io.File(java.net.URI(cleaned).path ?: cleaned).readBytes()
    }.getOrNull().let { it ?: runCatching { java.io.File(path.removePrefix("file://")).readBytes() }.getOrNull() }
