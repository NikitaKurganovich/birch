@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.interop.BackHandlerRegistry
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.interop.BirchScreenScopeImpl

/**
 * Renders a [BirchScreen] inside a Compose Multiplatform UI hierarchy (`Compose -> Birch -> Compose`).
 *
 * Prop updates flow reactively through Compose recomposition while preserving internal
 * `remember` state inside [screen]. Native Compose UI slots supplied in [slots] are
 * rendered inline whenever [screen] invokes `NativeSlot(name)`.
 */
@Composable
@UiComposable
public fun <Props : Any, Events : Any> BirchScreenView(
    screen: BirchScreen<Props, Events>,
    props: Props,
    events: Events,
    modifier: ComposeModifier = ComposeModifier,
    theme: BirchTheme? = null,
    deviceTheme: DeviceTheme? = null,
    renderMode: BirchRenderMode = BirchRenderMode.ComposeDirect,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
    onBackDispatcherReady: ((() -> Boolean) -> Unit)? = null,
    backRegistry: BackHandlerRegistry? = null,
) {
    val ownedRegistry = remember { BackHandlerRegistry() }
    val registry = backRegistry ?: ownedRegistry
    val ownsRegistry = backRegistry == null
    val scope = remember(registry) { BirchScreenScopeImpl(registry) }
    SideEffect {
        onBackDispatcherReady?.invoke(registry::dispatch)
    }
    DisposableEffect(registry, ownsRegistry) {
        onDispose {
            if (ownsRegistry) registry.clear()
        }
    }

    key(screen) {
        BirchView(
            modifier = modifier,
            renderMode = renderMode,
            theme = theme,
            slots = slots,
        ) {
            val effectiveDeviceTheme = deviceTheme ?: LocalDeviceTheme.current
            CompositionLocalProvider(LocalDeviceTheme provides effectiveDeviceTheme) {
                screen.content(scope, props, events)
            }
        }
    }
}
