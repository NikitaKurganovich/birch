@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.FILE
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.fopen
import platform.posix.stat

internal actual fun openDesktopBinaryRead(path: String): CPointer<FILE>? = fopen(path, "rb")

internal actual fun isDesktopRegularFile(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    if (stat(path, st.ptr) != 0) return false
    (st.st_mode.toInt() and S_IFMT) == S_IFREG
}
