@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import platform.posix.FILE
import platform.posix._wfopen
import platform.windows.FILE_ATTRIBUTE_DIRECTORY
import platform.windows.GetFileAttributesW
import platform.windows.INVALID_FILE_ATTRIBUTES

internal actual fun openDesktopBinaryRead(path: String): CPointer<FILE>? = memScoped {
    val wPath = path.toUtf16NullTerminated(this)
    val wMode = "rb".toUtf16NullTerminated(this)
    _wfopen(wPath, wMode)
}

internal actual fun isDesktopRegularFile(path: String): Boolean = memScoped {
    val wPath = path.toUtf16NullTerminated(this)
    val attrs = GetFileAttributesW(wPath)
    attrs != INVALID_FILE_ATTRIBUTES && (attrs and FILE_ATTRIBUTE_DIRECTORY.toUInt()) == 0u
}

private fun String.toUtf16NullTerminated(scope: kotlinx.cinterop.MemScope): CPointer<UShortVar> {
    val buf = scope.allocArray<UShortVar>(length + 1)
    for (i in indices) {
        buf[i] = this[i].code.toUShort()
    }
    buf[length] = 0u
    return buf
}
