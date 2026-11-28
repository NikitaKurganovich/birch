package birch.web

import kotlinx.browser.document
import org.w3c.dom.HTMLElement

private val shadowSheetCache = mutableMapOf<String, dynamic>()

private val ensureShadowRootFn: (dynamic) -> dynamic = js(
    """function(container) {
        return container.shadowRoot || container.attachShadow({ mode: 'open' });
    }"""
)

private val createConstructableSheetFn: (String) -> dynamic = js(
    """function(cssText) {
        if (typeof CSSStyleSheet === 'undefined') return null;
        try {
            var sheet = new CSSStyleSheet();
            if (typeof sheet.replaceSync === 'function') {
                sheet.replaceSync(cssText);
                return sheet;
            }
        } catch (e) {}
        return null;
    }"""
)

private val adoptStyleSheetFn: (dynamic, dynamic) -> Boolean = js(
    """function(shadow, sheet) {
        if (!shadow || !sheet || !('adoptedStyleSheets' in shadow)) return false;
        var cur = shadow.adoptedStyleSheets || [];
        for (var i = 0; i < cur.length; i++) {
            if (cur[i] === sheet) return true;
        }
        shadow.adoptedStyleSheets = Array.prototype.slice.call(cur).concat([sheet]);
        return true;
    }"""
)

private val hasShadowBaseStyleFn: (dynamic) -> Boolean = js(
    """function(shadow) {
        return !!(shadow && shadow.querySelector && shadow.querySelector('style[data-birch-base="true"]'));
    }"""
)

internal actual fun attachShadowRootHost(
    container: HTMLElement,
    cssText: String?,
    sizingClass: String,
): HTMLElement {
    val shadow = ensureShadowRootFn(container.asDynamic())
    if (cssText != null) {
        val cached = shadowSheetCache.getOrPut(cssText) {
            createConstructableSheetFn(cssText)
        }
        if (cached == null || !adoptStyleSheetFn(shadow, cached)) {
            if (!hasShadowBaseStyleFn(shadow)) {
                val styleEl = document.createElement("style") as HTMLElement
                styleEl.setAttribute("data-birch-base", "true")
                styleEl.textContent = cssText
                shadow.appendChild(styleEl)
            }
        }
    }
    val host = document.createElement("div") as HTMLElement
    host.classList.add("birch-root", "birch-embedded", sizingClass)
    shadow.appendChild(host)
    return host
}

private val supportsNativeSwitchFn: () -> Boolean = js(
    """function() {
        return typeof HTMLInputElement !== 'undefined' && ('switch' in HTMLInputElement.prototype);
    }"""
)

internal actual fun supportsNativeHtmlSwitch(): Boolean = supportsNativeSwitchFn()
