package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.widgets.Host

/**
 * Embeds a Compose Multiplatform UI subtree inside a Birch composition.
 *
 * Inside [BirchView] with [BirchRenderMode.ComposeDirect], emits directly into the
 * enclosing CMP `UiApplier` with zero extra surface allocation. On native hosts
 * (`startBirchWeb`, `BirchKit`), mounts a CMP root inside a [dev.babananick.birch.core.BirchHostNode]
 * and bridges individual Birch `CompositionLocal`s without clobbering CMP's own
 * platform locals (`LocalDensity`, `LocalLifecycleOwner`, etc.).
 */
@Composable
@BirchComposable
public fun ComposeView(
    modifier: BirchModifier = BirchModifier,
    style: StyleSpec? = null,
    locals: Array<ProvidedValue<*>> = emptyArray(),
    content: @Composable @UiComposable () -> Unit,
) {
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        Host(
            spec = ComposeHostPayload(locals = locals, content = content),
            modifier = modifier,
            style = style,
        )
        return
    }

    val bridgedLocals = arrayOf<ProvidedValue<*>>(
        LocalBirchTheme provides LocalBirchTheme.current,
        LocalDeviceTheme provides LocalDeviceTheme.current,
        LocalDeviceLocale provides LocalDeviceLocale.current,
        LocalBirchRoot provides LocalBirchRoot.current,
        LocalWidgetFactory provides LocalWidgetFactory.current,
        *locals,
    )
    Host(
        spec = createNativeComposeHostSpec(bridgedLocals, content),
        modifier = modifier,
        style = style,
    )
}

internal expect fun createNativeComposeHostSpec(
    bridgedLocals: Array<ProvidedValue<*>>,
    content: @Composable @UiComposable () -> Unit,
): Any

/**
 * Shared reactive bridge for native `ComposeView` host delegates (Web and iOS),
 * handling bridged locals and wrap-content measurement feedback.
 */
internal class ComposeHostBridgeState {
    private val contentState = mutableStateOf<(@Composable @UiComposable () -> Unit)?>(null)
    private val localsState = mutableStateOf<Array<ProvidedValue<*>>>(emptyArray())
    private val wrapWidthState = mutableStateOf(false)
    private val wrapHeightState = mutableStateOf(false)

    val wrapWidth: Boolean get() = wrapWidthState.value
    val wrapHeight: Boolean get() = wrapHeightState.value

    fun sync(
        content: @Composable @UiComposable () -> Unit,
        locals: Array<ProvidedValue<*>>,
        node: BirchHostNode,
    ) {
        contentState.value = content
        localsState.value = locals
        val resolved = node.resolvedModifier
        wrapWidthState.value = !resolved.hasExplicitWidth && resolved.growWeight <= 0f
        wrapHeightState.value = !resolved.hasExplicitHeight && resolved.growWeight <= 0f
    }

    fun clear() {
        contentState.value = null
        localsState.value = emptyArray()
    }

    @Composable
    @UiComposable
    fun Render(
        onMeasured: (measuredW: Int, measuredH: Int, density: Float, wrapW: Boolean, wrapH: Boolean) -> Unit,
    ) {
        val activeContent = contentState.value ?: return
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

                    onMeasured(measuredW, measuredH, density, wrapW, wrapH)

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
