@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import kotlin.concurrent.atomics.AtomicReference

/** Native external-directory backend shared by GTK/Linux and Windows desktop packs. */
public object BirchDesktopFileResources {
    private val root = AtomicReference<String?>(null)

    /** Points raw `FileResource` reads at a generated `birch-resources/` distribution directory. */
    public fun useDirectory(path: String) {
        root.store(path.trimEnd('/', '\\'))
    }

    public fun read(resource: FileResource): ByteArray? {
        val directory = root.load() ?: return null
        if (resource.key.startsWith('/') || resource.key.split('/', '\\').any { it == ".." }) return null
        val file = fopen("$directory/files/${resource.key}", "rb") ?: return null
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
    BirchNativeFileResources.registerFileReader(BirchDesktopFileResources::read)
}
