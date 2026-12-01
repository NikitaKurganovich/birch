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
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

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
// Nested finally intentionally attempts every cleanup step. runCatching would swallow cancellation and change exception precedence.
public class BirchRoot private constructor(
    public val rootNode: BirchRootNode,
    private val disposeBlock: () -> Unit,
) {
    internal constructor(
        rootNode: BirchRootNode,
        composition: Composition,
        recomposer: Recomposer,
        scope: CoroutineScope,
        notifications: ObserverHandle,
        devObserver: ObserverHandle?,
        onDisposeHook: (() -> Unit)? = null,
    ) : this(
        rootNode = rootNode,
        disposeBlock = {
            try {
                notifications.dispose()
            } finally {
                try {
                    devObserver?.dispose()
                } finally {
                    try {
                        try {
                            composition.dispose()
                        } finally {
                            recomposer.cancel()
                        }
                    } finally {
                        try {
                            scope.cancel()
                        } finally {
                            try {
                                rootNode.clearChildren()
                            } finally {
                                try {
                                    onDisposeHook?.invoke()
                                } finally {
                                    // Flush GlobalSnapshot.modified after teardown clears snapshot-backed _children/NodeProps;
                                    // once Birch's write observer and scope are cancelled, unflushed StateRecords keep the
                                    // disposed subtree strongly rooted in Compose's global snapshot.
                                    Snapshot.sendApplyNotifications()
                                }
                            }
                        }
                    }
                }
            }
        },
    )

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
 * raylib loop) and call [pulse] once per frame with a monotonic frame timestamp.
 * Waiter registration, resume-all and cancellation cleanup live here so every host
 * shares one correct implementation.
 */
@OptIn(ExperimentalAtomicApi::class)
public abstract class FramePulseClock : MonotonicFrameClock {

    private val waiters = AtomicReference<List<CancellableContinuation<Long>>>(emptyList())

    /** True when at least one coroutine is suspended in [withFrameNanos]. */
    protected val hasWaiters: Boolean
        get() = waiters.load().isNotEmpty()

    /** Resumes every pending [withFrameNanos] call with [frameNanos] (monotonic, NOT a per-frame delta). */
    protected fun pulse(frameNanos: Long) {
        val toResume = waiters.exchange(emptyList())
        for (cont in toResume) {
            if (cont.isActive) cont.resume(frameNanos)
        }
    }

    final override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        val frameNanos = suspendCancellableCoroutine<Long> { cont ->
            while (true) {
                val cur = waiters.load()
                if (waiters.compareAndSet(cur, cur + cont)) break
            }
            cont.invokeOnCancellation {
                while (true) {
                    val cur = waiters.load()
                    if (cont !in cur) break
                    if (waiters.compareAndSet(cur, cur - cont)) break
                }
            }
            // Notify the host AFTER registering in `waiters`, so a synchronous
            // pulse inside `onWaiterRegistered()` finds and resumes `cont`.
            onWaiterRegistered()
        }
        return onFrame(frameNanos)
    }

    /** Called after a waiter registers; hosts guarantee their frame source is scheduled here. */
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
    onDispose: (() -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot {
    val root = widgetFactory.root()
    val errorHandler = birchCoroutineExceptionHandler(onError)
    val scope = CoroutineScope(
        SupervisorJob() + mainDispatcher + frameClock + errorHandler + CoroutineName("birch-recomposer"),
    )
    val notifications = startGlobalSnapshotNotifications(scope)
    val devObserver = birch.core.devtools.BirchDevTools.installObserver()
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        recomposer.runRecomposeAndApplyChanges()
    }
    val composition = Composition(BirchApplier(root), recomposer)
    try {
        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides widgetFactory,
                LocalBirchRoot provides root,
            ) {
                content()
            }
        }
    } catch (t: Throwable) {
        try {
            notifications.dispose()
        } finally {
            try {
                devObserver.dispose()
            } finally {
                try {
                    try {
                        composition.dispose()
                    } finally {
                        recomposer.cancel()
                    }
                } finally {
                    try {
                        scope.cancel()
                    } finally {
                        try {
                            root.clearChildren()
                        } finally {
                            try {
                                onDispose?.invoke()
                            } finally {
                                // Flush GlobalSnapshot.modified so failed-init teardown does not retain cleared nodes.
                                Snapshot.sendApplyNotifications()
                            }
                        }
                    }
                }
            }
        }
        throw t
    }
    return BirchRoot(root, composition, recomposer, scope, notifications, devObserver, onDispose)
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
    onDispose: (() -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
    content: @Composable @BirchComposable () -> Unit,
): BirchRoot = BirchComposition(widgetFactory, mainDispatcher, frameClock, onDispose, onError) {
    CompositionLocalProvider(LocalDeviceTheme provides deviceTheme.value) {
        content()
    }
}
