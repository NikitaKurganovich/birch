package birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import birch.core.BirchApplier
import birch.core.BirchComposable
import birch.core.BirchRootNode
import birch.core.LocalBirchRoot
import birch.core.LocalWidgetFactory
import birch.core.WidgetFactory
import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.core.style.LocalBirchTheme
import birch.core.style.LocalDeviceTheme

/**
 * Attaches a [BirchApplier] tree directly to an enclosing CMP [parentContext]
 * (`rememberCompositionContext()`), avoiding duplicate `Recomposer`s, frame clocks,
 * and global snapshot write observers in `BirchView(NativeIfAvailable)`.
 */
internal class LinkedBirchComposition(
    public val factory: WidgetFactory,
    private val parentContext: CompositionContext,
    private val wrapContent: (@Composable @BirchComposable (@Composable @BirchComposable () -> Unit) -> Unit)? = null,
) : RememberObserver {
    public val rootNode: BirchRootNode = factory.root()
    private val applier = BirchApplier(rootNode)
    private var composition: Composition? = null
    internal val contentState = mutableStateOf<(@Composable @BirchComposable () -> Unit)?>(null)
    internal val deviceThemeState = mutableStateOf(DeviceTheme.Light)
    internal val themeOverrideState = mutableStateOf<BirchTheme?>(null)

    fun ensureStarted() {
        if (composition != null) return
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
        val active = composition ?: return
        composition = null
        try {
            active.dispose()
        } finally {
            applier.clear()
            Snapshot.sendApplyNotifications()
        }
    }
}
