package dev.babananick.birch.resources

import java.io.File

public actual suspend fun FileResource.readBytes(): ByteArray {
    val normalizedKey = key.removePrefix("/")
    File(key).takeIf { it.isFile }?.let { return it.readBytes() }

    val loader = Thread.currentThread().contextClassLoader ?: FileResource::class.java.classLoader
    for (candidate in fileResourceCandidates(normalizedKey)) {
        loader?.getResourceAsStream(candidate)?.use { return it.readBytes() }
    }
    throw missingFileResource(key, moduleAnchor)
}

private fun fileResourceCandidates(key: String): List<String> = listOf(
    "birch-resources/$key",
    "birch-resources/files/$key",
    "files/$key",
)

private fun missingFileResource(key: String, moduleAnchor: String): IllegalStateException =
    IllegalStateException(
        "Missing file resource '$key'" +
            moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
