@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.ComposeUIView
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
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
    val embedded = remember { createUIKitEmbeddedRoot() }
    val linked = rememberLinkedBirchComposition(
        key = embedded,
        factory = { embedded.factory },
        content = content,
        theme = theme,
        deviceTheme = deviceTheme,
    )
    val slotStates = remember(embedded) {
        mutableMapOf<String, MutableState<(@Composable @UiComposable () -> Unit)?>>()
    }

    SideEffect {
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

    UIKitView(
        factory = { embedded.view },
        modifier = modifier,
        onRelease = { linked.dispose() },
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
    private val bridge = ComposeHostBridgeState()
    private var mounted = false

    override fun mount(container: BirchHostContainerView, node: BirchHostNode) {
        mounted = true
        syncFromNode(node)
        val composeView = ComposeUIView(configure = { opaque = false }) {
            bridge.Render { measuredW, measuredH, density, wrapW, wrapH ->
                container.updateMeasuredSize(
                    widthPt = if (wrapW && measuredW > 0) measuredW.toDouble() / density else -1.0,
                    heightPt = if (wrapH && measuredH > 0) measuredH.toDouble() / density else -1.0,
                )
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
        bridge.clear()
        container.detachHosted()
    }

    private fun syncFromNode(node: BirchHostNode) {
        val spec = node.spec as? ComposeIosHostSpec ?: return
        bridge.sync(spec.content, spec.bridgedLocals, node)
    }
}
