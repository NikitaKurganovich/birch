@file:JvmName("FileResourcesKt")

package dev.babananick.birch.resources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

public actual suspend fun FileResource.readBytes(): ByteArray = withContext(Dispatchers.IO) {
    val normalizedKey = validateRelativeResourceKey(key)
    val contextLoader = Thread.currentThread().contextClassLoader
    val classLoader = FileResource::class.java.classLoader
    val loaders = listOfNotNull(contextLoader, classLoader).distinct()
    for (candidate in fileResourceCandidates(normalizedKey, moduleAnchor)) {
        for (loader in loaders) {
            loader.getResourceAsStream(candidate)?.use { return@withContext it.readBytes() }
        }
    }
    throw missingFileResource(key, moduleAnchor)
}

private fun validateRelativeResourceKey(rawKey: String): String {
    if (rawKey.isBlank() || rawKey.contains('\u0000') || rawKey.contains('\\') || rawKey.startsWith('/')) {
        throw IllegalStateException("Invalid file resource key '$rawKey'")
    }
    val segments = rawKey.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
        throw IllegalStateException("Invalid file resource key '$rawKey'")
    }
    return rawKey
}

/**
 * Classpath candidates in lookup order. Generated JVM packs publish under
 * `birch-resources/<module package path>/files/<key>` ([moduleAnchor] disambiguates
 * modules that ship same-named files); when [moduleAnchor] is empty, unanchored
 * app-local layouts are searched.
 */
private fun fileResourceCandidates(key: String, moduleAnchor: String): List<String> = buildList {
    val anchorPath = moduleAnchor.replace('.', '/').trim('/')
    if (anchorPath.isNotEmpty()) {
        add("birch-resources/$anchorPath/files/$key")
        add("birch-resources/$anchorPath/$key")
    } else {
        add("birch-resources/$key")
        add("birch-resources/files/$key")
        add("files/$key")
    }
}

private fun missingFileResource(key: String, moduleAnchor: String): IllegalStateException =
    IllegalStateException(
        "Missing file resource '$key'" +
            moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
