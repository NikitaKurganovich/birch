@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.ComposeUIView
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.GrowElement
import dev.babananick.birch.core.ui.SizeElement
import dev.babananick.birch.core.ui.elements
import dev.babananick.birch.ios.BirchHostContainerView
import dev.babananick.birch.ios.UIKitHostDelegate
import dev.babananick.birch.ios.UIKitHostSpec
import dev.babananick.birch.ios.createUIKitEmbeddedRoot
import platform.UIKit.UIColor

@Composable
@UiComposable
internal actual fun BirchNativeView(
    modifier: ComposeModifier,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    slots: Map<String, @Composable @UiComposable () -> Unit>,
    content: @Composable @BirchComposable () -> Unit,
) {
    val parentContext = rememberCompositionContext()
    val embedded = remember { createUIKitEmbeddedRoot() }
    val linked = remember(parentContext, embedded) {
        LinkedBirchComposition(
            factory = embedded.factory,
            parentContext = parentContext,
            initialContent = content,
            initialDeviceTheme = deviceTheme,
            initialThemeOverride = theme,
        )
    }
    val slotStates = remember(embedded) {
        mutableMapOf<String, MutableState<(@Composable @UiComposable () -> Unit)?>>()
    }

    SideEffect {
        linked.update(content, theme, deviceTheme)
        val removedKeys = slotStates.keys - slots.keys
        for (removed in removedKeys) {
            slotStates.remove(removed)?.value = null
            embedded.setSlotView(removed, null)
        }
        for ((name, slotContent) in slots) {
            val state = slotStates.getOrPut(name) { mutableStateOf(slotContent) }
            state.value = slotContent
        }
    }

    DisposableEffect(embedded, slots.keys.toSet()) {
        for (name in slots.keys) {
            val state = slotStates.getOrPut(name) { mutableStateOf(slots[name]) }
            val slotView = ComposeUIView(configure = { opaque = false }) {
                state.value?.invoke()
            }
            slotView.backgroundColor = UIColor.clearColor
            slotView.opaque = false
            embedded.setSlotView(name, slotView)
        }
        onDispose {
            for (name in slots.keys) {
                embedded.setSlotView(name, null)
            }
        }
    }

    DisposableEffect(linked) {
        linked.ensureStarted()
        onDispose {
            linked.dispose()
        }
    }

    UIKitView(
        factory = { embedded.view },
        modifier = modifier,
        onRelease = {
            linked.dispose()
        },
        properties = UIKitInteropProperties(
            interactionMode = UIKitInteropInteractionMode.NonCooperative,
        ),
    )
}

internal actual fun createNativeComposeHostSpec(
    bridgedLocals: Array<ProvidedValue<*>>,
    content: @Composable @UiComposable () -> Unit,
): Any = ComposeIosHostSpec(bridgedLocals = bridgedLocals, content = content)

private class ComposeIosHostSpec(
    val bridgedLocals: Array<ProvidedValue<*>>,
    val content: @Composable @UiComposable () -> Unit,
) : UIKitHostSpec {
    override fun createDelegate(): UIKitHostDelegate = ComposeIosHostDelegate()
}

private class ComposeIosHostDelegate : UIKitHostDelegate {
    private val contentState = mutableStateOf<(@Composable @UiComposable () -> Unit)?>(null)
    private val localsState = mutableStateOf<Array<ProvidedValue<*>>>(emptyArray())
    private val wrapWidthState = mutableStateOf(false)
    private val wrapHeightState = mutableStateOf(false)
    private var mounted = false

    override fun mount(container: BirchHostContainerView, node: BirchHostNode) {
        mounted = true
        syncFromNode(node)
        val composeView = ComposeUIView(
            configure = {
                opaque = false
            },
        ) {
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

                            container.updateMeasuredSize(
                                widthPt = if (wrapW && measuredW > 0) measuredW.toDouble() / density else -1.0,
                                heightPt = if (wrapH && measuredH > 0) measuredH.toDouble() / density else -1.0,
                            )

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
        composeView.backgroundColor = UIColor.clearColor
        composeView.opaque = false
        container.attachView(composeView)
    }

    override fun update(container: BirchHostContainerView, node: BirchHostNode) {
        if (!mounted) return
        syncFromNode(node)
    }

    override fun unmount(container: BirchHostContainerView, node: BirchHostNode) {
        if (!mounted) return
        mounted = false
        contentState.value = null
        localsState.value = emptyArray()
        container.detachHosted()
    }

    private fun syncFromNode(node: BirchHostNode) {
        val spec = node.spec as? ComposeIosHostSpec ?: return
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
        wrapWidthState.value = !hasWidth && !hasGrow
        wrapHeightState.value = !hasHeight && !hasGrow
    }
}
