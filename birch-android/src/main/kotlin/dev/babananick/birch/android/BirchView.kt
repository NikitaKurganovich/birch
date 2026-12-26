@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.platform.LocalContext
import dev.babananick.birch.compose.BirchRenderMode
import dev.babananick.birch.compose.BirchScreenView as ComposeBirchScreenView
import dev.babananick.birch.compose.BirchView as ComposeBirchView
import dev.babananick.birch.compose.rememberBirchThemeFromMaterial as composeRememberBirchThemeFromMaterial
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.ThemeBuilder
import dev.babananick.birch.interop.BackHandlerRegistry
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.resources.BirchResourceContext

/**
 * Compatibility facade over [dev.babananick.birch.compose.BirchView] using direct `UiApplier`
 * rendering (zero node mirroring).
 */
@Composable
@UiComposable
public fun BirchView(content: @Composable @BirchComposable () -> Unit) {
    rememberBirchResourceContext()
    ComposeBirchView(
        modifier = Modifier.fillMaxSize(),
        renderMode = BirchRenderMode.ComposeDirect,
        content = content,
    )
}

/**
 * Hosts a Birch UI subtree inside an Android Compose UI hierarchy with an
 * explicit [modifier], optional [theme] override, and native Compose [slots].
 */
@Composable
@UiComposable
public fun BirchView(
    modifier: Modifier = Modifier,
    theme: BirchTheme? = null,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
    content: @Composable @BirchComposable () -> Unit,
) {
    rememberBirchResourceContext()
    ComposeBirchView(
        modifier = modifier,
        renderMode = BirchRenderMode.ComposeDirect,
        theme = theme,
        slots = slots,
        content = content,
    )
}

/**
 * Derives a [BirchTheme] from the enclosing Android [MaterialTheme.colorScheme],
 * optionally customized via [customize].
 */
@Composable
public fun rememberBirchThemeFromMaterial(
    customize: (ThemeBuilder.() -> Unit)? = null,
): BirchTheme = composeRememberBirchThemeFromMaterial(customize)

/**
 * Hosts a [BirchScreen] inside Android Jetpack Compose, automatically bridging
 * in-screen `BackHandler` registrations to Android's system back dispatcher.
 */
@Composable
@UiComposable
public fun <Props : Any, Events : Any> BirchScreenView(
    screen: BirchScreen<Props, Events>,
    props: Props,
    events: Events,
    modifier: Modifier = Modifier,
    theme: BirchTheme? = null,
    deviceTheme: DeviceTheme? = null,
    slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
) {
    rememberBirchResourceContext()
    val backRegistry = remember { BackHandlerRegistry() }
    BackHandler(enabled = backRegistry.hasEnabledHandlers) {
        backRegistry.dispatch()
    }
    ComposeBirchScreenView(
        screen = screen,
        props = props,
        events = events,
        modifier = modifier,
        theme = theme,
        deviceTheme = deviceTheme,
        renderMode = BirchRenderMode.ComposeDirect,
        slots = slots,
        backRegistry = backRegistry,
    )
}

/**
 * Hosts the shared Birch UI in this activity. Wraps in [MaterialTheme] so the
 * Material-backed widgets (`Button`) resolve sensible fallback colors. Apply
 * `enableEdgeToEdge()` beforehand if the root should draw under system bars.
 */
public fun ComponentActivity.setBirchContent(content: @Composable @BirchComposable () -> Unit) {
    BirchResourceContext.initialize(this)
    setContent {
        val colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
        MaterialTheme(colorScheme = colorScheme) {
            BirchView(content)
        }
    }
}

@Composable
private fun rememberBirchResourceContext() {
    val context = LocalContext.current
    remember(context) {
        BirchResourceContext.initialize(context)
    }
}
