@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources

import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import platform.windows.GetModuleFileNameW

internal actual fun currentExecutableDirectory(): String? = memScoped {
    val bufferSize = 4096
    val buffer = allocArray<UShortVar>(bufferSize)
    val len = GetModuleFileNameW(null, buffer, bufferSize.toUInt()).toInt()
    if (len <= 0 || len >= bufferSize) return null
    val fullPath = CharArray(len) { idx -> buffer[idx].toInt().toChar() }.concatToString()
    val slash = maxOf(fullPath.lastIndexOf('\\'), fullPath.lastIndexOf('/'))
    when {
        slash == 2 && fullPath.length >= 3 && fullPath[1] == ':' -> fullPath.substring(0, 3)
        slash > 0 -> fullPath.substring(0, slash)
        else -> null
    }
}
