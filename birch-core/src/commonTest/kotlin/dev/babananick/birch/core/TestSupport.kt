package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Deterministic frame clock for tests: recomposition resumes on [sendFrame]. */
public class ManualFrameClock : MonotonicFrameClock {
    private val channel = Channel<Long>(Channel.UNLIMITED)

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(channel.receive())

    public suspend fun sendFrame(nanos: Long = 0L) {
        channel.send(nanos)
    }
}

/**
 * Synchronous [FramePulseClock] for deterministic frame-budget verification
 * across all KMP targets (JVM, Native, JS, WasmJS).
 */
public class BudgetFrameClock : FramePulseClock() {
    private var frameCounter = 0L

    public val hasPendingWaiter: Boolean
        get() = hasWaiters

    public fun pulseNextFrame(stepNanos: Long = 16_000_000L) {
        frameCounter += stepNanos
        pulse(frameCounter)
    }
}

public class TestLazyListNode : BirchLazyListNode() {
    public val attachedKeys: MutableList<Any> = mutableListOf()
    public val detachedKeys: MutableList<Any> = mutableListOf()
    public val disposedKeys: MutableList<Any> = mutableListOf()

    override fun onSlotAttached(slot: LazyItemSlot) {
        attachedKeys += slot.key
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        detachedKeys += slot.key
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        disposedKeys += slot.key
    }
}

public class TestWidgetFactory : WidgetFactory {
    override fun createLazyList(): BirchLazyListNode = TestLazyListNode()
}

/** Column node that records container hook invocations. */
public class RecordingColumnNode : BirchNode(BirchNodeKind.Column) {
    public val log: MutableList<String> = mutableListOf()

    override fun onInserted() { log += "inserted" }
    override fun onRemoved() { log += "removed" }
    override fun onChildInserted(index: Int, child: BirchNode) { log += "insert@$index" }
    override fun onChildrenRemoved(index: Int, count: Int, removed: List<BirchNode>) { log += "remove@$index:$count" }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) { log += "move@$from>$to:$count" }
    override fun onUpdated(changedMask: Int) { log += "updated" }
}

/**
 * Shared recording fake backend for verifying minimal tree mutations, closure freshness,
 * deterministic bottom-up disposal, and zero leaked native handles in `commonTest`.
 */
public class RecordingFakeBackend {
    public val ops: MutableList<String> = mutableListOf()
    public val disposalOrder: MutableList<String> = mutableListOf()
    public var activeNativeHandles: Int = 0
    public var totalDisposals: Int = 0
    private var nextTagId: Int = 1

    internal fun nextTag(kind: String): String = "$kind#${nextTagId++}"

    public fun clearOps() {
        ops.clear()
    }
}

public interface RecordingBirchNode {
    public val tag: String
    public val isDisposed: Boolean
    public val disposeCount: Int
    public val listenersConnected: Boolean
    public fun dispose()
}

public class RecordingPeer(
    private val backend: RecordingFakeBackend,
    kindLabel: String,
    initialListenersConnected: Boolean = false,
    private val onDisposeExtra: ((BirchNode?) -> Unit)? = null,
) : BirchPeer, RecordingBirchNode {
    override val tag: String = backend.nextTag(kindLabel)
    override var isDisposed: Boolean = false
        private set
    override var disposeCount: Int = 0
        private set
    override var listenersConnected: Boolean = initialListenersConnected
        private set
    public val updatedMasks: MutableList<Int> = mutableListOf()
    private var boundNode: BirchNode? = null

    init {
        backend.activeNativeHandles++
    }

    override fun onInserted(node: BirchNode) {
        boundNode = node
        backend.ops += "attach:$tag"
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        boundNode = node
        updatedMasks += changedMask
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        val childTag = (child.peer as? RecordingBirchNode)?.tag ?: child.kind.name
        backend.ops += "insert:$tag@$index->$childTag"
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        backend.ops += "remove:$tag@$index:$count"
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        backend.ops += "move:$tag@$from>$to:$count"
    }

    override fun onRemoved(node: BirchNode) {
        boundNode = node
        dispose()
    }

    override fun dispose() {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        listenersConnected = false
        backend.activeNativeHandles--
        backend.totalDisposals++
        backend.disposalOrder += tag
        onDisposeExtra?.invoke(boundNode)
    }
}

