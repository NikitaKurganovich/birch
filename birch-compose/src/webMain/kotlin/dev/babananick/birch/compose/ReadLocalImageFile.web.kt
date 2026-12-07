package dev.babananick.birch.compose

/** Browsers can't read arbitrary local files; use [dev.babananick.birch.core.image.ImageSource.Remote]/`Bytes`. */
internal actual fun readLocalImageFile(path: String): ByteArray? = null
