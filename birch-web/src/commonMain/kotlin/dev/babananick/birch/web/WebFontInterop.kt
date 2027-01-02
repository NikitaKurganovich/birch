@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private val FONT_FILE_SANITIZE_REGEX = Regex("[^A-Za-z0-9_-]+")

private fun registerCssFontFaceJs(familyName: JsString, url: JsString): Unit = js(
    """(() => {
        try {
            const registry = (globalThis.__birchFontFaces = globalThis.__birchFontFaces || new Map());
            const name = familyName.toString();
            const sourceUrl = url.toString();
            const key = name + "|" + sourceUrl;
            const previous = registry.get(key);
            if (previous && (previous.failed || (previous.url === sourceUrl))) return;
            if (previous) {
                registry.delete(key);
                try { if (document.fonts && previous.face) document.fonts.delete(previous.face); } catch (e) {}
            }
            if (typeof FontFace === 'undefined' || typeof document === 'undefined' || !document.fonts) return;
            const quoted = '"' + name.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\A ').replace(/\r/g, '\\D ').replace(/\f/g, '\\C ').replace(/\u0000/g, '') + '"';
            const face = new FontFace(quoted, 'url(' + JSON.stringify(sourceUrl) + ')');
            registry.set(key, { url: sourceUrl, face: face, failed: false });
            document.fonts.add(face);
            Promise.resolve(face.load()).catch(() => {
                const current = registry.get(key);
                if (current && current.face === face) {
                    registry.set(key, { url: sourceUrl, face: null, failed: true });
                    try { if (document.fonts) document.fonts.delete(face); } catch (e) {}
                }
            });
        } catch (e) {}
    })()"""
)

private fun acquireBlobObjectUrlJs(blob: JsAny): String = js(
    """(() => {
        try {
            if (typeof URL === 'undefined' || typeof URL.createObjectURL !== 'function') return '';
            const byBlob = (globalThis.__birchBlobUrls = globalThis.__birchBlobUrls || new Map());
            const byUrl = (globalThis.__birchBlobUrlsByUrl = globalThis.__birchBlobUrlsByUrl || new Map());
            const entry = byBlob.get(blob);
            if (entry) { entry.count++; return entry.url; }
            const newUrl = URL.createObjectURL(blob);
            byBlob.set(blob, { url: newUrl, count: 1 });
            byUrl.set(newUrl, blob);
            return newUrl;
        } catch (e) {
            return '';
        }
    })()"""
)

private fun releaseBlobObjectUrlJs(url: JsString): Unit = js(
    """(() => {
        try {
            if (typeof URL === 'undefined' || typeof URL.revokeObjectURL !== 'function') return;
            const byBlob = (globalThis.__birchBlobUrls = globalThis.__birchBlobUrls || new Map());
            const byUrl = (globalThis.__birchBlobUrlsByUrl = globalThis.__birchBlobUrlsByUrl || new Map());
            const blob = byUrl.get(url.toString());
            if (!blob) return;
            const entry = byBlob.get(blob);
            if (!entry) return;
            entry.count--;
            if (entry.count <= 0) {
                URL.revokeObjectURL(url.toString());
                byBlob.delete(blob);
                byUrl.delete(url.toString());
            }
        } catch (e) {}
    })()"""
)

private fun isBlobHandleJs(handle: JsAny): Boolean = js(
    """(() => {
        try {
            return typeof Blob !== 'undefined' && handle instanceof Blob;
        } catch (e) {
            return false;
        }
    })()"""
)

private fun platformFontFamilyJs(handle: JsAny?): String = js(
    """(() => {
        try {
            const h = handle;
            const raw = (h && typeof h.family === 'string' && h.family) ? h.family : (h && h.family ? String(h.family) : '');
            if (!raw) return '';
            const escaped = raw.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\A ').replace(/\r/g, '\\D ').replace(/\f/g, '\\C ').replace(/\u0000/g, '');
            return '"' + escaped + '"';
        } catch (e) {}
        return '';
    })()"""
)

private fun platformImageUrlJs(handle: JsAny?): String = js(
    """(() => {
        try {
            const h = handle;
            if (typeof h === 'string') return h;
            if (h && typeof h.src === 'string' && h.src) return h.src;
            if (h && typeof h.toDataURL === 'function') return h.toDataURL();
        } catch (e) {}
        return '';
    })()"""
)

private fun createTestBlobJs(content: JsString): JsAny = js("new Blob([content.toString()])")

/**
 * Registers a CSS `@font-face` for [familyName] at [url] with the document.
 */
internal fun registerCssFontFace(familyName: String, url: String) {
    registerCssFontFaceJs(familyName.toJsString(), url.toJsString())
}

/** Mint (or reuse) an object URL for [blob], tracking the reference count. */
internal fun acquireBlobObjectUrl(blob: Any): String? {
    val handle = blob as? JsAny ?: return null
    return acquireBlobObjectUrlJs(handle).takeIf { it.isNotBlank() }
}

/** Release one previously acquired blob object URL; revokes when the count reaches 0. */
internal fun releaseBlobObjectUrl(url: String) {
    releaseBlobObjectUrlJs(url.toJsString())
}

/** True when [handle] is a Blob (a reference-counted object URL source). */
internal fun isBlobHandle(handle: Any): Boolean =
    (handle as? JsAny)?.let { isBlobHandleJs(it) } ?: false

/** Test-only helper: creates a Blob with [content]. */
internal fun createTestBlob(content: String): Any =
    createTestBlobJs(content.toJsString())

/** CSS `font-family` value for a non-string platform font handle (e.g. a JS `FontFace.family`), or null. */
internal fun platformFontFamilyCss(handle: Any): String? =
    platformFontFamilyJs(handle as? JsAny).takeIf { it.isNotBlank() }

/** URL for a non-string platform image handle (e.g. `HTMLImageElement.src`, canvas data URL), or null. */
internal fun platformImageSourceUrl(handle: Any): String? =
    platformImageUrlJs(handle as? JsAny).takeIf { it.isNotBlank() }

internal fun cssQuotedFontFamily(name: String): String {
    val escaped = buildString {
        for (c in name) {
            when (c) {
                '\u0000' -> {} // strip NUL bytes entirely
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\A ")
                '\r' -> append("\\D ")
                '\u000C' -> append("\\C ")
                else -> append(c)
            }
        }
    }
    return "\"" + escaped + "\""
}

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
            .substringBeforeLast('.').replace(FONT_FILE_SANITIZE_REGEX, "-")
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

private val fontDataUrlCache = HashMap<String, String>()
private const val FONT_DATA_URL_CACHE_LIMIT = 32

private fun contentKey(data: ByteArray): String {
    var hash = 0xcbf29ce484222325uL
    for (b in data) {
        hash = (hash xor b.toUByte().toULong()) * 0x100000001b3uL
    }
    return "${data.size}:${hash.toString(16)}"
}

private fun fontDataUrlFor(source: FontSource.Bytes): String {
    val key = contentKey(source.data)
    fontDataUrlCache[key]?.let { return it }
    val encoded = fontDataUrl(source.data)
    if (fontDataUrlCache.size >= FONT_DATA_URL_CACHE_LIMIT) fontDataUrlCache.clear()
    fontDataUrlCache[key] = encoded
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
