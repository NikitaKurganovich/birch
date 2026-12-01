package birch.core.image

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Fetches remote image bytes for [ImageSource.Remote] sources.
 *
 * Birch keeps networking *out of* the display layer: the native image view
 * (`ImageView`, `UIImageView`, `GtkImage`, `<img>`, Compose `Image`, raylib
 * texture) always renders local data, and this SPI supplies the encoded bytes
 * for `http(s)` links. Swap the engine to back remote images with **Ktor**,
 * **OkHttp**, **Retrofit**, `NSURLSession`, `libsoup`, `HttpClient`, a cache,
 * or a test fake — return the raw encoded bytes (PNG/JPEG/...); the native
 * view decodes them.
 *
 * ```kotlin
 * CompositionLocalProvider(
 *     LocalBirchImageNetworkEngine provides ImageNetworkEngine { url, headers ->
 *         myKtorClient.get(url) { headers.forEach { (k, v) -> header(k, v) } }.body()
 *     },
 * ) { /* ... */ }
 * ```
 */
public fun interface ImageNetworkEngine {
    /**
     * Fetch [url], sending [headers], and return the raw encoded image bytes.
     * Throws on failure; renderers treat a thrown error as "no image" and emit
     * no pixels for that source.
     */
    public suspend fun fetch(url: String, headers: Map<String, String>): ByteArray
}

/**
 * Composition local overriding the [ImageNetworkEngine] used for
 * [ImageSource.Remote]. `null` (default) uses [DefaultImageNetworkEngine].
 *
 * Provide a custom engine to route remote images through Ktor / OkHttp /
 * Retrofit / your own cache:
 * `CompositionLocalProvider(LocalBirchImageNetworkEngine provides myEngine)`.
 */
public val LocalBirchImageNetworkEngine: ProvidableCompositionLocal<ImageNetworkEngine?> =
    staticCompositionLocalOf { null }

/**
 * Built-in [ImageNetworkEngine] used when [LocalBirchImageNetworkEngine] is
 * `null`, backed by each platform's native HTTP stack where one exists
 * (Android `HttpURLConnection`, JVM `java.net.http`, Apple `NSURLSession`,
 * browser `fetch`). `null` on platforms without a built-in network stack
 * (pure Kotlin/Native); remote images there require a custom
 * [ImageNetworkEngine], or native remote display where the toolkit supports it
 * (e.g. web `<img src>`).
 */
public expect val DefaultImageNetworkEngine: ImageNetworkEngine?

/** Resolves the engine for a remote fetch: explicit [override] wins over [DefaultImageNetworkEngine]. */
public fun resolveImageNetworkEngine(override: ImageNetworkEngine?): ImageNetworkEngine? =
    override ?: DefaultImageNetworkEngine

/**
 * Fetches raw encoded bytes for a remote [source] through [engine]
 * (falling back to [DefaultImageNetworkEngine]).
 *
 * @throws IllegalStateException if no [ImageNetworkEngine] is available.
 */
public suspend fun fetchRemoteImageBytes(
    source: ImageSource.Remote,
    engine: ImageNetworkEngine?,
): ByteArray {
    val resolved = resolveImageNetworkEngine(engine)
        ?: error(
            "No ImageNetworkEngine available for remote image '${source.url}'. " +
                "Provide one via LocalBirchImageNetworkEngine (e.g. Ktor, OkHttp, Retrofit).",
        )
    return resolved.fetch(source.url, source.headers)
}
