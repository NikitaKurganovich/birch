package birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import birch.core.devtools.BirchDevTools
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineDispatcher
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
 * GTK4, raylib).
 *
 * Lazily starts one [Recomposer], one global snapshot write observer, and one
 * DevTools apply observer on the first active [mount], and disposes them cleanly
 * when active mounts drop back to zero.
 */
@OptIn(ExperimentalAtomicApi::class)
public class BirchRuntime(
    private val mainDispatcher: CoroutineDispatcher,
    private val frameClock: MonotonicFrameClock,
    public val deviceTheme: State<DeviceTheme> = mutableStateOf(DeviceTheme.Light),
    private val onStart: (() -> Unit)? = null,
    private val onStop: (() -> Unit)? = null,
    private val onError: ((Throwable) -> Unit)? = null,
) {
    private class EngineState(
        val scope: CoroutineScope,
        val recomposer: Recomposer,
        val notifications: ObserverHandle,
        val devObserver: ObserverHandle,
    )

    private var engine: EngineState? = null
    private var activeMounts: Int = 0

    public val activeMountCount: Int
        get() = activeMounts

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
            releaseEngine()
            throw t
        }
        val composition = Composition(BirchApplier(root), acquired.recomposer)
        try {
            composition.setContent {
                CompositionLocalProvider(
                    LocalWidgetFactory provides widgetFactory,
                    LocalBirchRoot provides root,
                    LocalDeviceTheme provides deviceTheme.value,
                ) {
                    content()
                }
            }
        } catch (t: Throwable) {
            try {
                try {
                    composition.dispose()
                } finally {
                    root.clearChildren()
                }
            } finally {
                try {
                    onDispose?.invoke()
                } finally {
                    try {
                        releaseEngine()
                    } finally {
                        // Flush GlobalSnapshot.modified so failed-mount teardown does not retain cleared nodes.
                        Snapshot.sendApplyNotifications()
                    }
                }
            }
            throw t
        }
        return MountImpl(
            runtime = this,
            rootNode = root,
            composition = composition,
            onDisposeHook = onDispose,
        )
    }

    private fun acquireEngine(): EngineState {
        val current = engine
        if (current != null) {
            activeMounts++
            return current
        }
        onStart?.invoke()
        val errorHandler = birchCoroutineExceptionHandler(onError)
        val scope = CoroutineScope(
            SupervisorJob() + mainDispatcher + frameClock + errorHandler + CoroutineName("birch-runtime"),
        )
        val notifications = startGlobalSnapshotNotifications(scope)
        val devObserver = BirchDevTools.installObserver()
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        val created = EngineState(
            scope = scope,
            recomposer = recomposer,
            notifications = notifications,
            devObserver = devObserver,
        )
        engine = created
        activeMounts = 1
        return created
    }

    // Cleanup is intentionally nested try/finally; runCatching would swallow cancellation and change exception precedence.
    private fun releaseEngine() {
        if (activeMounts <= 0) return
        activeMounts--
        if (activeMounts > 0) return
        val current = engine ?: return
        engine = null
        try {
            current.notifications.dispose()
        } finally {
            try {
                current.devObserver.dispose()
            } finally {
                try {
                    current.recomposer.cancel()
                } finally {
                    try {
                        current.scope.cancel()
                    } finally {
                        onStop?.invoke()
                    }
                }
            }
        }
    }

    private class MountImpl(
        private val runtime: BirchRuntime,
        override val rootNode: BirchRootNode,
        private val composition: Composition,
        private val onDisposeHook: (() -> Unit)?,
    ) : BirchMount {
        private val disposed = AtomicBoolean(false)

        override fun dispose() {
            if (disposed.exchange(true)) return
            try {
                try {
                    composition.dispose()
                } finally {
                    rootNode.clearChildren()
                }
            } finally {
                try {
                    onDisposeHook?.invoke()
                } finally {
                    try {
                        runtime.releaseEngine()
                    } finally {
                        // Flush GlobalSnapshot.modified after teardown clears snapshot-backed _children/NodeProps;
                        // when active mounts drop to zero the observer/scope are cancelled, so unflushed
                        // StateRecords otherwise keep the disposed subtree strongly rooted in the global snapshot.
                        Snapshot.sendApplyNotifications()
                    }
                }
            }
        }
    }
}
