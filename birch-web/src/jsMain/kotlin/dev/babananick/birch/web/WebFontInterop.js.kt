package dev.babananick.birch.web

internal actual fun registerCssFontFace(familyName: String, url: String) {
    js(
        """
        (() => {
            try {
                const registry = (window.__birchFontFaces = window.__birchFontFaces || new Set());
                if (registry.has(familyName)) return;
                registry.add(familyName);
                if (typeof FontFace === 'undefined' || !document.fonts) return;
                const face = new FontFace(familyName, 'url(' + JSON.stringify(url) + ')');
                document.fonts.add(face);
                face.load();
            } catch (e) {}
        })()
        """,
    )
}

internal actual fun platformFontFamilyCss(handle: Any): String? {
    val family: String = js(
        """
        (() => {
            try {
                const h = handle;
                if (h && typeof h.family === 'string' && h.family) return '"' + h.family.replace(/"/g, '') + '"';
                if (h && h.family) return '"' + String(h.family).replace(/"/g, '') + '"';
            } catch (e) {}
            return '';
        })()
        """,
    )
    return family.takeIf { it.isNotBlank() }
}

internal actual fun platformImageSourceUrl(handle: Any): String? {
    val url: String = js(
        """
        (() => {
            try {
                const h = handle;
                if (typeof h === 'string') return h;
                if (h && typeof h.src === 'string' && h.src) return h.src;
                if (h && typeof h.toDataURL === 'function') return h.toDataURL();
                if (h && typeof URL !== 'undefined' && h instanceof Blob) {
                    // One object URL per Blob (WeakMap): minting a fresh URL on
                    // every style application leaks and reassigns `src`.
                    const registry = (window.__birchBlobUrls = window.__birchBlobUrls || new WeakMap());
                    let url = registry.get(h);
                    if (!url) { url = URL.createObjectURL(h); registry.set(h, url); }
                    return url;
                }
            } catch (e) {}
            return '';
        })()
        """,
    )
    return url.takeIf { it.isNotBlank() }
}
