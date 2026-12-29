package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.devtools.BirchDevTools
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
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
 * Generation-scoped coordinator bridging lazy list slot operations and terminal
 * failures to the owning [BirchRuntime]. Any terminal failure poisons the shared
 * Recomposer, so the runtime must unpublish its engine generation immediately; mount
 * and resource teardown are deferred until all nested lazy slot operations have unwound.
 */
internal interface LazyCompositionFailureCoordinator {
    /** Cause of this generation's first terminal failure, or null while healthy. */
    val retiredFailure: Throwable?

    fun beginOperation()
    fun endOperation()
    fun onCompositionFailure(failure: Throwable)
}

/**
 * Internal bridge from lazy list nodes to the owning [BirchRuntime], provided per
 * generation by [BirchRuntime.mount].
 */
internal val LocalBirchRuntimeFailureSink = staticCompositionLocalOf<LazyCompositionFailureCoordinator?> { null }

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
 *
 * [mainDispatcher] must be confined to a single owner/main thread (for example a
 * platform main loop, or a test scheduler dispatcher such as `StandardTestDispatcher`
 * in tests). [Recomposer], snapshot notifications, and composition teardown are not
 * thread-safe when unconfined coroutines resume from background dispatchers such as
 * `Dispatchers.IO`.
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
        val failureNotified: AtomicBoolean = AtomicBoolean(false)
        val callbackFailure: AtomicReference<Throwable?> = AtomicReference(null)
        val resourcesDisposed: AtomicBoolean = AtomicBoolean(false)
        lateinit var failureCoordinator: EngineFailureCoordinator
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
            widgetFactory.createRoot()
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
                    LocalBirchRuntimeFailureSink provides acquired.failureCoordinator,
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
            // generation is therefore retired/unpublished BEFORE this mount's composition
            // is disposed: a DisposableEffect cleanup may remount, and that mount must land
            // on a fresh generation instead of joining the poisoned one. Retirement goes
            // through the shared generation coordinator so an outer lazy operation keeps
            // its in-flight slots alive until rollback unwinds; standalone failures
            // complete teardown after this composition and root are cleaned. Every cleanup
            // stage below runs even when an earlier one throws, and the original composition
            // error keeps its identity: cleanup problems (content disposal, root clearing,
            // surviving mount teardown, engine resources, the mount's hook) are suppressed
            // onto it instead of masking it. The synchronous path never notifies onError —
            // the caller rethrows the original error, and notifying would report the same
            // failure twice.
            val coordinator = acquired.failureCoordinator
            coordinator.recordFailure(t)
            t.captureCleanup { composition.dispose() }
            t.captureCleanup { root.clearChildrenAndDetached() }
            coordinator.completeIfUnwound()
            t.captureCleanup { onDispose?.invoke() }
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
            invalidated.captureCleanup { composition.dispose() }
            invalidated.captureCleanup { root.clearChildrenAndDetached() }
            invalidated.captureCleanup { onDispose?.invoke() }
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
                // The loop normally retires the generation before this handler runs.
                // Forward unhandled errors and errors thrown by onError to coroutine reporting.
                val handledHere = handleEngineFailure(failed, throwable)
                val callbackFailure = failed.callbackFailure.load()
                if (!handledHere && (onError == null || callbackFailure?.let { causedBy(throwable, it) } == true)) {
                    throw throwable
                }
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
        state.failureCoordinator = EngineFailureCoordinator(state)
        state.activeMounts = 1
        created = state
        engine = state
        hostFacilityHolders++
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var loopFailure: Throwable? = null
            try {
                recomposer.runRecomposeAndApplyChanges()
            } catch (t: Throwable) {
                loopFailure = t
                throw t
            } finally {
                // A recomposition failure thrown as CancellationException (for example an
                // item composable throwing CancellationException) is swallowed by coroutine
                // cancellation semantics: the launch ends without invoking the exception
                // handler and leaves a live generation backed by a dead Recomposer loop.
                // Normal teardown sets closed before cancelling the loop, so any exit while
                // the generation is still live is terminal and must retire the generation
                // exactly once.
                if (!state.closed) {
                    val cause = loopFailure
                        ?: IllegalStateException("BirchRuntime recomposer loop stopped unexpectedly")
                    handleEngineFailure(state, cause)
                } else if (loopFailure != null) {
                    // A failure that escaped through asynchronous recomposition (for example
                    // from a SideEffect or onCommitted binding the viewport, or a reentrant
                    // mount failure) already retired the generation and recorded its cause;
                    // report that cause once instead of misclassifying it as synchronous.
                    // The escaping throwable may be a stack-trace-recovered copy, so compare
                    // by cause identity rather than reference identity.
                    val retiredFailure = state.failureCoordinator.retiredFailure
                    if (retiredFailure != null && causedBy(loopFailure, retiredFailure)) {
                        notifyEngineFailure(state, retiredFailure)
                    }
                }
            }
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

    /**
     * Atomically retires/unpublishes [failed] and returns its surviving mounts (cleared
     * from the generation) for teardown, or `null` when the generation was already closed
     * or its terminal failure was already handled. No composition or hook cleanup runs
     * here, so callers can retire before disposing content whose cleanup may remount.
     */
    private fun retireEngine(failed: EngineState): List<MountImpl>? {
        if (failed.closed) return null
        if (!failed.terminalFailureHandled.compareAndSet(false, true)) return null
        failed.closed = true
        if (engine === failed) {
            engine = null
        }
        val mounts = failed.mounts.toList()
        failed.mounts.clear()
        failed.activeMounts = 0
        return mounts
    }

    /** Returns true when this call retired and handled [failed], false when it was already handled. */
    private fun handleEngineFailure(failed: EngineState, throwable: Throwable): Boolean {
        val coordinator = failed.failureCoordinator
        val recorded = coordinator.recordFailure(throwable)
        coordinator.completeIfUnwound()
        if (!recorded) return false
        notifyEngineFailure(failed, throwable)
        return true
    }

    private fun disposeRetiredGeneration(
        failed: EngineState,
        mounts: List<MountImpl>,
        failure: Throwable,
    ) {
        for (mount in mounts) {
            failure.captureCleanup { mount.disposeAfterTerminalFailure() }
        }
        failure.captureCleanup { disposeEngineResources(failed) }
    }

    private fun notifyEngineFailure(failed: EngineState, throwable: Throwable) {
        if (!failed.failureNotified.compareAndSet(false, true)) return
        if (onError == null) throw throwable
        try {
            onError(throwable)
        } catch (callbackFailure: Throwable) {
            failed.callbackFailure.store(callbackFailure)
            throw callbackFailure
        }
    }

    private fun causedBy(failure: Throwable, target: Throwable): Boolean {
        var current: Throwable? = failure
        while (current != null) {
            if (current === target) return true
            val next = current.cause
            if (next === current) break
            current = next
        }
        return false
    }

    /**
     * Generation-scoped terminal failure coordinator. Retires (unpublishes) the engine
     * immediately on the first failure, recording its cause for every retirement path,
     * but defers surviving mount and resource teardown until every nested lazy slot
     * operation has unwound so rollback can detach promoted/prefetched slots before
     * runtime disposal.
     */
    private inner class EngineFailureCoordinator(
        private val failed: EngineState,
    ) : LazyCompositionFailureCoordinator {
        private var inFlightOperations: Int = 0
        private var pendingFailure: Throwable? = null
        private var pendingMounts: List<MountImpl>? = null
        private var retirementCompleted: Boolean = false

        override val retiredFailure: Throwable?
            get() = pendingFailure

        override fun beginOperation() {
            inFlightOperations++
        }

        override fun endOperation() {
            inFlightOperations--
            completeIfUnwound()
        }

        override fun onCompositionFailure(failure: Throwable) {
            recordFailure(failure)
            completeIfUnwound()
        }

        /** Immediately unpublishes the engine and records [failure]; true when this call did both. */
        fun recordFailure(failure: Throwable): Boolean {
            if (pendingFailure != null) return false
            val mounts = retireEngine(failed) ?: return false
            pendingFailure = failure
            pendingMounts = mounts
            return true
        }

        /** Runs the deferred mount/resource teardown once no slot operation is in flight. */
        fun completeIfUnwound() {
            if (inFlightOperations != 0 || retirementCompleted) return
            val failure = pendingFailure ?: return
            retirementCompleted = true
            val mounts = pendingMounts ?: emptyList()
            pendingMounts = null
            disposeRetiredGeneration(failed, mounts, failure)
        }
    }

    private fun closeEngineIfUnused(target: EngineState) {
        if (target.closed || target !== engine || target.activeMounts > 0) return
        target.closed = true
        engine = null
        disposeEngineResources(target)
    }

    private fun releaseReservation(reserved: EngineState) {
        if (reserved.closed || reserved !== engine) return
        if (reserved.activeMounts > 0) reserved.activeMounts--
        closeEngineIfUnused(reserved)
    }

    private fun releaseMount(mountEngine: EngineState, mount: MountImpl) {
        if (mountEngine.closed || mountEngine !== engine) return
        mountEngine.mounts.remove(mount)
        if (mountEngine.activeMounts > 0) mountEngine.activeMounts--
        closeEngineIfUnused(mountEngine)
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
        // is disposed first, then the root releases any subtrees left behind if disposal
        // aborted before Compose could finish dispatching node lifecycle callbacks.
        private fun teardownComposition() {
            val failures = CleanupFailureCollector()
            failures.attempt { composition.dispose() }
            failures.attempt { rootNode.clearChildrenAndDetached() }
            failures.throwIfAny()
        }

        private fun teardownCompositionAndHook() {
            val failures = CleanupFailureCollector()
            failures.attempt { teardownComposition() }
            failures.attempt { onDisposeHook?.invoke() }
            failures.throwIfAny()
        }

        override fun dispose() {
            // A retired generation must never clear the host or fire the hook here: the
            // generation-scoped coordinator owns this mount's queued disposal (see
            // disposeAfterTerminalFailure), which runs exactly once once nested lazy
            // operations unwind. This covers both the onError reentrancy during the
            // deferred teardown and a dispose call made during rollback.
            if (engine.closed) return
            if (disposed.exchange(true)) return
            val failures = CleanupFailureCollector()
            failures.attempt { teardownCompositionAndHook() }
            failures.attempt { runtime.releaseMount(engine, this) }
            failures.throwIfAny()
        }

        // Failure bookkeeping already dropped this mount from the engine; a stale dispose()
        // is a no-op via [disposed], so there is no releaseMount call on this path.
        fun disposeAfterTerminalFailure() {
            if (disposed.exchange(true)) return
            teardownCompositionAndHook()
        }
    }
}
