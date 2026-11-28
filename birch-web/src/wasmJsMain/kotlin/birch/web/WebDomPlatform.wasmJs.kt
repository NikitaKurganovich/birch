@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package birch.web

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node

private fun ensureShadowRootAndCss(
    container: HTMLElement,
    applyCss: Boolean,
    cssText: String,
): Node = js(
    """(() => {
        const shadow = container.shadowRoot || container.attachShadow({ mode: 'open' });
        if (applyCss) {
            let attached = false;
            if ('adoptedStyleSheets' in shadow && typeof CSSStyleSheet !== 'undefined') {
                try {
                    const cache = (globalThis.__birchShadowSheets = globalThis.__birchShadowSheets || new Map());
                    let sheet = cache.get(cssText);
                    if (!sheet) {
                        sheet = new CSSStyleSheet();
                        sheet.replaceSync(cssText);
                        cache.set(cssText, sheet);
                    }
                    const cur = shadow.adoptedStyleSheets || [];
                    let exists = false;
                    for (let i = 0; i < cur.length; i++) {
                        if (cur[i] === sheet) { exists = true; break; }
                    }
                    if (!exists) {
                        shadow.adoptedStyleSheets = [...cur, sheet];
                    }
                    attached = true;
                } catch (e) {}
            }
            if (!attached && !shadow.querySelector('style[data-birch-base="true"]')) {
                const styleEl = document.createElement('style');
                styleEl.setAttribute('data-birch-base', 'true');
                styleEl.textContent = cssText;
                shadow.appendChild(styleEl);
            }
        }
        return shadow;
    })()"""
)

internal actual fun attachShadowRootHost(
    container: HTMLElement,
    cssText: String?,
    sizingClass: String,
): HTMLElement {
    val shadow = ensureShadowRootAndCss(container, cssText != null, cssText ?: "")
    val host = document.createElement("div") as HTMLElement
    host.classList.add("birch-root", "birch-embedded", sizingClass)
    shadow.appendChild(host)
    return host
}

private fun supportsNativeSwitchJs(): Boolean = js(
    """(typeof HTMLInputElement !== 'undefined' && ('switch' in HTMLInputElement.prototype))"""
)

internal actual fun supportsNativeHtmlSwitch(): Boolean = supportsNativeSwitchJs()
