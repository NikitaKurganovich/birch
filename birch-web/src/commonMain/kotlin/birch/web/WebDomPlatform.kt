package birch.web

import org.w3c.dom.HTMLElement

/**
 * Attaches an open `ShadowRoot` onto [container] (reusing any existing one),
 * installs [cssText] via a cached `CSSStyleSheet` in `adoptedStyleSheets`
 * (falling back to a `<style>` element if unavailable), appends a
 * `<div class="birch-root birch-embedded ...">` node, and returns it.
 */
internal expect fun attachShadowRootHost(
    container: HTMLElement,
    cssText: String?,
    sizingClass: String,
): HTMLElement

/**
 * Returns `true` when the browser natively implements `<input type="checkbox" switch>`
 * (e.g. Safari 17.4+ / WebKit).
 */
internal expect fun supportsNativeHtmlSwitch(): Boolean
