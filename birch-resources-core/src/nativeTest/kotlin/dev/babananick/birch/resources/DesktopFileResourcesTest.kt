@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.getenv
import platform.posix.remove
import platform.posix.rmdir
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal expect fun posixMkdir(path: String): Int

class DesktopFileResourcesTest {

    @AfterTest
    fun tearDown() {
        BirchDesktopFileResources.reset()
        BirchNativeFileResources.reset()
    }

    @Test
    fun resolvesAssetsAndRejectsTraversal() = runTest {
        assertNull(BirchDesktopFileResources.resolveAssetPath("/etc/passwd"))
        assertNull(BirchDesktopFileResources.resolveAssetPath("../secret.txt"))
        assertNull(BirchDesktopFileResources.resolveAssetPath("files/../../secret.txt"))
        assertNull(BirchDesktopFileResources.resolveAssetPath(""))
        assertNull(BirchDesktopFileResources.resolveAssetPath("C:\\secret.txt"))
        assertNull(BirchDesktopFileResources.resolveAssetPath("\\\\server\\share\\secret.txt"))

        val baseTmp = (getenv("TMPDIR")?.toKString() ?: getenv("TEMP")?.toKString() ?: "/tmp").trimEnd('/', '\\')
        val tmpRoot = "$baseTmp/birch_desktop_res_test"
        val filesDir = "$tmpRoot/files"
        posixMkdir(tmpRoot)
        posixMkdir(filesDir)
        val payload = "hello desktop".encodeToByteArray()
        val filePath = "$filesDir/hello.txt"
        val handle = fopen(filePath, "wb")
        assertNotNull(handle)
        try {
            payload.usePinned { fwrite(it.addressOf(0), 1u, payload.size.toULong(), handle) }
        } finally {
            fclose(handle)
        }

        try {
            BirchDesktopFileResources.useDirectory(tmpRoot)
            val resolved = BirchDesktopFileResources.resolveAssetPath("files/hello.txt")
            assertEquals(filePath, resolved)

            BirchNativeFileResources.reset()
            BirchDesktopFileResources.ensureFileBackendRegistered()
            BirchDesktopFileResources.ensureFileBackendRegistered()

            val readBack = FileResource("hello.txt").readBytes()
            assertTrue(readBack.contentEquals(payload))
        } finally {
            remove(filePath)
            rmdir(filesDir)
            rmdir(tmpRoot)
        }
    }
}
