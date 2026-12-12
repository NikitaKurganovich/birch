package dev.babananick.birch.web

import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Registers a CSS `@font-face` for [familyName] at [url] with the document.
 *
 * [url] is also the registration identity: byte fonts pass a content-carrying
 * data URL, so changed payloads under an unchanged [familyName] (for example
 * the same [FontSource.Bytes.familyHint]) replace the previously registered
 * face instead of being dropped as a duplicate.
 */
internal expect fun registerCssFontFace(familyName: String, url: String)

/** CSS `font-family` value for a non-string platform font handle (e.g. a JS `FontFace.family`), or null. */
internal expect fun platformFontFamilyCss(handle: Any): String?

/** URL for a non-string platform image handle (e.g. `HTMLImageElement.src`, canvas data URL), or null. */
internal expect fun platformImageSourceUrl(handle: Any): String?

internal fun cssQuotedFontFamily(name: String): String =
    "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

internal fun cssFontFamilyFromSource(source: FontSource): String = when (source) {
    is FontSource.System -> cssFontFamily(source.family)
    is FontSource.Named -> cssQuotedFontFamily(source.familyName)
    is FontSource.Bytes -> {
        val familyName = source.familyHint?.takeIf { it.isNotBlank() }
            ?: "BirchFont-${source.hashCode().toUInt().toString(16)}"
        registerCssFontFace(familyName, fontDataUrlFor(source))
        cssQuotedFontFamily(familyName)
    }
    is FontSource.FilePath -> {
        val base = source.path.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]+"), "-")
        val familyName = (base.takeIf { it.isNotBlank() } ?: "BirchFont") +
            "-${source.path.hashCode().toUInt().toString(16)}"
        registerCssFontFace(familyName, source.path)
        cssQuotedFontFamily(familyName)
    }
    is FontSource.PlatformHandle -> when (val handle = source.handle) {
        is String -> cssQuotedFontFamily(handle)
        else -> platformFontFamilyCss(handle) ?: cssFontFamily(FontFamily.Default)
    }
}

/**
 * Base64 data URLs are computed once per distinct [FontSource.Bytes] payload,
 * not once per text-node style application. Kotlin array equality/hashCode are
 * reference-based, so the cache keys on the payload array itself (stable while
 * the same style source is alive) and is bounded against churn.
 */
private val fontDataUrlCache = HashMap<ByteArray, String>()
private const val FONT_DATA_URL_CACHE_LIMIT = 32

private fun fontDataUrlFor(source: FontSource.Bytes): String {
    fontDataUrlCache[source.data]?.let { return it }
    val encoded = fontDataUrl(source.data)
    if (fontDataUrlCache.size >= FONT_DATA_URL_CACHE_LIMIT) fontDataUrlCache.clear()
    fontDataUrlCache[source.data] = encoded
    return encoded
}

/** `font-family` CSS for [source] when set, else for [family], else null. */
internal fun cssFontFamilyForStyle(source: FontSource?, family: FontFamily?): String? = when {
    source != null -> cssFontFamilyFromSource(source)
    family != null -> cssFontFamily(family)
    else -> null
}

@OptIn(ExperimentalEncodingApi::class)
internal fun fontDataUrl(data: ByteArray): String {
    val mime = when {
        data.size >= 4 && data[0] == 'w'.code.toByte() && data[1] == 'O'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == '2'.code.toByte() -> "font/woff2"
        data.size >= 4 && data[0] == 'w'.code.toByte() && data[1] == 'O'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() -> "font/woff"
        data.size >= 4 && data[0] == 'O'.code.toByte() && data[1] == 'T'.code.toByte() &&
            data[2] == 'T'.code.toByte() && data[3] == 'O'.code.toByte() -> "font/otf"
        else -> "font/ttf"
    }
    return "data:$mime;base64," + Base64.encode(data)
}
