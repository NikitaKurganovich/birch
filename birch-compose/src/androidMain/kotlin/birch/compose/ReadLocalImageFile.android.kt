package birch.compose

internal actual fun readLocalImageFile(path: String): ByteArray? =
    runCatching { java.io.File(path).readBytes() }.getOrNull()
