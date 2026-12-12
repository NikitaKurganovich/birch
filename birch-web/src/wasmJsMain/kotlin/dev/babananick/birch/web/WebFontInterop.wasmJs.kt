@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

private fun registerCssFontFaceJs(familyName: JsString, url: JsString): Unit = js(
    """(() => {
        try {
            const registry = (globalThis.__birchFontFaces = globalThis.__birchFontFaces || new Map());
            const name = familyName.toString();
            const sourceUrl = url.toString();
            const previous = registry.get(name);
            if (previous && previous.url === sourceUrl) return;
            if (previous) {
                registry.delete(name);
                try { if (document.fonts && previous.face) document.fonts.delete(previous.face); } catch (e) {}
            }
            if (typeof FontFace === 'undefined' || !document.fonts) return;
            const face = new FontFace(name, 'url(' + JSON.stringify(sourceUrl) + ')');
            registry.set(name, { url: sourceUrl, face: face });
            document.fonts.add(face);
            Promise.resolve(face.load()).catch(() => {
                const current = registry.get(name);
                if (current && current.face === face) {
                    registry.delete(name);
                    try { document.fonts.delete(face); } catch (e) {}
                }
            });
        } catch (e) {}
    })()""",
)

private fun platformFontFamilyJs(handle: JsAny?): String = js(
    """(() => {
        try {
            const h = handle;
            if (h && typeof h.family === 'string' && h.family) return '"' + h.family.replace(/"/g, '') + '"';
            if (h && h.family) return '"' + String(h.family).replace(/"/g, '') + '"';
        } catch (e) {}
        return '';
    })()""",
)

private fun platformImageUrlJs(handle: JsAny?): String = js(
    """(() => {
        try {
            const h = handle;
            if (typeof h === 'string') return h;
            if (h && typeof h.src === 'string' && h.src) return h.src;
            if (h && typeof h.toDataURL === 'function') return h.toDataURL();
            if (h && typeof URL !== 'undefined' && h instanceof Blob) {
                // One object URL per Blob (WeakMap): minting a fresh URL on
                // every style application leaks and reassigns `src`.
                const registry = (globalThis.__birchBlobUrls = globalThis.__birchBlobUrls || new WeakMap());
                let url = registry.get(h);
                if (!url) { url = URL.createObjectURL(h); registry.set(h, url); }
                return url;
            }
        } catch (e) {}
        return '';
    })()""",
)

internal actual fun registerCssFontFace(familyName: String, url: String) {
    registerCssFontFaceJs(familyName.toJsString(), url.toJsString())
}

internal actual fun platformFontFamilyCss(handle: Any): String? =
    platformFontFamilyJs(handle as? JsAny).takeIf { it.isNotBlank() }

internal actual fun platformImageSourceUrl(handle: Any): String? =
    platformImageUrlJs(handle as? JsAny).takeIf { it.isNotBlank() }
