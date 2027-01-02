package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalDeviceTheme

/**
 * Attaches a [BirchApplier] tree directly to an enclosing CMP [parentContext]
 * (`rememberCompositionContext()`), avoiding duplicate `Recomposer`s, frame clocks,
 * and global snapshot write observers in `BirchView(NativeIfAvailable)`.
 */
internal class LinkedBirchComposition(
    public val factory: WidgetFactory,
    private val parentContext: CompositionContext,
    private val wrapContent: (@Composable @BirchComposable (@Composable @BirchComposable () -> Unit) -> Unit)? = null,
    initialContent: (@Composable @BirchComposable () -> Unit)? = null,
    initialDeviceTheme: DeviceTheme = DeviceTheme.Light,
    initialThemeOverride: BirchTheme? = null,
) : RememberObserver {
    public val rootNode: BirchRootNode = factory.createRoot()
    private val applier = BirchApplier(rootNode)
    private var composition: Composition? = null
    private var disposed = false
    internal val contentState = mutableStateOf<(@Composable @BirchComposable () -> Unit)?>(initialContent)
    internal val deviceThemeState = mutableStateOf(initialDeviceTheme)
    internal val themeOverrideState = mutableStateOf<BirchTheme?>(initialThemeOverride)

    internal fun update(
        content: @Composable @BirchComposable () -> Unit,
        themeOverride: BirchTheme?,
        deviceTheme: DeviceTheme,
    ) {
        if (disposed) return
        contentState.value = content
        themeOverrideState.value = themeOverride
        deviceThemeState.value = deviceTheme
    }

    fun ensureStarted() {
        if (disposed || composition != null) return
        val comp = Composition(applier, parentContext)
        composition = comp
        comp.setContent {
            val baseLocals = arrayOf(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides rootNode,
                LocalDeviceTheme provides deviceThemeState.value,
            )
            val theme = themeOverrideState.value
            val allLocals = if (theme != null) {
                baseLocals + (LocalBirchTheme provides theme)
            } else {
                baseLocals
            }
            CompositionLocalProvider(*allLocals) {
                val active: @Composable @BirchComposable () -> Unit = {
                    contentState.value?.invoke()
                }
                val wrapper = wrapContent
                if (wrapper != null) {
                    wrapper(active)
                } else {
                    active()
                }
            }
        }
    }

    override fun onRemembered() = ensureStarted()
    override fun onForgotten() = dispose()
    override fun onAbandoned() = dispose()

    fun dispose() {
        if (disposed) return
        disposed = true
        val active = composition
        composition = null
        try {
            active?.dispose()
        } finally {
            try {
                applier.clear()
            } finally {
                rootNode.onRemoved()
            }
        }
    }
}

@Composable
internal fun rememberLinkedBirchComposition(
    key: Any,
    factory: () -> WidgetFactory,
    content: @Composable @BirchComposable () -> Unit,
    theme: BirchTheme?,
    deviceTheme: DeviceTheme,
    wrapContent: (@Composable @BirchComposable (@Composable @BirchComposable () -> Unit) -> Unit)? = null,
): LinkedBirchComposition {
    val parentContext = rememberCompositionContext()
    val linked = remember(parentContext, key) {
        LinkedBirchComposition(
            factory = factory(),
            parentContext = parentContext,
            wrapContent = wrapContent,
            initialContent = content,
            initialDeviceTheme = deviceTheme,
            initialThemeOverride = theme,
        )
    }
    SideEffect {
        linked.update(content, theme, deviceTheme)
    }
    return linked
}
