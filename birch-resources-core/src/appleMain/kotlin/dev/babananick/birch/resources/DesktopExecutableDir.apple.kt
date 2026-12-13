package dev.babananick.birch.resources

import platform.Foundation.NSBundle

internal actual fun currentExecutableDirectory(): String? {
    val fullPath = NSBundle.mainBundle.executablePath ?: return null
    val slash = fullPath.lastIndexOf('/')
    return when {
        slash > 0 -> fullPath.substring(0, slash)
        slash == 0 -> "/"
        else -> null
    }
}
