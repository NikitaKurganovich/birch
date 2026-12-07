package dev.babananick.birch.compose

import org.w3c.dom.HTMLElement

internal actual fun releaseWebGlContexts(container: HTMLElement) {
    fun loseCanvasContext(canvas: dynamic) {
        val gl = canvas.getContext("webgl2") ?: canvas.getContext("webgl") ?: canvas.getContext("experimental-webgl")
        val ext = gl?.getExtension("WEBGL_lose_context")
        ext?.loseContext()
    }

    fun visit(node: dynamic) {
        if (node == null) return
        if (node.tagName == "CANVAS" && node.getContext != null) {
            loseCanvasContext(node)
        }
        val shadow = node.shadowRoot
        if (shadow != null) {
            visit(shadow)
        }
        val children = node.children
        if (children != null) {
            val len = children.length as Int
            for (i in 0 until len) {
                visit(children[i])
            }
        }
    }

    visit(container.asDynamic())
}
