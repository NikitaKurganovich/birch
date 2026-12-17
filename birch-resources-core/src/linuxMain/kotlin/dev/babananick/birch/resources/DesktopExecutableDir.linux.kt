@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import platform.posix.readlink

internal actual fun currentExecutableDirectory(): String? = memScoped {
    val bufferSize = 4096
    val buffer = allocArray<ByteVar>(bufferSize)
    val len = readlink("/proc/self/exe", buffer, (bufferSize - 1).convert()).toInt()
    if (len <= 0 || len >= bufferSize - 1) return null
    buffer[len] = 0
    val fullPath = buffer.toKString()
    val slash = fullPath.lastIndexOf('/')
    when {
        slash > 0 -> fullPath.substring(0, slash)
        slash == 0 -> "/"
        else -> null
    }
}
