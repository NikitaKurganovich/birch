package dev.babananick.birch.core

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import dev.babananick.birch.core.style.DeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Maps recomposition failures to [onError], rethrowing when no handler is installed. */
internal fun birchCoroutineExceptionHandler(onError: ((Throwable) -> Unit)?): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) throw throwable
        if (onError == null) throw throwable
        onError(throwable)
    }

/**
 * Installs the global-snapshot write observer that converts writes made outside an
 * active snapshot into apply notifications, batched onto [scope]. Standalone hosts
 * (web, GTK4, iOS) must call this once per process; [BirchComposition] does it for
 * you. Dispose the returned [ObserverHandle] when the composition is torn down —
 * without that, the observer leaks and pushes notifications into a dead scope.
 */
@OptIn(ExperimentalAtomicApi::class)
public fun startGlobalSnapshotNotifications(scope: CoroutineScope): ObserverHandle {
    val pending = AtomicBoolean(false)
    return Snapshot.registerGlobalWriteObserver {
        if (!pending.exchange(true)) {
            scope.launch {
                // Clear the flag *before* sending so writes racing the batch
                // trigger exactly one follow-up notification.
                pending.store(false)
                Snapshot.sendApplyNotifications()
            }
        }
    }
}

/**
 * Handle over a standalone Birch composition (web, native desktop, iOS hosts).
 * Android's mirror host composes through its own [androidx.compose.runtime.CompositionContext]
 * instead and therefore does not use this class.
 */
public class BirchRoot internal constructor(
    public val rootNode: BirchRootNode,
    private val disposeBlock: () -> Unit,
) {
    internal constructor(mount: BirchMount) : this(
        rootNode = mount.rootNode,
        disposeBlock = { mount.dispose() },
    )

    private var disposed = false

    public fun dispose() {
        if (disposed) return
        disposed = true
        disposeBlock()
    }
}

public fun BirchMount.asBirchRoot(): BirchRoot = BirchRoot(this)

/**
 * Base for host frame clocks: hosts keep their own frame source (rAF, CADisplayLink,
 * GdkFrameClock) and call [pulse] once per frame with a monotonic frame timestamp.
 * Delegates waiter registration, resume-all, and cancellation cleanup to Compose's
 * [BroadcastFrameClock] so every host shares one zero-copy-churn implementation.
 */
public abstract class FramePulseClock : MonotonicFrameClock {

    private val delegate = BroadcastFrameClock(onNewAwaiters = { onWaiterRegistered() })

    /** True when at least one coroutine is suspended in [withFrameNanos]. */
    protected val hasWaiters: Boolean
        get() = delegate.hasAwaiters

    /** Resumes every pending [withFrameNanos] call with [frameNanos] (monotonic, NOT a per-frame delta). */
    protected fun pulse(frameNanos: Long) {
        delegate.sendFrame(frameNanos)
    }

    final override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
        delegate.withFrameNanos(onFrame)

    /** Called after a waiter registers; hosts guarantee their frame source is scheduled here. */
    protected open fun onWaiterRegistered() {}
}

/**
 * Starts a standalone Birch composition on the caller's supplied main plumbing.
 *
 * The platform entry point provides:
 *  - [mainDispatcher]: a dispatcher confined to the platform's main/owner thread
 *    (web event loop, GLib main loop, iOS main queue).
 *  - [frameClock]: a [MonotonicFrameClock] driven by the platform frame source
 *    (requestAnimationFrame, Choreographer, GdkFrameClock).
 *
 * Initial composition runs synchronously before this returns.
 */
public fun BirchComposition(
    widgetFactory: WidgetFactory,
    mainDispatcher: CoroutineDispatcher,
    frameClock: MonotonicFrameClock,
    onDispose: (() -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot = BirchRuntime(
    mainDispatcher = mainDispatcher,
    frameClock = frameClock,
    onError = onError,
).mount(widgetFactory, onDispose, content).asBirchRoot()

/**
 * Host convenience overload: the host supplies an observable [deviceTheme] state
 * (rAF-driven `prefers-color-scheme` on web, trait observation on iOS, `GtkSettings`
 * observation on GTK4) and this composes it into [dev.babananick.birch.core.style.LocalDeviceTheme]
 * for the content. The host entry points stay per-platform; only this glue is shared.
 */
public fun BirchComposition(
    widgetFactory: WidgetFactory,
    deviceTheme: State<DeviceTheme>,
    mainDispatcher: CoroutineDispatcher,
    frameClock: MonotonicFrameClock,
    onDispose: (() -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot = BirchRuntime(
    mainDispatcher = mainDispatcher,
    frameClock = frameClock,
    deviceTheme = deviceTheme,
    onError = onError,
).mount(widgetFactory, onDispose, content).asBirchRoot()
