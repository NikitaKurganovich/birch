@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.viewinterop.HtmlElementView
import androidx.compose.ui.window.ComposeViewport
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.web.DomHostDelegate
import dev.babananick.birch.web.DomHostSpec
import dev.babananick.birch.web.ThemeCssSync
import dev.babananick.birch.web.createEmbeddedDomWidgetFactory
import dev.babananick.birch.web.ensureBirchWebBaseStyles
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.math.abs

@OptIn(ExperimentalComposeUiApi::class)
@Composable
@UiComposable
internal actual fun BirchNativeView(
    modifier: ComposeModifier,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    slots: Map<String, @Composable @UiComposable () -> Unit>,
    content: @Composable @BirchComposable () -> Unit,
) {
    if (slots.isNotEmpty()) {
        // Avoid spawning a separate ComposeViewport (WebGL context) per native slot on Web.
        BirchDirectContent(
            modifier = modifier,
            theme = theme,
            deviceTheme = deviceTheme,
            slots = slots,
            content = content,
        )
        return
    }
    ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
    val hostDiv = remember { document.createElement("div") as HTMLElement }
    val linked = rememberLinkedBirchComposition(
        key = hostDiv,
        factory = { createEmbeddedDomWidgetFactory(hostDiv) },
        content = content,
        theme = theme,
        deviceTheme = deviceTheme,
        wrapContent = { inner -> ThemeCssSync(targetElement = hostDiv) { inner() } },
    )

    HtmlElementView(
        factory = { hostDiv },
        modifier = modifier,
        onRelease = { linked.dispose() },
    )
}

internal actual fun createNativeComposeHostSpec(
    bridgedLocals: Array<ProvidedValue<*>>,
    content: @Composable @UiComposable () -> Unit,
): Any = ComposeWebHostSpec(bridgedLocals = bridgedLocals, content = content)

private class ComposeWebHostSpec(
    val bridgedLocals: Array<ProvidedValue<*>>,
    val content: @Composable @UiComposable () -> Unit,
) : DomHostSpec {
    override fun createDelegate(): DomHostDelegate = ComposeWebHostDelegate()
}

private var activeWebViewports = 0
private var warnedWebViewportCap = false

internal fun releaseWebGlContexts(root: HTMLElement): Unit = js(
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

private class ComposeWebHostDelegate : DomHostDelegate {
    private val bridge = ComposeHostBridgeState()
    private var lastSyncedWidthPx = -1f
    private var lastSyncedHeightPx = -1f
    private var mounted = false

    @OptIn(ExperimentalComposeUiApi::class)
    override fun mount(container: HTMLElement, node: BirchHostNode) {
        mounted = true
        activeWebViewports++
        if (activeWebViewports > 4 && !warnedWebViewportCap) {
            warnedWebViewportCap = true
            println(
                "BirchDevTools warning: $activeWebViewports native ComposeViewport islands are mounted concurrently. " +
                    "Browsers cap active WebGL contexts (~8-16); consolidate islands or avoid ComposeView inside list rows.",
            )
        }
        syncFromNode(container, node)

        ComposeViewport(container) {
            bridge.Render { measuredW, measuredH, density, wrapW, wrapH ->
                if (wrapW && measuredW > 0) {
                    val cssW = measuredW / density
                    if (abs(cssW - lastSyncedWidthPx) >= 1f) {
                        lastSyncedWidthPx = cssW
                        container.style.setProperty("width", "${cssW}px")
                    }
                }
                if (wrapH && measuredH > 0) {
                    val cssH = measuredH / density
                    if (abs(cssH - lastSyncedHeightPx) >= 1f) {
                        lastSyncedHeightPx = cssH
                        container.style.setProperty("height", "${cssH}px")
                    }
                }
            }
        }
    }

    override fun update(container: HTMLElement, node: BirchHostNode) {
        if (!mounted) return
        syncFromNode(container, node)
    }

    override fun unmount(container: HTMLElement, node: BirchHostNode) {
        if (!mounted) return
        mounted = false
        activeWebViewports = (activeWebViewports - 1).coerceAtLeast(0)
        // CMP 1.11.1 ComposeViewport returns Unit and keeps ComposeWindow internal (upstream TODO
        // for window disposal), so clearing contentState + releasing WebGL contexts + clearing
        // container children is all that can be torn down through public API today.
        bridge.clear()
        releaseWebGlContexts(container)
        while (container.firstChild != null) {
            container.removeChild(container.firstChild!!)
        }
        container.style.removeProperty("min-width")
        container.style.removeProperty("min-height")
    }

    private fun syncFromNode(container: HTMLElement, node: BirchHostNode) {
        val spec = node.spec as? ComposeWebHostSpec ?: return
        bridge.sync(spec.content, spec.bridgedLocals, node)
        if (bridge.wrapWidth) {
            container.style.setProperty("min-width", "1px")
        } else {
            container.style.removeProperty("min-width")
        }
        if (bridge.wrapHeight) {
            container.style.setProperty("min-height", "1px")
        } else {
            container.style.removeProperty("min-height")
        }
    }
}
