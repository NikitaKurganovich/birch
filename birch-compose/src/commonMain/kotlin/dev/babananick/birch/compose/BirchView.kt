@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.devtools.BirchDevTools
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp

internal val LocalNativeSlots: ProvidableCompositionLocal<Map<String, @Composable @UiComposable () -> Unit>> =
    staticCompositionLocalOf { emptyMap() }

/**
 * Selects how [BirchView] renders Birch widgets inside a Compose Multiplatform tree.
 */
public enum class BirchRenderMode {
    /**
     * Emits Birch widgets directly into the enclosing CMP `UiApplier` via
     * [LocalBirchDirectRenderer] (zero node mirroring, intrinsic wrap-content
     * sizing, `LazyColumn`-safe, zero WebGL/Metal surface duplication).
     */
    ComposeDirect,

    /**
     * Renders Birch using the platform's native renderer (`UIKitView` on iOS,
     * `HtmlElementView` on Web) driven by a linked `Composition` sharing CMP's
     * `Recomposer`. Falls back to [ComposeDirect] on Android and Desktop JVM.
     */
    NativeIfAvailable,
}

/**
 * Embeds a Birch UI subtree inside a Compose Multiplatform composition.
 */
@Composable
@UiComposable
public fun BirchView(
    modifier: ComposeModifier = ComposeModifier,
    renderMode: BirchRenderMode = BirchRenderMode.ComposeDirect,
    theme: BirchTheme? = null,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
    content: @Composable @BirchComposable () -> Unit,
) {
    val deviceTheme = if (isSystemInDarkTheme()) DeviceTheme.Dark else DeviceTheme.Light
    val currentLocale = LocalDeviceLocale.current
    val resolvedLocale = if (currentLocale == DeviceLocale.Default) {
        rememberHostDeviceLocale()
    } else {
        currentLocale
    }
    CompositionLocalProvider(LocalDeviceLocale provides resolvedLocale) {
        when (renderMode) {
            BirchRenderMode.ComposeDirect -> BirchDirectContent(
                modifier = modifier,
                theme = theme,
                deviceTheme = deviceTheme,
                slots = slots,
                content = content,
            )
            BirchRenderMode.NativeIfAvailable -> BirchNativeView(
                modifier = modifier,
                theme = theme,
                deviceTheme = deviceTheme,
                slots = slots,
                content = content,
            )
        }
    }
}

@Composable
@UiComposable
internal fun BirchDirectContent(
    modifier: ComposeModifier,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
    content: @Composable @BirchComposable () -> Unit,
) {
    DisposableEffect(Unit) {
        val observer = BirchDevTools.installObserver()
        onDispose {
            observer.dispose()
        }
    }

    val resolvedTheme = theme ?: LocalBirchTheme.current
    BirchLinearLayout(
        isVertical = true,
        arrangement = Arrangement.spacedBy(Dp.Zero),
        alignment = Alignment.Fill,
        modifier = modifier,
    ) {
        CompositionLocalProvider(
            LocalBirchDirectRenderer provides ComposeDirectRenderer,
            LocalBirchRoot provides null,
            LocalDeviceTheme provides deviceTheme,
            LocalBirchTheme provides resolvedTheme,
            LocalNativeSlots provides slots,
        ) {
            content()
        }
    }
}

@Composable
@UiComposable
internal expect fun BirchNativeView(
    modifier: ComposeModifier,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    slots: Map<String, @Composable @UiComposable () -> Unit>,
    content: @Composable @BirchComposable () -> Unit,
)
