package dev.babananick.birch.resources

import java.io.IOException

public actual suspend fun FileResource.readBytes(): ByteArray {
    val context = BirchResourceContext.currentOrNull
        ?: throw IllegalStateException(
            "birch-resources Android context is not initialized. " +
                "Enable androidx.startup provider merging, or call " +
                "BirchResourceContext.initialize(context) from Application.onCreate().",
        )
    val normalizedKey = key.removePrefix("/")
    for (candidate in androidFileResourceCandidates(normalizedKey)) {
        try {
            context.assets.open(candidate).use { return it.readBytes() }
        } catch (_: IOException) {
            // Try the next generated layout.
        }
    }
    throw IllegalArgumentException("Missing Android asset file resource '$key'")
}

private fun androidFileResourceCandidates(key: String): List<String> = listOf(
    "birchResources/files/$key",
    "birchResources/$key",
    "birch-resources/$key",
    key,
)
