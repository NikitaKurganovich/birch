package dev.babananick.birch.web

import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event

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

internal expect fun isElementConnected(el: HTMLElement): Boolean

internal expect fun showModalDialog(el: HTMLElement): Boolean

internal expect fun showNonModalDialog(el: HTMLElement): Boolean

internal expect fun closeDialog(el: HTMLElement)

internal expect fun isDialogOpen(el: HTMLElement): Boolean

internal expect fun showPopoverTopLayer(el: HTMLElement): Boolean

internal expect fun hidePopoverTopLayer(el: HTMLElement)

internal expect fun isEscapeKeyEvent(event: Event): Boolean

internal expect fun eventTargetNode(event: Event): Node?

internal expect fun eventPathContains(event: Event, container: HTMLElement): Boolean

internal class ComputedPadding(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

internal expect fun getComputedPadding(el: HTMLElement): ComputedPadding

internal expect fun scheduleMicrotask(block: () -> Unit)

internal expect fun observeElementResize(el: HTMLElement, onResize: () -> Unit): () -> Unit

internal expect fun textInputType(event: Event): String
