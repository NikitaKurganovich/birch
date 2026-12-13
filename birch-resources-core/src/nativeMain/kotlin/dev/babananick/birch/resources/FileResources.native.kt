@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native file payloads are emitted by the Stage 2 desktop/Apple emitters
 * (R5/R6). Generated native packs install a backend via
 * [BirchNativeFileResources.registerFileReader]; without one, reads fail
 * with a clear error.
 */
public actual suspend fun FileResource.readBytes(): ByteArray = withContext(Dispatchers.Default) {
    // Registered native readers do synchronous bundle/file reads; they run off
    // the caller's (main) dispatcher. Dispatchers.IO is JVM-only in
    // kotlinx-coroutines, so native uses Default.
    BirchNativeFileResources.readBytes(this@readBytes)
        ?: throw IllegalStateException(
            "No native file backend is registered for file resource '$key'. " +
                "Platform file payloads are emitted by the native resource exporters " +
                "(Apple: call <Res>Apple.registerFileBackend() at startup, or access any " +
                "<Res>Apple member first; desktop: enableBirchDesktopFileResources()).",
        )
}

/**
 * Process-wide backend registry backing [FileResource.readBytes] on native
 * targets (R5). Generated Apple packs register a reader that resolves
 * `files/<subpath>` against the located resource bundle; desktop packs (R6)
 * register embedded-asset readers. First registration wins per resource key.
 */
public object BirchNativeFileResources {

    /**
     * Synchronous reader (`FileResource → raw bytes`, `null` when the pack
     * does not ship this key). Blocking reads are acceptable for native
     * bundle lookups; the `suspend` surface is kept cross-target.
     */
    public fun registerFileReader(reader: (FileResource) -> ByteArray?) {
        readers.update { current -> current + reader }
    }

    /** Snapshot read through registered readers (first non-null wins). */
    internal fun readBytes(resource: FileResource): ByteArray? {
        for (reader in readers.load()) {
            val bytes = try {
                reader(resource)
            } catch (_: Exception) {
                null
            } ?: continue
            return bytes
        }
        return null
    }

    /** Test hook: clears every registered reader. */
    public fun reset() {
        readers.store(emptyList())
        desktopRegistered.store(false)
    }

    internal fun registerDesktopFileReaderOnce(reader: (FileResource) -> ByteArray?) {
        if (desktopRegistered.compareAndSet(expectedValue = false, newValue = true)) {
            registerFileReader(reader)
        }
    }

    private val readers = AtomicReference<List<(FileResource) -> ByteArray?>>(emptyList())
    private val desktopRegistered = AtomicBoolean(false)
}

/**
 * Convenience registration for generated packs: installs [reader] through
 * [BirchNativeFileResources.registerFileReader].
 */
public fun nativeFileReader(reader: (FileResource) -> ByteArray?) {
    BirchNativeFileResources.registerFileReader(reader)
}
