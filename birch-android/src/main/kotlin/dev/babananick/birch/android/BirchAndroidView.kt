@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.android

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.viewinterop.AndroidView
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.interop.BirchScreenHandle
import dev.babananick.birch.interop.BirchScreenState

/**
 * Legacy Android `View` / XML / Fragment host wrapper embedding Birch inside an
 * [AbstractComposeView] and supporting both `@Composable` and classic Android
 * [View] reverse-interop slots (`NativeSlot`).
 */
public class BirchAndroidView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AbstractComposeView(context, attrs, defStyleAttr) {

    private var themeState by mutableStateOf<BirchTheme?>(null)
    private var composableSlotsState by mutableStateOf<Map<String, @Composable @UiComposable () -> Unit>>(emptyMap())
    private var viewSlotsState by mutableStateOf<Map<String, (Context) -> View>>(emptyMap())
    private var contentState by mutableStateOf<(@Composable @BirchComposable () -> Unit)?>(null)
    private var activeScreenState: BirchScreenState<*>? = null

    /**
     * Sets raw Birch composable content in this view.
     */
    public fun setBirchContent(
        theme: BirchTheme? = null,
        slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
        viewSlots: Map<String, (Context) -> View> = emptyMap(),
        content: @Composable @BirchComposable () -> Unit,
    ) {
        activeScreenState?.clear()
        activeScreenState = null
        themeState = theme
        composableSlotsState = slots
        viewSlotsState = viewSlots
        contentState = content
    }

    /**
     * Mounts a typed [BirchScreen] inside this view and returns a reactive
     * [BirchScreenHandle] for imperative `Activity`/`Fragment` hosts.
     */
    public fun <Props : Any, Events : Any> mount(
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme? = null,
        slots: Map<String, @Composable @UiComposable () -> Unit> = emptyMap(),
        viewSlots: Map<String, (Context) -> View> = emptyMap(),
    ): BirchScreenHandle<Props> {
        activeScreenState?.clear()
        val state = BirchScreenState(
            initialProps = initialProps,
            initialTheme = theme,
            initialDeviceTheme = deviceTheme,
        )
        activeScreenState = state
        themeState = theme
        composableSlotsState = slots
        viewSlotsState = viewSlots
        contentState = {
            state.Render(screen = screen, events = events)
        }
        var disposed = false
        return object : BirchScreenHandle<Props> {
            /** Updates props independently; ordering a prop update with setTheme does not discard either change. */
            override fun update(props: Props) {
                if (!disposed && activeScreenState === state) state.updateProps(props)
            }

            /** Updates this active screen's theme; does not mutate props or replace [state]. */
            override fun setTheme(theme: BirchTheme?) {
                if (!disposed && activeScreenState === state) {
                    themeState = theme
                    state.setTheme(theme)
                }
            }

            override fun setDeviceTheme(theme: DeviceTheme?) {
                if (!disposed && activeScreenState === state) state.setDeviceTheme(theme)
            }

            override fun dispatchBack(): Boolean =
                if (disposed || activeScreenState !== state) false else state.dispatchBack()

            override fun dispose() {
                if (disposed) return
                disposed = true
                val isCurrent = activeScreenState === state
                if (isCurrent) {
                    activeScreenState = null
                    contentState = null
                }
                state.clear()
                if (isCurrent) disposeComposition()
            }
        }
    }

    /** Updates or clears a `@Composable` native slot by [name]. */
    public fun setSlot(name: String, content: (@Composable @UiComposable () -> Unit)?) {
        val next = composableSlotsState.toMutableMap()
        if (content == null) next.remove(name) else next[name] = content
        composableSlotsState = next
    }

    /** Updates or clears a classic Android [View] slot factory by [name]. */
    public fun setViewSlot(name: String, factory: ((Context) -> View)?) {
        val next = viewSlotsState.toMutableMap()
        if (factory == null) next.remove(name) else next[name] = factory
        viewSlotsState = next
    }

    @Composable
    override fun Content() {
        val content = contentState ?: return
        val systemDark = isSystemInDarkTheme()
        val colorScheme = if (systemDark) darkColorScheme() else lightColorScheme()
        val mergedSlots = remember(composableSlotsState, viewSlotsState) {
            if (viewSlotsState.isEmpty()) {
                composableSlotsState
            } else {
                buildMap<String, @Composable @UiComposable () -> Unit>(composableSlotsState.size + viewSlotsState.size) {
                    putAll(composableSlotsState)
                    for ((name, factory) in viewSlotsState) {
                        put(name) {
                            key(factory) {
                                AndroidView(factory = factory)
                            }
                        }
                    }
                }
            }
        }
        MaterialTheme(colorScheme = colorScheme) {
            CompositionLocalProvider(
                LocalDeviceLocale provides rememberDeviceLocale(),
            ) {
                BirchView(
                    modifier = Modifier,
                    theme = themeState,
                    slots = mergedSlots,
                    content = content,
                )
            }
        }
    }
}
