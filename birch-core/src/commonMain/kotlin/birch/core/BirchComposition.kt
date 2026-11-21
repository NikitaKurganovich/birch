package birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Installs the global-snapshot write observer that converts writes made outside an
 * active snapshot into apply notifications, batched onto [scope]. Standalone hosts
 * (web, raylib, iOS) must call this once per process; [BirchComposition] does it for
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
    private val recomposer: Recomposer,
    private val scope: CoroutineScope,
    private val notifications: ObserverHandle,
    private val devObserver: ObserverHandle?,
) {
    public fun dispose() {
        notifications.dispose()
        devObserver?.dispose()
        recomposer.cancel()
        scope.cancel()
        rootNode.clearChildren()
    }
}

/**
 * Base for host frame clocks: hosts keep their own frame source (rAF, CADisplayLink,
 * raylib loop) and call [pulse] once per frame with a monotonic frame timestamp.
 * Waiter registration, resume-all and cancellation cleanup live here so every host
 * shares one correct implementation.
 */
public abstract class FramePulseClock : MonotonicFrameClock {

    private val waiters = mutableListOf<CompletableDeferred<Long>>()

    /** Resumes every pending [withFrameNanos] call with [frameNanos] (monotonic, NOT a per-frame delta). */
    protected fun pulse(frameNanos: Long) {
        val toResume = waiters.toList()
        waiters.clear()
        for (deferred in toResume) deferred.complete(frameNanos)
    }

    final override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        onWaiterRegistered()
        val deferred = CompletableDeferred<Long>()
        waiters.add(deferred)
        try {
            return onFrame(deferred.await())
        } finally {
            // A cancelled waiter must not linger until the next pulse (no-op once
            // pulse() has already taken and cleared the list).
            waiters.remove(deferred)
        }
    }

    /** Called before a waiter registers; hosts guarantee their frame source is scheduled here. */
    protected open fun onWaiterRegistered() {}
}

/**
 * Starts a standalone Birch composition on the caller's supplied main plumbing.
 *
 * The platform entry point provides:
 *  - [mainDispatcher]: a dispatcher confined to the platform's main/owner thread
 *    (web event loop, raylib frame loop queue, iOS main queue).
 *  - [frameClock]: a [MonotonicFrameClock] driven by the platform frame source
 *    (requestAnimationFrame, Choreographer, raylib frame time).
 *
 * Initial composition runs synchronously before this returns.
 */
public fun BirchComposition(
    widgetFactory: WidgetFactory,
    mainDispatcher: CoroutineDispatcher,
    frameClock: MonotonicFrameClock,
    content: @Composable () -> Unit,
): BirchRoot {
    val root = widgetFactory.root()
    val scope = CoroutineScope(
        SupervisorJob() + mainDispatcher + frameClock + CoroutineName("birch-recomposer")
    )
    val notifications = startGlobalSnapshotNotifications(scope)
    // DevTools apply-pass counters (ROADMAP D1) — one observer per composition,
    // disposed with the root so compositions don't leak observers into each other.
    val devObserver = birch.core.devtools.BirchDevTools.installObserver()
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val composition = Composition(BirchApplier(root), recomposer)
    composition.setContent {
        CompositionLocalProvider(
            LocalWidgetFactory provides widgetFactory,
            LocalBirchRoot provides root,
        ) {
            content()
        }
    }
    return BirchRoot(root, recomposer, scope, notifications, devObserver)
}

/**
 * Host convenience overload: the host supplies an observable [deviceTheme] state
 * (rAF-driven `prefers-color-scheme` on web, trait observation on iOS, a fixed
 * value on raylib) and this composes it into [LocalDeviceTheme] for the content.
 * The host entry points stay per-platform; only this glue is shared.
 */
public fun BirchComposition(
    widgetFactory: WidgetFactory,
    deviceTheme: State<DeviceTheme>,
    mainDispatcher: CoroutineDispatcher,
    frameClock: MonotonicFrameClock,
    content: @Composable () -> Unit,
): BirchRoot = BirchComposition(widgetFactory, mainDispatcher, frameClock) {
    CompositionLocalProvider(LocalDeviceTheme provides deviceTheme.value) {
        content()
    }
}
