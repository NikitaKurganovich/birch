package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.BirchComposable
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
