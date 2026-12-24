package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.ObserverHandle
import dev.babananick.birch.core.devtools.BirchDevTools
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Handle to a single mounted root composition owned by a shared [BirchRuntime].
 */
public interface BirchMount {
    public val rootNode: BirchRootNode
    public fun dispose()
}

/**
 * Shared, reference-counted Compose runtime for standalone Birch hosts (Web, iOS,
 * GTK4).
 *
 * Lazily starts one [Recomposer], one global snapshot write observer, and one
 * DevTools apply observer on the first active [mount], and disposes them cleanly
 * when active mounts drop back to zero.
 *
 * An asynchronous recomposition failure terminates the shared engine generation and
 * tears down every mount attached to it, so later [mount] calls start from a clean
 * generation instead of a dead [Recomposer].
 *
 * Host facility brackets ([onStart]/[onStop]) are balanced across surviving
 * generations: a reentrant mount during teardown (for example from an onDispose hook
 * while a terminal failure is being processed) hands the running facility over to the
 * newer generation instead of starting a second one. Hosts that register observers in
 * onStart and overwrite previously returned handles (Web.startObservers, GTK.start)
 * therefore never strand the first registration: onStart fires when the first
 * generation opens the bracket, onStop when the last generation closes it.
 *
 * An initial synchronous composition failure also terminates the generation: pinned
 * Compose 1.11.2 records a nonrecoverable errorState on the shared [Recomposer]
 * (processCompositionError), which would freeze every surviving mount, so all mounts
 * of the generation are invalidated for a clean remount and the original error
 * propagates to the [mount] caller exactly once (never duplicated through [onError]).
 *
 * If the engine generation is invalidated reentrantly while [mount] composes (for
 * example a LaunchedEffect failing synchronously on an unconfined dispatcher), [mount]
 * detects the dead generation on return, disposes the just-composed content, and
 * throws instead of returning a live-looking handle.
 */
