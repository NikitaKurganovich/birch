package birch.web

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event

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

private val isElementConnectedFn: (dynamic) -> Boolean = js(
    """function(el) { return !!(el && el.isConnected); }"""
)

private val showModalDialogFn: (dynamic) -> Boolean = js(
    """function(el) {
        if (!el || !el.isConnected || typeof el.showModal !== 'function') return false;
        try {
            if (!el.open) el.showModal();
            return true;
        } catch (e) {
            return false;
        }
    }"""
)

private val showNonModalDialogFn: (dynamic) -> Boolean = js(
    """function(el) {
        if (!el || !el.isConnected || typeof el.show !== 'function') return false;
        try {
            if (!el.open) el.show();
            return true;
        } catch (e) {
            return false;
        }
    }"""
)

private val closeDialogFn: (dynamic) -> Unit = js(
    """function(el) {
        if (!el) return;
        try {
            if (typeof el.close === 'function' && el.open) el.close();
        } catch (e) {}
        el.removeAttribute('open');
    }"""
)

private val isDialogOpenFn: (dynamic) -> Boolean = js(
    """function(el) { return !!(el && (el.open || el.hasAttribute('open'))); }"""
)

private val showPopoverTopLayerFn: (dynamic) -> Boolean = js(
    """function(el) {
        if (!el || !el.isConnected || typeof el.showPopover !== 'function') return false;
        try {
            if (!el.matches(':popover-open')) el.showPopover();
            return true;
        } catch (e) {
            return false;
        }
    }"""
)

private val hidePopoverTopLayerFn: (dynamic) -> Unit = js(
    """function(el) {
        if (!el) return;
        try {
            if (typeof el.hidePopover === 'function' && el.matches(':popover-open')) el.hidePopover();
        } catch (e) {}
        el.removeAttribute('data-birch-open');
    }"""
)

private val isEscapeKeyFn: (dynamic) -> Boolean = js(
    """function(e) { return !!(e && (e.key === 'Escape' || e.keyCode === 27)); }"""
)

private val eventTargetFn: (dynamic) -> Node? = js(
    """function(e) { return (e && e.target) ? e.target : null; }"""
)

private val eventPathContainsFn: (dynamic, dynamic) -> Boolean = js(
    """function(e, container) {
        if (!e || !container) return false;
        if (typeof e.composedPath === 'function') {
            var path = e.composedPath();
            for (var i = 0; i < path.length; i++) {
                if (path[i] === container) return true;
            }
            return false;
        }
        return !!(e.target && container.contains && container.contains(e.target));
    }"""
)

internal actual fun isElementConnected(el: HTMLElement): Boolean = isElementConnectedFn(el.asDynamic())
internal actual fun showModalDialog(el: HTMLElement): Boolean = showModalDialogFn(el.asDynamic())
internal actual fun showNonModalDialog(el: HTMLElement): Boolean = showNonModalDialogFn(el.asDynamic())
internal actual fun closeDialog(el: HTMLElement) = closeDialogFn(el.asDynamic())
internal actual fun isDialogOpen(el: HTMLElement): Boolean = isDialogOpenFn(el.asDynamic())
internal actual fun showPopoverTopLayer(el: HTMLElement): Boolean = showPopoverTopLayerFn(el.asDynamic())
internal actual fun hidePopoverTopLayer(el: HTMLElement) = hidePopoverTopLayerFn(el.asDynamic())
internal actual fun isEscapeKeyEvent(event: Event): Boolean = isEscapeKeyFn(event.asDynamic())
internal actual fun eventTargetNode(event: Event): Node? = eventTargetFn(event.asDynamic())
internal actual fun eventPathContains(event: Event, container: HTMLElement): Boolean =
    eventPathContainsFn(event.asDynamic(), container.asDynamic())
