@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event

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

/**
 * Attaches an open `ShadowRoot` onto [container] (reusing any existing one),
 * installs [cssText] via a cached `CSSStyleSheet` in `adoptedStyleSheets`
 * (falling back to a `<style>` element if unavailable), appends a
 * `<div class="birch-root birch-embedded ...">` node, and returns it.
 */
internal fun attachShadowRootHost(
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

/**
 * Returns `true` when the browser natively implements `<input type="checkbox" switch>`
 * (e.g. Safari 17.4+ / WebKit).
 */
internal fun supportsNativeHtmlSwitch(): Boolean = js(
    """(typeof HTMLInputElement !== 'undefined' && ('switch' in HTMLInputElement.prototype))"""
)

internal fun isElementConnected(el: HTMLElement): Boolean = js("Boolean(el && el.isConnected)")

internal fun showModalDialog(el: HTMLElement): Boolean = js(
    """(() => {
        if (!el || !el.isConnected || typeof el.showModal !== 'function') return false;
        try {
            if (!el.open) el.showModal();
            return true;
        } catch (e) {
            return false;
        }
    })()"""
)

internal fun showNonModalDialog(el: HTMLElement): Boolean = js(
    """(() => {
        if (!el || !el.isConnected || typeof el.show !== 'function') return false;
        try {
            if (!el.open) el.show();
            return true;
        } catch (e) {
            return false;
        }
    })()"""
)

internal fun closeDialog(el: HTMLElement): Unit = js(
    """(() => {
        if (!el) return;
        try {
            if (typeof el.close === 'function' && el.open) el.close();
        } catch (e) {}
        el.removeAttribute('open');
    })()"""
)

internal fun isDialogOpen(el: HTMLElement): Boolean = js("Boolean(el && (el.open || el.hasAttribute('open')))")

internal fun showPopoverTopLayer(el: HTMLElement): Boolean = js(
    """(() => {
        if (!el || !el.isConnected || typeof el.showPopover !== 'function') return false;
        try {
            if (!el.matches(':popover-open')) el.showPopover();
            return true;
        } catch (e) {
            return false;
        }
    })()"""
)

internal fun hidePopoverTopLayer(el: HTMLElement): Unit = js(
    """(() => {
        if (!el) return;
        try {
            if (typeof el.hidePopover === 'function' && el.matches(':popover-open')) el.hidePopover();
        } catch (e) {}
        el.removeAttribute('data-birch-open');
    })()"""
)

internal fun isEscapeKeyEvent(event: Event): Boolean = js("Boolean(event && (event.key === 'Escape' || event.keyCode === 27))")

internal fun eventTargetNode(event: Event): Node? = js("(event && event.target) ? event.target : null")

internal fun eventPathContains(event: Event, container: HTMLElement): Boolean = js(
    """(() => {
        if (!event || !container) return false;
        if (typeof event.composedPath === 'function') {
            const path = event.composedPath();
            for (let i = 0; i < path.length; i++) {
                if (path[i] === container) return true;
            }
            return false;
        }
        return Boolean(event.target && container.contains && container.contains(event.target));
    })()"""
)

internal class ComputedPadding(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

private fun hasComputedStyle(): Boolean =
    js("(typeof window !== 'undefined' && typeof window.getComputedStyle === 'function')")

private fun parseCssPx(raw: String): Float {
    if (raw.isEmpty()) return 0f
    val cleaned = if (raw.endsWith("px")) raw.substring(0, raw.length - 2) else raw
    return cleaned.trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
}

internal fun getComputedPadding(el: HTMLElement): ComputedPadding {
    if (!hasComputedStyle()) return ComputedPadding(0f, 0f, 0f, 0f)
    val cs = window.getComputedStyle(el)
    return ComputedPadding(
        left = parseCssPx(cs.paddingLeft),
        top = parseCssPx(cs.paddingTop),
        right = parseCssPx(cs.paddingRight),
        bottom = parseCssPx(cs.paddingBottom),
    )
}

internal fun scheduleMicrotask(block: () -> Unit): Unit = js(
    """(() => {
        if (typeof queueMicrotask === 'function') {
            queueMicrotask(block);
        } else if (typeof Promise !== 'undefined') {
            Promise.resolve().then(block);
        } else {
            setTimeout(block, 0);
        }
    })()"""
)

private fun createResizeObserverJs(el: HTMLElement, cb: () -> Unit): JsAny? = js(
    """(() => {
        if (typeof ResizeObserver !== 'undefined' && el) {
            const ro = new ResizeObserver(() => cb());
            ro.observe(el);
            return ro;
        }
        return null;
    })()"""
)

private fun disconnectResizeObserverJs(ro: JsAny?): Unit = js(
    """(() => { if (ro && typeof ro.disconnect === 'function') ro.disconnect(); })()"""
)

internal fun observeElementResize(el: HTMLElement, onResize: () -> Unit): () -> Unit {
    val ro = createResizeObserverJs(el, onResize)
    return { disconnectResizeObserverJs(ro) }
}