@OptIn(ExperimentalAtomicApi::class)
public class BirchRuntime(
    private val mainDispatcher: CoroutineDispatcher,
    private val frameClock: MonotonicFrameClock,
    public val deviceTheme: State<DeviceTheme> = mutableStateOf(DeviceTheme.Light),
    private val onStart: (() -> Unit)? = null,
    private val onStop: (() -> Unit)? = null,
    private val onError: ((Throwable) -> Unit)? = null,
    public val deviceLocale: State<DeviceLocale> = mutableStateOf(DeviceLocale.Default),
) {
    private class EngineState(
        val scope: CoroutineScope,
        val recomposer: Recomposer,
        val notifications: ObserverHandle,
        val devObserver: ObserverHandle,
    ) {
        var activeMounts: Int = 0
        var closed: Boolean = false
        val mounts: MutableList<MountImpl> = mutableListOf()
        val terminalFailureHandled: AtomicBoolean = AtomicBoolean(false)
        val resourcesDisposed: AtomicBoolean = AtomicBoolean(false)
    }

    private var engine: EngineState? = null

    // Host facility bracket: number of live engine generations holding the facility
    // open. onStart fires on the 0 -> 1 transition and onStop on 1 -> 0, so overlapping
    // generations (a reentrant mount during teardown, a remount inside an onDispose
    // hook during a terminal failure) hand the facility over without a second start.
    // Main-thread confined, like [engine].
    private var hostFacilityHolders: Int = 0

    public val activeMountCount: Int
        get() = engine?.activeMounts ?: 0

    /**
     * Mounts one root composition onto this shared [Recomposer].
     * Initial composition runs synchronously before this returns.
     */
    public fun mount(
        widgetFactory: WidgetFactory,
        onDispose: (() -> Unit)? = null,
        content: @Composable @BirchComposable () -> Unit,
    ): BirchMount {
        val acquired = acquireEngine()
        val root = try {
            widgetFactory.root()
        } catch (t: Throwable) {
            releaseReservation(acquired)
            throw t
        }
        val composition = Composition(BirchApplier(root), acquired.recomposer)
        try {
            composition.setContent {
                CompositionLocalProvider(
                    LocalWidgetFactory provides widgetFactory,
                    LocalBirchRoot provides root,
                    LocalDeviceTheme provides deviceTheme.value,
                    LocalDeviceLocale provides deviceLocale.value,
                ) {
                    content()
                }
            }
        } catch (t: Throwable) {
            // Pinned Compose 1.11.2: Recomposer.composeInitial catches the failure and
            // processCompositionError records a NONRECOVERABLE errorState on the shared
            // Recomposer before rethrowing. deriveStateLocked then reports State.Inactive
            // instead of waking pending work, so surviving mounts on this generation would
            // freeze and any later composition error would rethrow this stale cause. The
            // generation is therefore terminated before this mount's hook runs, so a hook
            // remount lands on a fresh generation instead of joining the poisoned one.
            // Every cleanup stage below runs even when an earlier one throws, and the
            // original composition error keeps its identity: cleanup problems (content
            // disposal, root clearing, generation teardown, the mount's hook) are
            // suppressed onto it instead of masking it. handleEngineFailure still runs
            // with synchronous = true, so onError is not notified — the caller rethrows
            // the original error, and notifying would report the same failure twice.
            var cleanupFailure: Throwable? = null
            fun record(cleanup: Throwable) {
                val first = cleanupFailure
                if (first == null) cleanupFailure = cleanup else first.addSuppressed(cleanup)
            }
            try {
                composition.dispose()
            } catch (c: Throwable) {
                record(c)
            } finally {
                try {
                    root.clearChildren()
                } catch (c: Throwable) {
                    record(c)
                }
            }
            try {
                handleEngineFailure(acquired, t, synchronous = true)
            } catch (c: Throwable) {
                record(c)
            } finally {
                try {
                    onDispose?.invoke()
                } catch (c: Throwable) {
                    record(c)
                }
            }
            cleanupFailure?.let { t.addSuppressed(it) }
            throw t
        }
        if (acquired.closed || engine !== acquired) {
            // The engine was invalidated reentrantly while setContent composed (for
            // example a LaunchedEffect failed synchronously and the terminal failure path
            // closed the generation). Explicitly unwind: dispose this composition and
            // surface a clear failure instead of returning a handle that looks live but
            // is backed by a canceled Recomposer and disposed observers. The terminal
            // failure path already cleaned the generation, so this must not re-run its
            // observer or hook disposal. Every cleanup stage runs even when an earlier
            // one throws, and the clear invalidation error keeps its identity: cleanup
            // problems are suppressed onto it instead of masking it.
            val invalidated = IllegalStateException(
                "BirchRuntime engine generation was invalidated while composing; the mount was not activated",
            )
            var cleanupFailure: Throwable? = null
            fun record(cleanup: Throwable) {
                val first = cleanupFailure
                if (first == null) cleanupFailure = cleanup else first.addSuppressed(cleanup)
            }
            try {
                composition.dispose()
            } catch (c: Throwable) {
                record(c)
            } finally {
                try {
                    root.clearChildren()
                } catch (c: Throwable) {
                    record(c)
                }
            }
            try {
                onDispose?.invoke()
            } catch (c: Throwable) {
                record(c)
            }
            cleanupFailure?.let { invalidated.addSuppressed(it) }
            throw invalidated
        }
        val mount = MountImpl(
            runtime = this,
            rootNode = root,
            composition = composition,
            onDisposeHook = onDispose,
            engine = acquired,
        )
        acquired.mounts += mount
        return mount
    }

    private fun acquireEngine(): EngineState {
        val current = engine
        if (current != null) {
            current.activeMounts++
            return current
        }
        if (hostFacilityHolders == 0) onStart?.invoke()
        var created: EngineState? = null
        val errorHandler = CoroutineExceptionHandler { _, throwable ->
            if (throwable is CancellationException) throw throwable
            val failed = created
            if (failed == null) {
                if (onError == null) throw throwable
                onError(throwable)
            } else {
                handleEngineFailure(failed, throwable)
            }
        }
        val scope = CoroutineScope(
            SupervisorJob() + mainDispatcher + frameClock + errorHandler + CoroutineName("birch-runtime"),
        )
        val notifications = startGlobalSnapshotNotifications(scope)
        val devObserver = BirchDevTools.installObserver()
        val recomposer = Recomposer(scope.coroutineContext)
        val state = EngineState(
            scope = scope,
            recomposer = recomposer,
            notifications = notifications,
            devObserver = devObserver,
        )
        state.activeMounts = 1
        created = state
        engine = state
        hostFacilityHolders++
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        return state
    }

    // Cleanup is intentionally nested try/finally; runCatching would swallow cancellation and change exception precedence.
    private fun disposeEngineResources(target: EngineState) {
        if (target.resourcesDisposed.exchange(true)) return
        try {
            try {
                target.notifications.dispose()
            } finally {
                try {
                    target.devObserver.dispose()
                } finally {
                    try {
                        target.recomposer.cancel()
                    } finally {
                        target.scope.cancel()
                    }
                }
            }
        } finally {
            // Balanced host facility lifetime across surviving generations: this
            // generation releases its seat, and the bracket closes (onStop) only when no
            // generation holds the facility anymore. A newer generation created by a
            // reentrant mount during this teardown holds its own seat, so the old
            // generation cannot stop host facilities the survivor owns.
            hostFacilityHolders--
            if (hostFacilityHolders == 0) onStop?.invoke()
        }
    }

    private fun handleEngineFailure(failed: EngineState, throwable: Throwable, synchronous: Boolean = false) {
        if (!failed.terminalFailureHandled.compareAndSet(false, true)) return
        failed.closed = true
        if (engine === failed) {
            engine = null
        }
        val mounts = failed.mounts.toList()
        failed.mounts.clear()
        failed.activeMounts = 0
        var cleanupFailure: Throwable? = null
        for (mount in mounts) {
            try {
                mount.disposeAfterTerminalFailure()
            } catch (t: Throwable) {
                if (cleanupFailure == null) cleanupFailure = t else cleanupFailure?.addSuppressed(t)
            }
        }
        try {
            disposeEngineResources(failed)
        } catch (t: Throwable) {
            if (cleanupFailure == null) cleanupFailure = t else cleanupFailure?.addSuppressed(t)
        }
        cleanupFailure?.let { throwable.addSuppressed(it) }
        if (synchronous) {
            // Initial-composition failure with the caller's stack still live: the caller
            // rethrows the original error itself; notifying onError here would report the
            // same failure twice.
            return
        }
        if (onError == null) throw throwable
        onError(throwable)
    }

    private fun releaseReservation(reserved: EngineState) {
        if (reserved.closed || reserved !== engine) return
        if (reserved.activeMounts > 0) reserved.activeMounts--
        if (reserved.activeMounts > 0) return
        reserved.closed = true
        engine = null
        disposeEngineResources(reserved)
    }

    private fun releaseMount(mountEngine: EngineState, mount: MountImpl) {
        if (mountEngine.closed || mountEngine !== engine) return
        mountEngine.mounts.remove(mount)
        if (mountEngine.activeMounts > 0) mountEngine.activeMounts--
        if (mountEngine.activeMounts > 0) return
        mountEngine.closed = true
        engine = null
        disposeEngineResources(mountEngine)
    }

    private class MountImpl(
        private val runtime: BirchRuntime,
        override val rootNode: BirchRootNode,
        private val composition: Composition,
        private val onDisposeHook: (() -> Unit)?,
        private val engine: EngineState,
    ) : BirchMount {
        private val disposed = AtomicBoolean(false)

        // Shared teardown for normal release and terminal-failure release: the composition
        // is disposed first (which detaches and releases nodes bottom-up), then the root's
        // child list is cleared so stale node references cannot resurrect disposed peers.
        private fun teardownComposition() {
            try {
                composition.dispose()
            } finally {
                rootNode.clearChildren()
            }
        }

        override fun dispose() {
            if (disposed.exchange(true)) return
            try {
                try {
                    teardownComposition()
                } finally {
                    onDisposeHook?.invoke()
                }
            } finally {
                runtime.releaseMount(engine, this)
            }
        }

        // Failure bookkeeping already dropped this mount from the engine; a stale dispose()
        // is a no-op via [disposed], so there is no releaseMount call on this path.
        fun disposeAfterTerminalFailure() {
            if (disposed.exchange(true)) return
            try {
                teardownComposition()
            } finally {
                onDisposeHook?.invoke()
            }
        }
    }
}
