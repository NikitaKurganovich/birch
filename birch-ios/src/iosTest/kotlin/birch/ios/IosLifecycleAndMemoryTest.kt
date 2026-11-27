@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import birch.core.BirchApplier
import birch.core.BirchComposable
import birch.core.BirchNode
import birch.core.LocalBirchRoot
import birch.core.LocalWidgetFactory
import birch.core.WidgetFactory
import birch.core.lazy.LazyColumn
import birch.core.lazy.LazyListState
import birch.core.lazy.items
import birch.core.startGlobalSnapshotNotifications
import birch.core.ui.Arrangement
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.scale
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.ios.swiftui.SwiftUIBridge
import birch.ios.swiftui.SwiftUIButtonPeer
import birch.ios.swiftui.SwiftUIKitWidgetFactory
import birch.ios.swiftui.SwiftUINode
import birch.ios.swiftui.SwiftUIPeerOwner
import kotlinx.cinterop.cValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGRect
import platform.UIKit.UIView
import kotlin.coroutines.resume
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class IosTestClock : MonotonicFrameClock {
    private val waiters = mutableListOf<(Long) -> Unit>()
    private var nowNanos = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        var result: Result<R>? = null
        suspendCancellableCoroutine<Unit> { cont ->
            waiters += { frameTime ->
                result = runCatching { onFrame(frameTime) }
                cont.resume(Unit)
            }
        }
        return result!!.getOrThrow()
    }

    fun pumpFrames(maxFrames: Int = 16, stepNanos: Long = 16_000_000L): Int {
        var count = 0
        while (count < maxFrames && waiters.isNotEmpty()) {
            nowNanos += stepNanos
            val batch = waiters.toList()
            waiters.clear()
            batch.forEach { it(nowNanos) }
            count++
        }
        return count
    }
}

private class IosTestHarness(val factory: WidgetFactory) {
    val clock = IosTestClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    val root = factory.root()
    private val applier = BirchApplier(root)
    private val composition = Composition(applier, recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides root,
            ) {
                content()
            }
        }
    }

    fun pump(maxFrames: Int = 16): Int = clock.pumpFrames(maxFrames)

    fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            applier.clear()
            (root as? UIKitPeer)?.disposePeer()
            (root as? SwiftUIPeerOwner)?.disposePeer()
            Snapshot.sendApplyNotifications()
        }
    }
}

private class RecordingSwiftUIBridge : SwiftUIBridge {
    val container = UIView(frame = cValue<CGRect> {})
    val created = mutableListOf<SwiftUINode>()
    val ops = mutableListOf<String>()

    override fun rootContainerView(): UIView = container
    override fun didCreate(node: SwiftUINode) {
        created += node
        ops += "create"
    }
    override fun didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int) {
        ops += "attach@$index"
    }
    override fun didRemoveChildren(parent: SwiftUINode, index: Int, count: Int) {
        ops += "remove@$index:$count"
    }
    override fun didMoveChildren(parent: SwiftUINode, from: Int, to: Int, count: Int) {
        ops += "move@$from>$to:$count"
    }
    override fun didUpdate(node: SwiftUINode) {
        ops += "update"
    }
}

class IosLifecycleAndMemoryTest {

    private fun clobberStack(): Long {
        val buf = LongArray(256) { it.toLong() }
        return buf.sum()
    }

    private fun awaitCollected(refs: List<WeakReference<*>>, label: String) {
        repeat(8) {
            GC.collect()
            if (refs.all { it.get() == null }) return
        }
        val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
        assertEquals(
            0,
            aliveIndices.size,
            "$label: expected all WeakReferences to be collected, alive indices=$aliveIndices",
        )
    }

    @Test
    fun uikitTreeMutationsClosureFreshnessExtremePropsAndDisposalZeroLeaks() {
        IosNativeTracker.resetForTest()
        val harness = IosTestHarness(UIKitWidgetFactory(UIKitSlotRegistry()))
        try {
            var items by mutableStateOf(listOf("A", "B", "C", "D"))
            var showLeft by mutableStateOf(true)
            var count by mutableStateOf(0)
            var observed = -1

            harness.setContent {
                Column(arrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in items) {
                        key(item) { Text(item) }
                    }
                    Button(onClick = { observed = count }) {
                        Text("Tap $count")
                    }
                    if (showLeft) {
                        Row { Text("Left") }
                    } else {
                        Spacer(Modifier.size(8.dp, 8.dp))
                    }
                }
            }

            val col = harness.root.childAt(0) as UIKitColumnNode
            val nodeA = col.childAt(0) as UIKitTextNode
            val nodeB = col.childAt(1) as UIKitTextNode
            val nodeC = col.childAt(2) as UIKitTextNode
            val nodeD = col.childAt(3) as UIKitTextNode
            val btn = col.childAt(4) as UIKitButtonNode

            // Reorder [A, B, C, D] -> [D, B, A, C]
            items = listOf("D", "B", "A", "C")
            assertEquals(1, harness.pump())
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(2))
            assertSame(nodeC, col.childAt(3))

            // Middle insert + boundary removals
            items = listOf("D", "B", "X", "A", "C")
            assertEquals(1, harness.pump())
            val nodeX = col.childAt(2) as UIKitTextNode

