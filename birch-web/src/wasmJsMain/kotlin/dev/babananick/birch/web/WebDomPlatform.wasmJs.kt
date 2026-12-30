@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.web

import kotlinx.browser.document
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

private fun isElementConnectedJs(el: HTMLElement): Boolean = js("Boolean(el && el.isConnected)")

private fun showModalDialogJs(el: HTMLElement): Boolean = js(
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

private fun showNonModalDialogJs(el: HTMLElement): Boolean = js(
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

private fun closeDialogJs(el: HTMLElement): Unit = js(
    """(() => {
        if (!el) return;
        try {
            if (typeof el.close === 'function' && el.open) el.close();
        } catch (e) {}
        el.removeAttribute('open');
    })()"""
)

private fun isDialogOpenJs(el: HTMLElement): Boolean = js("Boolean(el && (el.open || el.hasAttribute('open')))")

private fun showPopoverTopLayerJs(el: HTMLElement): Boolean = js(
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

private fun hidePopoverTopLayerJs(el: HTMLElement): Unit = js(
    """(() => {
        if (!el) return;
        try {
            if (typeof el.hidePopover === 'function' && el.matches(':popover-open')) el.hidePopover();
        } catch (e) {}
        el.removeAttribute('data-birch-open');
    })()"""
)

private fun isEscapeKeyJs(e: Event): Boolean = js("Boolean(e && (e.key === 'Escape' || e.keyCode === 27))")

private fun eventTargetJs(e: Event): Node? = js("(e && e.target) ? e.target : null")

private fun eventPathContainsJs(e: Event, container: HTMLElement): Boolean = js(
    """(() => {
        if (!e || !container) return false;
        if (typeof e.composedPath === 'function') {
            const path = e.composedPath();
            for (let i = 0; i < path.length; i++) {
                if (path[i] === container) return true;
            }
            return false;
        }
        return Boolean(e.target && container.contains && container.contains(e.target));
    })()"""
)

internal actual fun isElementConnected(el: HTMLElement): Boolean = isElementConnectedJs(el)
internal actual fun showModalDialog(el: HTMLElement): Boolean = showModalDialogJs(el)
internal actual fun showNonModalDialog(el: HTMLElement): Boolean = showNonModalDialogJs(el)
internal actual fun closeDialog(el: HTMLElement) = closeDialogJs(el)
internal actual fun isDialogOpen(el: HTMLElement): Boolean = isDialogOpenJs(el)
internal actual fun showPopoverTopLayer(el: HTMLElement): Boolean = showPopoverTopLayerJs(el)
internal actual fun hidePopoverTopLayer(el: HTMLElement) = hidePopoverTopLayerJs(el)
internal actual fun isEscapeKeyEvent(event: Event): Boolean = isEscapeKeyJs(event)
internal actual fun eventTargetNode(event: Event): Node? = eventTargetJs(event)
internal actual fun eventPathContains(event: Event, container: HTMLElement): Boolean =
    eventPathContainsJs(event, container)

private fun computedPadLeftJs(el: HTMLElement): Double = js(
    "((typeof window !== 'undefined' && typeof window.getComputedStyle === 'function' && el) ? (parseFloat(window.getComputedStyle(el).paddingLeft) || 0) : 0)"
)
private fun computedPadTopJs(el: HTMLElement): Double = js(
    "((typeof window !== 'undefined' && typeof window.getComputedStyle === 'function' && el) ? (parseFloat(window.getComputedStyle(el).paddingTop) || 0) : 0)"
)
private fun computedPadRightJs(el: HTMLElement): Double = js(
    "((typeof window !== 'undefined' && typeof window.getComputedStyle === 'function' && el) ? (parseFloat(window.getComputedStyle(el).paddingRight) || 0) : 0)"
)
private fun computedPadBottomJs(el: HTMLElement): Double = js(
    "((typeof window !== 'undefined' && typeof window.getComputedStyle === 'function' && el) ? (parseFloat(window.getComputedStyle(el).paddingBottom) || 0) : 0)"
)

internal actual fun getComputedPadding(el: HTMLElement): ComputedPadding = ComputedPadding(
    left = computedPadLeftJs(el).toFloat(),
    top = computedPadTopJs(el).toFloat(),
    right = computedPadRightJs(el).toFloat(),
    bottom = computedPadBottomJs(el).toFloat(),
)

private fun scheduleMicrotaskJs(cb: () -> Unit): Unit = js(
    """(() => {
        if (typeof queueMicrotask === 'function') {
            queueMicrotask(cb);
        } else if (typeof Promise !== 'undefined') {
            Promise.resolve().then(cb);
        } else {
            setTimeout(cb, 0);
        }
    })()"""
)

internal actual fun scheduleMicrotask(block: () -> Unit) = scheduleMicrotaskJs(block)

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

internal actual fun observeElementResize(el: HTMLElement, onResize: () -> Unit): () -> Unit {
    val ro = createResizeObserverJs(el, onResize)
    return { disconnectResizeObserverJs(ro) }
}

internal actual fun textInputType(event: Event): String = js("event.inputType || ''")
