@file:JvmName("FileResourcesKt")

package dev.babananick.birch.resources

import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

public actual suspend fun FileResource.readBytes(): ByteArray = withContext(Dispatchers.IO) {
    val context = BirchResourceContext.currentOrNull
        ?: throw IllegalStateException(
            "birch-resources Android context is not initialized. " +
                "Enable androidx.startup provider merging, or call " +
                "BirchResourceContext.initialize(context) from Application.onCreate().",
        )
    val normalizedKey = validateRelativeResourceKey(key)
    for (candidate in androidFileResourceCandidates(normalizedKey, moduleAnchor)) {
        try {
            context.assets.open(candidate).use { return@withContext it.readBytes() }
        } catch (_: FileNotFoundException) {
            // Try the next generated layout.
        }
    }
    throw IllegalStateException("Missing Android asset file resource '$key'")
}

private fun validateRelativeResourceKey(rawKey: String): String {
    if (rawKey.isBlank() || rawKey.contains('\u0000') || rawKey.contains('\\') || rawKey.startsWith('/')) {
        throw IllegalStateException("Invalid Android asset file resource key '$rawKey'")
    }
    val segments = rawKey.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
        throw IllegalStateException("Invalid Android asset file resource key '$rawKey'")
    }
    return rawKey
}

private fun androidFileResourceCandidates(key: String, moduleAnchor: String): List<String> = buildList {
    val anchorPath = moduleAnchor.replace('.', '/').trim('/')
    if (anchorPath.isNotEmpty()) {
        add("birchResources/$anchorPath/files/$key")
        add("birchResources/$anchorPath/$key")
    } else {
        add("birchResources/files/$key")
        add("birchResources/$key")
    }
}