            items = listOf("B", "X", "A", "C")
            assertEquals(1, harness.pump())
            assertTrue(nodeD.isDisposed)
            assertEquals(1, nodeD.disposeCount)

            items = listOf("B", "A", "C")
            assertEquals(1, harness.pump())
            assertTrue(nodeX.isDisposed)

            items = listOf("B", "A")
            assertEquals(1, harness.pump())
            assertTrue(nodeC.isDisposed)
            assertFalse(nodeA.isDisposed)

            // Conditional cycles
            repeat(6) {
                showLeft = !showLeft
                assertEquals(1, harness.pump())
            }

            // Closure freshness: count 0 -> 1 -> 2
            count = 1
            assertEquals(1, harness.pump())
            count = 2
            assertEquals(1, harness.pump())
            btn.tapSink.tap()
            assertEquals(2, observed)

            // Dispose and verify double dispose + disconnected tap
            harness.dispose()
            btn.disposePeer()
            btn.tapSink.tap()
            assertEquals(2, observed)
            assertEquals(1, btn.disposeCount)
            assertEquals(0, IosNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }

        // Extreme props & LazyColumn on UIKit (must not throw Obj-C NSInvalidArgumentException)
        val fuzzHarness = IosTestHarness(UIKitWidgetFactory(UIKitSlotRegistry()))
        try {
            val huge = "I".repeat(12_000)
            fuzzHarness.setContent {
                Column(
                    modifier = Modifier.padding((-12).dp).grow(1f).scale(Float.NaN),
                    arrangement = Arrangement.spacedBy(Dp(Float.NaN)),
                ) {
                    Text(huge, modifier = Modifier.size(0.dp, Dp(Float.POSITIVE_INFINITY)))
                    Spacer(Modifier.size(Int.MAX_VALUE.toFloat().dp, (-1).dp))
                    LazyColumn(
                        state = LazyListState(),
                        modifier = Modifier.size(300.dp, 200.dp),
                    ) {
                        items(25, key = { it }) { idx -> Text("Row $idx") }
                    }
                }
            }
            fuzzHarness.dispose()
            assertEquals(0, IosNativeTracker.activeCount)
        } finally {
            fuzzHarness.dispose()
        }
    }

    @Test
    fun swiftuiBridgeTreeOpsClosureFreshnessAndIdempotentDisposal() {
        IosNativeTracker.resetForTest()
        val bridge = RecordingSwiftUIBridge()
        val harness = IosTestHarness(SwiftUIKitWidgetFactory(bridge))
        try {
            var count by mutableStateOf(0)
            var observed = -1
            var items by mutableStateOf(listOf("1", "2", "3"))

            harness.setContent {
                Column {
                    for (item in items) {
                        key(item) { Text(item) }
                    }
                    Button(onClick = { observed = count }) {
                        Text("SwiftUI $count")
                    }
                }
            }

            val col = harness.root.childAt(0)
            val btn = col.childAt(3) as SwiftUIButtonPeer
            items = listOf("3", "1", "2")
            assertEquals(1, harness.pump())
            assertTrue(bridge.ops.any { it.startsWith("move@") })

            count = 1
            assertEquals(1, harness.pump())
            count = 2
            assertEquals(1, harness.pump())
            btn.swift.performClick()
            assertEquals(2, observed)

            harness.dispose()
            btn.disposePeer()
            btn.swift.performClick()
            assertEquals(2, observed)
            assertEquals(1, btn.disposeCount)
            assertEquals(0, IosNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }
    }

    private fun mountUIKitAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val harness = IosTestHarness(UIKitWidgetFactory(UIKitSlotRegistry()))
        harness.setContent {
            Column {
                Row {
                    Button(onClick = {}) { Text("Weak UIKit") }
                    Host(spec = "uikit-slot")
                }
                LazyColumn(modifier = Modifier.size(200.dp, 120.dp)) {
                    items(6, key = { it }) { Text("Item $it") }
                }
            }
        }
        val col = harness.root.childAt(0)
        val row = col.childAt(0)
        val btn = row.childAt(0)
        val txt = btn.childAt(0)
        val host = row.childAt(1)
        val lazy = col.childAt(1)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(row),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference(host),
            WeakReference(lazy),
        )
        harness.dispose()
        return refs
    }

    private fun mountSwiftUiAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val harness = IosTestHarness(SwiftUIKitWidgetFactory(RecordingSwiftUIBridge()))
        harness.setContent {
            Column {
                Button(onClick = {}) { Text("Weak SwiftUI") }
            }
        }
        val col = harness.root.childAt(0)
        val btn = col.childAt(0)
        val txt = btn.childAt(0)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(btn),
            WeakReference(txt),
        )
        harness.dispose()
        return refs
    }

    @Test
    fun unmountedAndDisposedIosNodesAreGarbageCollectedWithZeroTrackerLeaks() {
        IosNativeTracker.resetForTest()
        val uikitRefs = mountUIKitAndDisposeWeakRefs()
        clobberStack()
        awaitCollected(uikitRefs, "UIKit root dispose")

        val swiftuiRefs = mountSwiftUiAndDisposeWeakRefs()
        clobberStack()
        awaitCollected(swiftuiRefs, "SwiftUI root dispose")

        assertEquals(0, IosNativeTracker.activeCount)
    }
}
