package dev.babananick.birch.core.image

/**
 * Pure Kotlin/Native has no built-in HTTP stack. Remote images require a custom
 * [ImageNetworkEngine] (e.g. Ktor CIO).
 */
public actual val DefaultImageNetworkEngine: ImageNetworkEngine? = null