public val BirchNode.recording: RecordingPeer get() = peer as RecordingPeer
public val BirchNode.recordingOrNull: RecordingPeer? get() = peer as? RecordingPeer

public fun BirchNode.simulateNativeClick(): Boolean {
    val rec = peer as? RecordingPeer ?: return false
    if (rec.isDisposed || !rec.listenersConnected || !enabled) return false
    onClick?.invoke()
    return true
}

public class RecordingLazyListFake(
    private val backend: RecordingFakeBackend,
) : BirchLazyListNode(
    RecordingPeer(backend, "LazyList"),
) {
    override fun createSlotNode(): BirchLazySlotNode =
        BirchLazySlotNode(RecordingPeer(backend, "LazySlot"))

    override fun onSlotDisposed(slot: LazyItemSlot) {
        slot.root.recordingOrNull?.dispose()
    }

    override fun onRemoved() {
        recording.dispose()
        super.onRemoved()
    }
}

public open class RecordingWidgetFactory(
    public val backend: RecordingFakeBackend = RecordingFakeBackend(),
) : WidgetFactory {
    override fun createPeer(kind: BirchNodeKind): BirchPeer? = when (kind) {
        BirchNodeKind.FlowRow, BirchNodeKind.FlowColumn, BirchNodeKind.Layout,
        BirchNodeKind.Dialog, BirchNodeKind.BottomSheet, BirchNodeKind.Popup,
        BirchNodeKind.Image -> null
        BirchNodeKind.Button -> RecordingPeer(backend, "Button", initialListenersConnected = true) { it?.onClick = null }
        BirchNodeKind.Switch -> RecordingPeer(backend, "Switch", initialListenersConnected = true) { it?.onCheckedChange = null }
        BirchNodeKind.Checkbox -> RecordingPeer(backend, "Checkbox", initialListenersConnected = true) { it?.onCheckedChange = null }
        BirchNodeKind.RadioButton -> RecordingPeer(backend, "RadioButton", initialListenersConnected = true) { it?.onClick = null }
        BirchNodeKind.Host -> RecordingPeer(backend, "Host", initialListenersConnected = true) { it?.spec = null }
        else -> RecordingPeer(backend, kind.name)
    }

    override fun createLazyList(): BirchLazyListNode = RecordingLazyListFake(backend)
}

/**
 * Harness managing a standalone composition over [RecordingWidgetFactory] with
 * deterministic frame pumping and a strict recomposition frame cap.
 */
public class RecompositionBudgetHarness(
    public val backend: RecordingFakeBackend = RecordingFakeBackend(),
    public val clock: BudgetFrameClock = BudgetFrameClock(),
    customFactory: WidgetFactory? = null,
    public val provideLocals: Boolean = true,
) {
    public val factory: WidgetFactory = customFactory ?: RecordingWidgetFactory(backend)
    public val root: BirchRootNode = factory.createRoot()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val composition = Composition(BirchApplier(root), recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    public fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            if (provideLocals) {
                CompositionLocalProvider(
                    LocalWidgetFactory provides factory,
                    LocalBirchRoot provides root,
                ) {
                    content()
                }
            } else {
                content()
            }
        }
    }

    public fun sendFrame() {
        clock.pulseNextFrame()
    }

    public fun pumpFrames(maxFrames: Int = 10): Int {
        var count = 0
        while (clock.hasPendingWaiter) {
            if (count >= maxFrames) {
                throw AssertionError(
                    "Recomposition exceeded frame budget of $maxFrames frames (possible infinite recomposition loop)",
                )
            }
            clock.pulseNextFrame()
            count++
        }
        return count
    }

    public fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            root.clearChildren()
            root.onRemoved()
        }
    }
}
