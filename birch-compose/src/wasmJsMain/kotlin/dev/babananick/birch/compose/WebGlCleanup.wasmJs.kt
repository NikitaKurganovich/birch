@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.compose

import org.w3c.dom.HTMLElement

private fun loseWebGlContextsInTree(root: HTMLElement): Unit = js(
    """{
        const visit = (node) => {
            if (!node) return;
            if (node.tagName === 'CANVAS' && typeof node.getContext === 'function') {
                const gl = node.getContext('webgl2') || node.getContext('webgl') || node.getContext('experimental-webgl');
                const ext = gl && gl.getExtension('WEBGL_lose_context');
                if (ext) ext.loseContext();
            }
            if (node.shadowRoot) visit(node.shadowRoot);
            const children = node.children;
            if (children) {
                for (let i = 0; i < children.length; i++) {
                    visit(children[i]);
                }
            }
        };
        visit(root);
    }"""
)

internal actual fun releaseWebGlContexts(container: HTMLElement) {
    loseWebGlContextsInTree(container)
}
