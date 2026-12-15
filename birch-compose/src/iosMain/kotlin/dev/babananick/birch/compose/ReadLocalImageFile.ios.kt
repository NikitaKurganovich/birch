@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.compose

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import platform.Foundation.NSData
import platform.Foundation.NSFileManager

internal actual fun readLocalImageFile(path: String): ByteArray? {
    val data = NSFileManager.defaultManager.contentsAtPath(path) ?: return null
    return data.toByteArray()
}

internal fun NSData.toByteArray(): ByteArray {
    val length = length.toInt()
    if (length == 0) return ByteArray(0)
    val source = bytes?.reinterpret<ByteVar>() ?: return ByteArray(0)
    return source.readBytes(length)
}
