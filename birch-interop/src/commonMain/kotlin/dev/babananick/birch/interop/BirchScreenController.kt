package dev.babananick.birch.interop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchMount
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.widgets.Host
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class BackHandlerEntry(
    var enabled: Boolean,
    var onBack: () -> Unit,
)

/**
 * Snapshot-aware LIFO registry of [BirchScreenScope.BackHandler] registrations for a mounted screen.
 */
public class BackHandlerRegistry {
    private val entries = mutableListOf<BackHandlerEntry>()
    private var enabledState by mutableStateOf(false)

    /** True whenever at least one registered handler is currently enabled. */
    public val hasEnabledHandlers: Boolean
        get() = enabledState

    internal fun register(entry: BackHandlerEntry) {
        if (entry !in entries) {
            entries.add(entry)
        }
        refreshEnabled()
    }

    internal fun update(entry: BackHandlerEntry, enabled: Boolean, onBack: () -> Unit) {
        entry.enabled = enabled
        entry.onBack = onBack
        refreshEnabled()
    }

    internal fun unregister(entry: BackHandlerEntry) {
        entries.remove(entry)
        refreshEnabled()
    }

    /**
     * Dispatches back to the most recently registered enabled handler.
     * Returns `true` if a handler consumed the event.
     */
    public fun dispatch(): Boolean {
        val snapshot = entries.toList()
        for (i in snapshot.lastIndex downTo 0) {
            val entry = snapshot[i]
            if (entry.enabled) {
                entry.onBack()
                return true
            }
        }
        return false
    }

    public fun clear() {
        entries.clear()
        enabledState = false
    }

    private fun refreshEnabled() {
        enabledState = entries.any { it.enabled }
    }
}

/**
 * Default [BirchScreenScope] implementation wired to a [BackHandlerRegistry] and
 * unified [Host] / [BirchNativeSlotSpec] reverse-interop nodes.
 */
public class BirchScreenScopeImpl(
    private val backRegistry: BackHandlerRegistry,
) : BirchScreenScope {

    @Composable
    override fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
        val entry = remember { BackHandlerEntry(enabled, onBack) }
        SideEffect {
            backRegistry.update(entry, enabled, onBack)
        }
        DisposableEffect(backRegistry, entry) {
            backRegistry.register(entry)
            onDispose {
                backRegistry.unregister(entry)
            }
        }
    }

    @Composable
    @BirchComposable
    override fun NativeSlot(name: String, modifier: Modifier) {
        Host(spec = BirchNativeSlotSpec(name), modifier = modifier)
    }
}

/**
 * Snapshot-backed state holder powering imperative [BirchScreenHandle] implementations.
 */
public class BirchScreenState<Props : Any>(
    initialProps: Props,
    initialTheme: BirchTheme? = null,
    initialDeviceTheme: DeviceTheme? = null,
) {
    private var propsState by mutableStateOf(initialProps)
    private var themeOverrideState by mutableStateOf(initialTheme)
    private var deviceThemeOverrideState by mutableStateOf(initialDeviceTheme)

    public val backRegistry: BackHandlerRegistry = BackHandlerRegistry()
    public val scope: BirchScreenScope = BirchScreenScopeImpl(backRegistry)

    public fun updateProps(props: Props) {
        propsState = props
    }

    public fun setTheme(theme: BirchTheme?) {
        themeOverrideState = theme
    }

    public fun setDeviceTheme(theme: DeviceTheme?) {
        deviceThemeOverrideState = theme
    }

    public fun dispatchBack(): Boolean = backRegistry.dispatch()

    public fun clear() {
        backRegistry.clear()
    }

    @Composable
    @BirchComposable
    public fun <Events : Any> Render(
        screen: BirchScreen<Props, Events>,
        events: Events,
        wrapContent: (@Composable @BirchComposable (@Composable @BirchComposable () -> Unit) -> Unit)? = null,
    ) {
        val effectiveDeviceTheme = deviceThemeOverrideState ?: LocalDeviceTheme.current
        val effectiveTheme = themeOverrideState ?: LocalBirchTheme.current
        val activeProps = propsState
        CompositionLocalProvider(
            LocalDeviceTheme provides effectiveDeviceTheme,
            LocalBirchTheme provides effectiveTheme,
        ) {
            val body: @Composable @BirchComposable () -> Unit = {
                screen.content(scope, activeProps, events)
            }
            if (wrapContent != null) {
                wrapContent(body)
            } else {
                body()
            }
        }
    }
}

/**
 * Result of mounting a [BirchScreen] onto a shared [BirchRuntime].
 */
public class MountedBirchScreen<Props : Any>(
    public val mount: BirchMount,
    public val handle: BirchScreenHandle<Props>,
)

/**
 * Mounts a [BirchScreen] onto this shared [BirchRuntime], returning both the
 * underlying [BirchMount] and a disposal-safe [BirchScreenHandle].
 */
@OptIn(ExperimentalAtomicApi::class)
public fun <Props : Any, Events : Any> BirchRuntime.mountScreen(
    screen: BirchScreen<Props, Events>,
    widgetFactory: WidgetFactory,
    initialProps: Props,
    events: Events,
    initialTheme: BirchTheme? = null,
    initialDeviceTheme: DeviceTheme? = null,
    onDispose: (() -> Unit)? = null,
    wrapContent: (@Composable @BirchComposable (@Composable @BirchComposable () -> Unit) -> Unit)? = null,
): MountedBirchScreen<Props> {
    val state = BirchScreenState(
        initialProps = initialProps,
        initialTheme = initialTheme,
        initialDeviceTheme = initialDeviceTheme,
    )
    val disposed = AtomicBoolean(false)
    val mount = mount(
        widgetFactory = widgetFactory,
        onDispose = {
            disposed.store(true)
            state.clear()
            onDispose?.invoke()
        },
    ) {
        state.Render(screen = screen, events = events, wrapContent = wrapContent)
    }
    val handle = object : BirchScreenHandle<Props> {
        override fun update(props: Props) {
            if (!disposed.load()) state.updateProps(props)
        }

        override fun setTheme(theme: BirchTheme?) {
            if (!disposed.load()) state.setTheme(theme)
        }

        override fun setDeviceTheme(theme: DeviceTheme?) {
            if (!disposed.load()) state.setDeviceTheme(theme)
        }

        override fun dispatchBack(): Boolean =
            if (disposed.load()) false else state.dispatchBack()

        override fun dispose() {
            if (disposed.exchange(true)) return
            mount.dispose()
        }
    }
    return MountedBirchScreen(mount = mount, handle = handle)
}
