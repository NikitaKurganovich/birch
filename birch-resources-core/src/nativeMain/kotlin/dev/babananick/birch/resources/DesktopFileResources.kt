@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.getenv
import kotlin.concurrent.atomics.AtomicReference

/** Returns the directory containing the running executable, or `null` if unavailable. */
internal expect fun currentExecutableDirectory(): String?

/** Native external-directory backend shared by GTK/Linux and Windows desktop packs. */
public object BirchDesktopFileResources {
    private val root = AtomicReference<String?>(null)

    /** Points raw `FileResource` reads at a generated `birch-resources/` distribution directory. */
    public fun useDirectory(path: String) {
        root.store(path.trimEnd('/', '\\'))
    }

    /** Registers the desktop file reader into [BirchNativeFileResources] once (idempotent). */
    public fun ensureFileBackendRegistered() {
        BirchNativeFileResources.registerDesktopFileReaderOnce(BirchDesktopFileResources::read)
    }

    /**
     * Resolves a distribution-relative asset path (e.g. `"images/logo.png"`,
     * `"fonts/inter.ttf"`, `"files/data.json"`) across the explicit root,
     * `BIRCH_RESOURCES_DIR`, `<exeDir>/birch-resources`, and `"birch-resources"`.
     */
    public fun resolveAssetPath(relativePath: String): String? {
        val normalized = relativePath.replace('\\', '/')
        if (normalized.isEmpty() || normalized.startsWith('/') || normalized.split('/').any { it == ".." }) {
            return null
        }
        val candidates = buildList {
            root.load()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            getenv("BIRCH_RESOURCES_DIR")?.toKString()?.trimEnd('/', '\\')?.takeIf { it.isNotEmpty() }?.let { add(it) }
            currentExecutableDirectory()?.trimEnd('/', '\\')?.takeIf { it.isNotEmpty() }?.let { add("$it/birch-resources") }
            add("birch-resources")
        }
        for (dir in candidates) {
            val candidate = "${dir.trimEnd('/', '\\')}/$normalized"
            val handle = fopen(candidate, "rb")
            if (handle != null) {
                fclose(handle)
                return candidate
            }
        }
        return null
    }

    public fun read(resource: FileResource): ByteArray? {
        if (resource.key.startsWith('/') || resource.key.split('/', '\\').any { it == ".." }) return null
        val explicitRoot = root.load()
        val path = if (explicitRoot != null) {
            "$explicitRoot/files/${resource.key}"
        } else {
            resolveAssetPath("files/${resource.key}") ?: return null
        }
        val file = fopen(path, "rb") ?: return null
        try {
            if (fseek(file, 0, SEEK_END) != 0) return null
            val length = ftell(file)
            if (length < 0 || fseek(file, 0, SEEK_SET) != 0) return null
            val bytes = ByteArray(length.toInt())
            if (bytes.isNotEmpty()) {
                val read = bytes.usePinned { fread(it.addressOf(0), 1u, bytes.size.toULong(), file) }
                if (read != bytes.size.toULong()) return null
            }
            return bytes
        } finally {
            fclose(file)
        }
    }
}

/** Installs the external-directory backend once for every native file descriptor. */
public fun enableBirchDesktopFileResources(path: String) {
    BirchDesktopFileResources.useDirectory(path)
    BirchDesktopFileResources.ensureFileBackendRegistered()
}
