package dev.babananick.birch.web

internal actual fun registerCssFontFace(familyName: String, url: String) {
    js(
        """
        (function() {
            try {
                const registry = (globalThis.__birchFontFaces = globalThis.__birchFontFaces || new Map());
                const name = familyName;
                const sourceUrl = url;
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
                Promise.resolve(face.load()).catch(function() {
                    const current = registry.get(key);
                    if (current && current.face === face) {
                        registry.set(key, { url: sourceUrl, face: null, failed: true });
                        try { if (document.fonts) document.fonts.delete(face); } catch (e) {}
                    }
                });
            } catch (e) {}
        })()
        """
    )
}

private fun acquireBlobObjectUrlJs(blob: Any): String = js(
    """
    (function() {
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
    })()
    """
)

internal actual fun acquireBlobObjectUrl(blob: Any): String? =
    acquireBlobObjectUrlJs(blob).takeIf { it.isNotBlank() }

internal actual fun releaseBlobObjectUrl(url: String) {
    js(
        """
        (function() {
            try {
                if (typeof URL === 'undefined' || typeof URL.revokeObjectURL !== 'function') return;
                const byBlob = (globalThis.__birchBlobUrls = globalThis.__birchBlobUrls || new Map());
                const byUrl = (globalThis.__birchBlobUrlsByUrl = globalThis.__birchBlobUrlsByUrl || new Map());
                const blob = byUrl.get(url);
                if (!blob) return;
                const entry = byBlob.get(blob);
                if (!entry) return;
                entry.count--;
                if (entry.count <= 0) {
                    URL.revokeObjectURL(url);
                    byBlob.delete(blob);
                    byUrl.delete(url);
                }
            } catch (e) {}
        })()
        """
    )
}

internal actual fun isBlobHandle(handle: Any): Boolean = js(
    """
    (function() {
        try {
            return typeof Blob !== 'undefined' && handle instanceof Blob;
        } catch (e) {
            return false;
        }
    })()
    """
)

internal actual fun platformFontFamilyCss(handle: Any): String? {
    val family: String = js(
        """
        (function() {
            try {
                const h = handle;
                const raw = (h && typeof h.family === 'string' && h.family) ? h.family : (h && h.family ? String(h.family) : '');
                if (!raw) return '';
                const escaped = raw.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\A ').replace(/\r/g, '\\D ').replace(/\f/g, '\\C ').replace(/\u0000/g, '');
                return '"' + escaped + '"';
            } catch (e) {}
            return '';
        })()
        """
    )
    return family.takeIf { it.isNotBlank() }
}

internal actual fun platformImageSourceUrl(handle: Any): String? {
    val url: String = js(
        """
        (function() {
            try {
                const h = handle;
                if (typeof h === 'string') return h;
                if (h && typeof h.src === 'string' && h.src) return h.src;
                if (h && typeof h.toDataURL === 'function') return h.toDataURL();
            } catch (e) {}
            return '';
        })()
        """
    )
    return url.takeIf { it.isNotBlank() }
}

internal actual fun createTestBlob(content: String): Any =
    js("new Blob([content])")
