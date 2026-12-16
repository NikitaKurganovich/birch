package dev.babananick.birch.resources

import platform.posix.mkdir

internal actual fun posixMkdir(path: String): Int = mkdir(path, 493u)
