@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.FILE
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.getenv
import kotlin.concurrent.atomics.AtomicReference

/** Returns the directory containing the running executable, or `null` if unavailable. */
internal expect fun currentExecutableDirectory(): String?

/** Opens a regular file for binary reading, supporting Unicode paths on Windows. */
internal expect fun openDesktopBinaryRead(path: String): CPointer<FILE>?

/** Returns `true` if [path] exists and is a regular file (not a directory). */
internal expect fun isDesktopRegularFile(path: String): Boolean

private const val MAX_DESKTOP_FILE_BYTES: Long = 256L * 1024L * 1024L

/** Native external-directory backend shared by GTK/Linux and Windows desktop packs. */
public object BirchDesktopFileResources {
    private val root = AtomicReference<String?>(null)

    /** Points raw `FileResource` reads at a generated `birch-resources/` distribution directory. */
    public fun useDirectory(path: String) {
        root.store(path.trimEnd('/', '\\').takeIf { it.isNotBlank() })
    }

    /** Clears any configured explicit directory root. */
    public fun reset() {
        root.store(null)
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
        val normalized = validateRelativePath(relativePath) ?: return null
        val candidates = buildList {
            root.load()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            getenv("BIRCH_RESOURCES_DIR")?.toKString()?.trimEnd('/', '\\')?.takeIf { it.isNotEmpty() }?.let { add(it) }
            currentExecutableDirectory()?.trimEnd('/', '\\')?.takeIf { it.isNotEmpty() }?.let { add("$it/birch-resources") }
            add("birch-resources")
        }
        for (dir in candidates) {
            val candidate = "${dir.trimEnd('/', '\\')}/$normalized"
            if (isDesktopRegularFile(candidate)) {
                return candidate
            }
        }
        return null
    }

    public fun read(resource: FileResource): ByteArray? {
        val normalizedKey = validateRelativePath(resource.key) ?: return null
        val anchorPath = resource.moduleAnchor.replace('.', '/').trim('/')
        val relativeCandidates = buildList {
            if (anchorPath.isNotEmpty()) {
                add("$anchorPath/files/$normalizedKey")
            }
            add("files/$normalizedKey")
        }
        val explicitRoot = root.load()
        val path = relativeCandidates.firstNotNullOfOrNull { rel ->
            if (explicitRoot != null) {
                "$explicitRoot/$rel".takeIf { isDesktopRegularFile(it) }
            } else {
                resolveAssetPath(rel)
            }
        } ?: return null
        val file = openDesktopBinaryRead(path) ?: return null
        try {
            if (fseek(file, 0, SEEK_END) != 0) return null
            val length = ftell(file).toLong()
            if (length < 0L || length > MAX_DESKTOP_FILE_BYTES || length > Int.MAX_VALUE.toLong()) return null
            if (fseek(file, 0, SEEK_SET) != 0) return null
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

    private fun validateRelativePath(rawPath: String): String? {
        if (rawPath.isBlank() || rawPath.contains('\u0000')) return null
        if (rawPath.startsWith('/') || rawPath.startsWith('\\')) return null
        if (rawPath.length >= 2 && rawPath[1] == ':') return null
        val normalized = rawPath.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return normalized
    }
}

/** Installs the external-directory backend once for every native file descriptor. */
public fun enableBirchDesktopFileResources(path: String) {
    BirchDesktopFileResources.useDirectory(path)
    BirchDesktopFileResources.ensureFileBackendRegistered()
}
