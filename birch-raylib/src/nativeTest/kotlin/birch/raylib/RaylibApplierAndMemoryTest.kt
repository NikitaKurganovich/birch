@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.raylib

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
import birch.core.BirchTextNode
import birch.core.LocalBirchRoot
import birch.core.LocalWidgetFactory
import birch.core.lazy.LazyColumn
import birch.core.lazy.LazyListState
import birch.core.lazy.items
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutSize
import birch.core.startGlobalSnapshotNotifications
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.interop.BirchScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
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

private class RaylibTestClock : MonotonicFrameClock {
    private val waiters = mutableListOf<(Long) -> Unit>()
    private var nowNanos = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        var result: Result<R>? = null
        suspendCancellableCoroutine<Unit> { cont ->
            waiters += { frameNanos ->
                result = runCatching { onFrame(frameNanos) }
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

private class RaylibTestHarness {
    val slotRegistry = RaylibSlotRegistry()
    val factory = RaylibWidgetFactory(slotRegistry)
    val clock = RaylibTestClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    val root = factory.root() as RaylibRootNode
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
            root.dispose()
            Snapshot.sendApplyNotifications()
        }
    }
}

private val fakeRaylibMeasurer = object : LayoutMeasurer {
    override fun measureText(node: BirchTextNode): LayoutSize =
        LayoutSize(width = (node.text.length * 8).toFloat().coerceAtMost(2000f), height = 20f)
}

class RaylibApplierAndMemoryTest {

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
    fun dynamicListReorderMiddleInsertRemovalsAndConditionalsPreserveSceneGraph() {
        RaylibNativeTracker.resetForTest()
        val harness = RaylibTestHarness()
        try {
            var items by mutableStateOf(listOf("A", "B", "C", "D"))
            var showLeft by mutableStateOf(true)

            harness.setContent {
                Column {
                    for (item in items) {
                        key(item) { Text(item) }
                    }
                    if (showLeft) {
                        Row { Text("Left") }
                    } else {
                        Button(onClick = {}) { Text("Right") }
                    }
                }
            }

            val col = harness.root.childAt(0) as RaylibColumnNode
            val nodeA = col.childAt(0) as RaylibTextNode
            val nodeB = col.childAt(1) as RaylibTextNode
            val nodeC = col.childAt(2) as RaylibTextNode
            val nodeD = col.childAt(3) as RaylibTextNode

            // [A, B, C, D] -> [D, B, A, C]
            items = listOf("D", "B", "A", "C")
            assertEquals(1, harness.pump())
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(2))
            assertSame(nodeC, col.childAt(3))

            // Middle insert -> [D, B, X, A, C]
            items = listOf("D", "B", "X", "A", "C")
            assertEquals(1, harness.pump())
            val nodeX = col.childAt(2) as RaylibTextNode
            assertEquals("X", nodeX.text)

            // Boundary removals: start, middle, end
            items = listOf("B", "X", "A", "C")
            assertEquals(1, harness.pump())
            assertTrue(nodeD.isDisposed)
            assertEquals(1, nodeD.disposeCount)

            items = listOf("B", "A", "C")
            assertEquals(1, harness.pump())
            assertTrue(nodeX.isDisposed)
            assertEquals(1, nodeX.disposeCount)

            items = listOf("B", "A")
            assertEquals(1, harness.pump())
            assertTrue(nodeC.isDisposed)
            assertFalse(nodeA.isDisposed)
            assertFalse(nodeB.isDisposed)

            // 6 conditional toggle cycles
            repeat(6) {
                showLeft = !showLeft
                assertEquals(1, harness.pump())
                assertEquals(3, col.childCount)
            }

            // Double dispose idempotency
            nodeA.dispose()
            nodeA.dispose()
            assertEquals(1, nodeA.disposeCount)

            harness.dispose()
            assertTrue(col.isDisposed)
            assertEquals(1, col.disposeCount)
            assertEquals(0, RaylibNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun staleButtonClosuresAndSurfacesAndFontRefcountingStayBalanced() {
        RaylibNativeTracker.resetForTest()
        val harness = RaylibTestHarness()
        try {
            var count by mutableStateOf(0)
            var observed = -1

            harness.setContent {
                Column(modifier = Modifier.size(320.dp, 240.dp)) {
                    Button(onClick = { observed = count }) {
                        Text("Tap $count")
                    }
                }
            }

            val col = harness.root.childAt(0) as RaylibColumnNode
            val btn = col.childAt(0) as RaylibButtonNode

            count = 1
            assertEquals(1, harness.pump())
            count = 2
            assertEquals(1, harness.pump())
            assertSame(btn, col.childAt(0))

            runLayout(harness.root, 320f, 240f, measurer = fakeRaylibMeasurer)
            val centerX = btn.bounds.x + btn.bounds.width / 2f
            val centerY = btn.bounds.y + btn.bounds.height / 2f
            assertTrue(dispatchClick(harness.root, centerX, centerY))
            assertEquals(2, observed)

            harness.dispose()
            // Disconnected button must not deliver clicks after disposal.
            assertFalse(dispatchClick(btn, centerX, centerY))
            assertEquals(2, observed)
            assertEquals(0, RaylibNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }

        // Direct BirchFonts refcounting balance
        assertEquals(0, BirchFonts.activeRefCount)
        BirchFonts.acquire()
        BirchFonts.acquire()
        assertEquals(2, BirchFonts.activeRefCount)
        BirchFonts.release()
        assertEquals(1, BirchFonts.activeRefCount)
        BirchFonts.release()
        assertEquals(0, BirchFonts.activeRefCount)

        // Shared BirchRaylibRuntime font refcount across multiple surfaces + screen prop updates
        data class Props(val title: String, val step: Int)
        var lastPing = -1

        val screen = BirchScreen<Props, (Int) -> Unit>("raylib-test") { props, onPing ->
            Column(modifier = Modifier.size(400.dp, 300.dp)) {
                Button(onClick = { onPing(props.step) }) {
                    Text(props.title)
                }
                Host(spec = "raylib-slot")
            }
        }

        val s1 = BirchRaylib.createSurface(screen, Props("First", 1), events = { lastPing = it })
        val s2 = BirchRaylib.createSurface(screen, Props("Second", 10), events = { lastPing = it })
        try {
            assertEquals(1, BirchFonts.activeRefCount)
            s1.update(Props("Updated", 42))
            s1.tick(16_000_000L)
            s1.tick(32_000_000L)
            runLayout(s1.rootNodeForTest, 400f, 300f, measurer = fakeRaylibMeasurer)
            val btn1 = s1.rootNodeForTest.childAt(0).childAt(0) as RaylibButtonNode
            assertTrue(dispatchClick(s1.rootNodeForTest, btn1.bounds.x + 4f, btn1.bounds.y + 4f))
            assertEquals(42, lastPing)

            s1.dispose()
            s1.dispose() // idempotent double dispose
            assertEquals(1, BirchFonts.activeRefCount)

            s2.dispose()
            assertEquals(0, BirchFonts.activeRefCount)
            assertEquals(0, RaylibNativeTracker.activeCount)
        } finally {
            s1.dispose()
            s2.dispose()
        }
    }

    @Test
    fun extremeConstraintsNanAnd10kStringsExecuteHeadlesslyWithinBounds() {
        RaylibNativeTracker.resetForTest()
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 0f, 0f), Dp(Float.NaN)))
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(-20f)))
        assertTrue(roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(Float.POSITIVE_INFINITY)) in 0f..1f)
        cColor(Color(0xFF112233u), alphaMultiplier = Float.NaN)
        cColor(Color(0xFF112233u), alphaMultiplier = 5f)

        val harness = RaylibTestHarness()
        try {
            val huge = "R".repeat(12_000)
            var flip by mutableStateOf(true)
            harness.setContent {
                Column(
                    modifier = Modifier.padding(if (flip) (-10).dp else Dp(Float.NaN)).grow(1f),
                    arrangement = Arrangement.spacedBy(if (flip) (-4).dp else Dp(Float.POSITIVE_INFINITY)),
                ) {
                    Text(
                        text = if (flip) huge else "",
                        modifier = Modifier.size(if (flip) 0.dp else Int.MAX_VALUE.toFloat().dp, 1.dp),
                    )
                    Spacer(Modifier.size(Dp(Float.NaN), 0.dp))
                    LazyColumn(
                        state = LazyListState(),
                        modifier = Modifier.size(400.dp, 200.dp),
                    ) {
                        items(40, key = { it }) { idx -> Text("Item $idx") }
                    }
                }
            }

            runLayout(harness.root, 0f, 0f, measurer = fakeRaylibMeasurer)
            runLayout(harness.root, -100f, Float.NaN, measurer = fakeRaylibMeasurer)
            flip = false
            assertEquals(1, harness.pump())
            runLayout(harness.root, Int.MAX_VALUE.toFloat(), 1f, measurer = fakeRaylibMeasurer)

            val rootBounds = harness.root.bounds
            assertTrue(rootBounds.width.isFinite() && rootBounds.height.isFinite())
            harness.dispose()
            assertEquals(0, RaylibNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }
    }

    private fun mountConditionalAndUnmount(harness: RaylibTestHarness): List<WeakReference<BirchNode>> {
        var visible by mutableStateOf(true)
        harness.setContent {
            Column {
                if (visible) {
                    Row {
                        Button(onClick = {}) { Text("Transient Raylib") }
                        Host(spec = "transient-slot")
                    }
                }
            }
        }
        val col = harness.root.childAt(0)
        val row = col.childAt(0)
        val btn = row.childAt(0)
        val txt = btn.childAt(0)
        val host = row.childAt(1)
        val refs = listOf(WeakReference(row), WeakReference(btn), WeakReference(txt), WeakReference(host))

        visible = false
        assertEquals(1, harness.pump())
        assertTrue((row as RaylibSceneNode).isDisposed)
        assertTrue((btn as RaylibSceneNode).isDisposed)
        assertTrue((txt as RaylibSceneNode).isDisposed)
        assertTrue((host as RaylibSceneNode).isDisposed)
        return refs
    }

    private fun clobberStack(): Long {
        val buf = LongArray(256) { it.toLong() }
        return buf.sum()
    }

    private fun mountSurfaceAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val harness = RaylibTestHarness()
        harness.setContent {
            Column {
                Button(onClick = {}) { Text("Owned") }
                LazyColumn(modifier = Modifier.size(200.dp, 100.dp)) {
                    items(8, key = { it }) { Text("Lazy $it") }
                }
            }
        }
        val col = harness.root.childAt(0)
        val btn = col.childAt(0)
        val txt = btn.childAt(0)
        val lazy = col.childAt(1) as RaylibLazyListNode
        runLayout(harness.root, 200f, 150f, measurer = fakeRaylibMeasurer)
        val refs = listOf<WeakReference<BirchNode>>(
            WeakReference<BirchNode>(harness.root),
            WeakReference(col),
            WeakReference(btn),
            WeakReference(txt),
            WeakReference<BirchNode>(lazy),
        )
        harness.dispose()
        return refs
    }

    @Test
    fun unmountedNodesAndDisposedHarnessesAreGarbageCollectedWithZeroTrackerLeaks() {
        RaylibNativeTracker.resetForTest()
        val harness = RaylibTestHarness()
        try {
            val subRefs = mountConditionalAndUnmount(harness)
            clobberStack()
            awaitCollected(subRefs, "Raylib conditional unmount")
            harness.dispose()
            assertEquals(0, RaylibNativeTracker.activeCount)

            val fullRefs = mountSurfaceAndDisposeWeakRefs()
            clobberStack()
            awaitCollected(fullRefs, "Raylib full harness dispose")
            assertEquals(0, RaylibNativeTracker.activeNodes)
            assertEquals(0, RaylibNativeTracker.activeFontRefs)
            assertEquals(0, RaylibNativeTracker.activeCount)
        } finally {
            harness.dispose()
        }
    }
}
