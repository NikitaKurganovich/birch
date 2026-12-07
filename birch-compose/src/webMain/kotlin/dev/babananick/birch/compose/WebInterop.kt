package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.HtmlElementView
import androidx.compose.ui.window.ComposeViewport
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.GrowElement
import dev.babananick.birch.core.ui.SizeElement
import dev.babananick.birch.core.ui.elements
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
    val parentContext = rememberCompositionContext()
    val hostDiv = remember { document.createElement("div") as HTMLElement }
    val linked = remember(parentContext, hostDiv) {
        LinkedBirchComposition(
            factory = createEmbeddedDomWidgetFactory(hostDiv),
            parentContext = parentContext,
            wrapContent = { inner ->
                ThemeCssSync(targetElement = hostDiv) {
                    inner()
                }
            },
            initialContent = content,
            initialDeviceTheme = deviceTheme,
            initialThemeOverride = theme,
        )
    }

    SideEffect {
        linked.update(content, theme, deviceTheme)
    }

    DisposableEffect(linked) {
        linked.ensureStarted()
        onDispose {
            linked.dispose()
        }
    }

    HtmlElementView(
        factory = { hostDiv },
        modifier = modifier,
        onRelease = {
            linked.dispose()
        },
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

internal expect fun releaseWebGlContexts(container: HTMLElement)

private class ComposeWebHostDelegate : DomHostDelegate {
    private val contentState = mutableStateOf<(@Composable @UiComposable () -> Unit)?>(null)
    private val localsState = mutableStateOf<Array<ProvidedValue<*>>>(emptyArray())
    private val wrapWidthState = mutableStateOf(false)
    private val wrapHeightState = mutableStateOf(false)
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
            val activeContent = contentState.value
            if (activeContent != null) {
                val wrapW = wrapWidthState.value
                val wrapH = wrapHeightState.value
                val density = LocalDensity.current.density
                CompositionLocalProvider(*localsState.value) {
                    if (wrapW || wrapH) {
                        Layout(content = { activeContent() }) { measurables, constraints ->
                            val childConstraints = Constraints(
                                minWidth = if (wrapW) 0 else constraints.minWidth,
                                maxWidth = if (wrapW) Constraints.Infinity else constraints.maxWidth,
                                minHeight = if (wrapH) 0 else constraints.minHeight,
                                maxHeight = if (wrapH) Constraints.Infinity else constraints.maxHeight,
                            )
                            val placeables = measurables.map { it.measure(childConstraints) }
                            val measuredW = placeables.maxOfOrNull { it.width } ?: 0
                            val measuredH = placeables.maxOfOrNull { it.height } ?: 0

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

                            val layoutW = if (wrapW) measuredW.coerceIn(constraints.minWidth, constraints.maxWidth) else constraints.maxWidth
                            val layoutH = if (wrapH) measuredH.coerceIn(constraints.minHeight, constraints.maxHeight) else constraints.maxHeight
                            layout(layoutW, layoutH) {
                                for (p in placeables) {
                                    p.placeRelative(0, 0)
                                }
                            }
                        }
                    } else {
                        activeContent()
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
        contentState.value = null
        localsState.value = emptyArray()
        releaseWebGlContexts(container)
        while (container.firstChild != null) {
            container.removeChild(container.firstChild!!)
        }
        container.style.removeProperty("min-width")
        container.style.removeProperty("min-height")
    }

    private fun syncFromNode(container: HTMLElement, node: BirchHostNode) {
        val spec = node.spec as? ComposeWebHostSpec ?: return
        contentState.value = spec.content
        localsState.value = spec.bridgedLocals

        var hasWidth = false
        var hasHeight = false
        var hasGrow = false
        for (el in node.modifier.elements()) {
            when (el) {
                is SizeElement -> {
                    if (el.width.isSpecified) hasWidth = true
                    if (el.height.isSpecified) hasHeight = true
                }
                is GrowElement -> hasGrow = true
                else -> Unit
            }
        }

        val wrapW = !hasWidth && !hasGrow
        val wrapH = !hasHeight && !hasGrow
        wrapWidthState.value = wrapW
        wrapHeightState.value = wrapH

        if (wrapW) {
            container.style.setProperty("min-width", "1px")
        } else {
            container.style.removeProperty("min-width")
        }
        if (wrapH) {
            container.style.setProperty("min-height", "1px")
        } else {
            container.style.removeProperty("min-height")
        }
    }
}
