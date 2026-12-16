package dev.babananick.birch.resources

import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager

internal actual fun currentExecutableDirectory(): String? {
    val fullPath = NSBundle.mainBundle.executablePath ?: return null
    val slash = fullPath.lastIndexOf('/')
    val exeDir = when {
        slash > 0 -> fullPath.substring(0, slash)
        slash == 0 -> "/"
        else -> return null
    }
    if (exeDir.endsWith("/Contents/MacOS")) {
        val resourcesDir = exeDir.removeSuffix("/MacOS") + "/Resources"
        if (NSFileManager.defaultManager.fileExistsAtPath(resourcesDir)) {
            return resourcesDir
        }
    }
    return exeDir
}
