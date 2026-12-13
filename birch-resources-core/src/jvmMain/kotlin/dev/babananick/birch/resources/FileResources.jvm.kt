@file:JvmName("FileResourcesKt")

package dev.babananick.birch.resources

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

public actual suspend fun FileResource.readBytes(): ByteArray = withContext(Dispatchers.IO) {
    // Absolute paths (tools/tests) are read directly; bare relative keys are
    // never resolved against the working directory, which silently changed
    // meaning with the process CWD.
    val keyFile = File(key)
    if (keyFile.isAbsolute && keyFile.isFile) return@withContext keyFile.readBytes()

    val normalizedKey = key.removePrefix("/")
    val loader = Thread.currentThread().contextClassLoader ?: FileResource::class.java.classLoader
    for (candidate in fileResourceCandidates(normalizedKey, moduleAnchor)) {
        loader?.getResourceAsStream(candidate)?.use { return@withContext it.readBytes() }
    }
    throw missingFileResource(key, moduleAnchor)
}

/**
 * Classpath candidates in lookup order. Generated JVM packs publish under
 * `birch-resources/<module package path>/files/<key>` ([moduleAnchor] disambiguates
 * modules that ship same-named files); the remaining entries cover app-local
 * resources and older layouts.
 */
private fun fileResourceCandidates(key: String, moduleAnchor: String): List<String> = buildList {
    val anchorPath = moduleAnchor.replace('.', '/').trim('/')
    if (anchorPath.isNotEmpty()) {
        add("birch-resources/$anchorPath/files/$key")
        add("birch-resources/$anchorPath/$key")
    }
    add("birch-resources/$key")
    add("birch-resources/files/$key")
    add("files/$key")
}

private fun missingFileResource(key: String, moduleAnchor: String): IllegalStateException =
    IllegalStateException(
        "Missing file resource '$key'" +
            moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
