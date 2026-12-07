package dev.babananick.birch.core.image

/**
 * Kotlin/Wasm shares the browser environment, but Birch's pure-DOM web
 * renderer uses native `<img src>` remote loading; no core Kotlin-side fetch
 * engine is shipped. Provide a custom [ImageNetworkEngine] for
 * Compose-on-Wasm remote images.
 */
public actual val DefaultImageNetworkEngine: ImageNetworkEngine? = null
