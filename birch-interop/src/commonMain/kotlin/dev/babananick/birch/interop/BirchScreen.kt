package dev.babananick.birch.interop

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Modifier

/**
 * Reactive handle returned to imperative hosts (Web/TS, UIKit, SwiftUI, GTK4, Android View).
 */
public interface BirchScreenHandle<Props : Any> {
    /** Updates props in-place via Compose Snapshot state (no remount; preserves `remember` state). */
    public fun update(props: Props)

    /** Overrides Birch theme tokens dynamically (`null` clears the override). */
    public fun setTheme(theme: BirchTheme?)

    /** Overrides the host device theme dynamically (`null` restores host observation). */
    public fun setDeviceTheme(theme: DeviceTheme?)

    /** Forwards host back-button / Escape; returns `true` if Birch consumed it. */
    public fun dispatchBack(): Boolean

    /** Unmounts composition, detaches DOM/native peers, and releases scoped resources. */
    public fun dispose()
}

/**
 * Receiver scope supplied to shared [BirchScreen] composables for in-screen
 * back navigation and reverse native slot embedding.
 */
public interface BirchScreenScope {
    /** Registers an in-screen back handler (LIFO stack; queried by [BirchScreenHandle.dispatchBack]). */
    @Composable
    public fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

    /** Renders a host-provided native widget slot inside this Birch screen (reverse interop). */
    @Composable
    @BirchComposable
    public fun NativeSlot(name: String, modifier: Modifier = Modifier)
}

/**
 * Declarative screen descriptor usable directly across all Birch renderers and
 * brownfield host adapters.
 */
public class BirchScreen<Props : Any, Events : Any>(
    public val name: String,
    public val content: @Composable @BirchComposable BirchScreenScope.(props: Props, events: Events) -> Unit,
)
