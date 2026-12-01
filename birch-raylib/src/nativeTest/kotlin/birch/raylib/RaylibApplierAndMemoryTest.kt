@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package birch.raylib

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutSize
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.LazyColumn
import birch.core.lazy.items
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Text
import birch.interop.BirchScreen
import birch.interop.mountScreen
import birch.test.RendererContractHarness
import birch.test.RendererContractTest
import birch.test.StandaloneRendererHarness
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val fakeRaylibMeasurer = object : LayoutMeasurer {
    override fun measureText(node: BirchTextNode): LayoutSize =
        LayoutSize(width = (node.text.length * 8).toFloat().coerceAtMost(2000f), height = 20f)
}

/**
 * Test-only [WidgetFactory] wrapper recording created [RaylibSceneNode]s so teardown checks
 * happen purely in `nativeTest` without any tracking code in production `nativeMain`.
 */
private class TrackingRaylibWidgetFactory(
    private val delegate: RaylibWidgetFactory,
) : WidgetFactory {
    // Store WeakReferences so the test factory never pins conditionally unmounted nodes in memory.
    private val tracked = mutableListOf<WeakReference<RaylibSceneNode>>()

    private fun <T> track(node: T): T where T : BirchNode, T : RaylibSceneNode {
        tracked.add(WeakReference(node))
        return node
    }

    override fun root(): BirchRootNode = track(delegate.rootNode)
    override fun box(): BirchBoxNode = track(delegate.box() as RaylibBoxNode)
    override fun column(): BirchColumnNode = track(delegate.column() as RaylibColumnNode)
    override fun row(): BirchRowNode = track(delegate.row() as RaylibRowNode)
    override fun scrollColumn(): BirchScrollNode = track(delegate.scrollColumn() as RaylibScrollNode)
    override fun lazyList(): BirchLazyListNode = track(delegate.lazyList() as RaylibLazyListNode)
    override fun text(): BirchTextNode = track(delegate.text() as RaylibTextNode)
    override fun button(): BirchButtonNode = track(delegate.button() as RaylibButtonNode)
    override fun switch(): BirchSwitchNode = track(delegate.switch() as RaylibSwitchNode)
    override fun checkbox(): BirchCheckboxNode = track(delegate.checkbox() as RaylibCheckboxNode)
    override fun radioButton(): BirchRadioButtonNode = track(delegate.radioButton() as RaylibRadioButtonNode)
    override fun spacer(): BirchSpacerNode = track(delegate.spacer() as RaylibSpacerNode)
    override fun host(): BirchHostNode = track(delegate.host() as RaylibHostNode)
    override fun image(): birch.core.image.BirchImageNode = track(delegate.image() as RaylibImageNode)

    fun verifyAllDisposed() {
        for (ref in tracked) {
            val node = ref.get() ?: continue
            assertTrue(node.isDisposed, "Expected Raylib node to be disposed on teardown")
        }
        tracked.clear()
    }
}

class RaylibApplierAndMemoryTest : RendererContractTest() {

    override fun createHarness(): RendererContractHarness {
        val registry = RaylibSlotRegistry()
        val rawFactory = RaylibWidgetFactory(registry)
        val trackingFactory = TrackingRaylibWidgetFactory(rawFactory)
        return StandaloneRendererHarness(
            factory = trackingFactory,
            onClickButton = { btn ->
                val rBtn = btn as RaylibButtonNode
                val rootNode = trackingFactory.root()
                if (rBtn.isDisposed) {
                    val cx = rBtn.bounds.x + rBtn.bounds.width / 2f
                    val cy = rBtn.bounds.y + rBtn.bounds.height / 2f
                    assertFalse(dispatchClick(rBtn, cx, cy))
                } else {
                    runLayout(rootNode, 400f, 300f, measurer = fakeRaylibMeasurer)
                    val cx = rBtn.bounds.x + rBtn.bounds.width / 2f
                    val cy = rBtn.bounds.y + rBtn.bounds.height / 2f
                    assertTrue(dispatchClick(rootNode, cx, cy))
                }
            },
            nodeDisposedState = { (it as? RaylibSceneNode)?.isDisposed },
            extraDisposeNode = { (it as? RaylibSceneNode)?.dispose() },
            detachedVerifier = { node ->
                assertTrue((node as RaylibSceneNode).isDisposed)
            },
            extremeLayoutHook = { root ->
                runLayout(root, 0f, 0f, measurer = fakeRaylibMeasurer)
                runLayout(root, -100f, Float.NaN, measurer = fakeRaylibMeasurer)
                runLayout(root, Int.MAX_VALUE.toFloat(), 1f, measurer = fakeRaylibMeasurer)
                val b = (root as RaylibSceneNode).bounds
                assertTrue(b.width.isFinite() && b.height.isFinite())
            },
            onDisposeRoot = { (it as RaylibRootNode).dispose() },
            afterDisposeHook = { trackingFactory.verifyAllDisposed() },
        )
    }

    private fun awaitCollectedSinglePass(refs: List<WeakReference<*>>, label: String) {
        GC.collect()
        val aliveIndices = refs.mapIndexedNotNull { idx, r -> if (r.get() != null) idx else null }
        assertEquals(
            0,
            aliveIndices.size,
            "$label: expected all WeakReferences to be collected in single GC pass, alive indices=$aliveIndices",
        )
    }

    @Test
    fun raylibSurfacesAndFontRefcountingBalanceWithoutTestOnlyProperties() {
        // Direct BirchFonts acquire/release balance (including underflow release guard without a GL context).
        BirchFonts.acquire()
        BirchFonts.acquire()
        BirchFonts.release()
        BirchFonts.release()
        BirchFonts.release()

        // Shared BirchRaylibRuntime mount lifecycle drives BirchFonts.acquire() / BirchFonts.release().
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

        assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        val s1 = BirchRaylib.createSurface(screen, Props("First", 1), events = { lastPing = it })
        val s2 = BirchRaylib.createSurface(screen, Props("Second", 10), events = { lastPing = it })
        try {
            assertEquals(2, BirchRaylibRuntime.runtime.activeMountCount)
            s1.update(Props("Updated", 42))
            s1.tick(16_000_000L)
            s1.tick(32_000_000L)

            s1.dispose()
            s1.dispose() // idempotent double dispose
            assertEquals(1, BirchRaylibRuntime.runtime.activeMountCount)

            s2.dispose()
            assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        } finally {
            s1.dispose()
            s2.dispose()
        }

        // Exercise mounted screen layout & click dispatch directly through test factory without rootNodeForTest.
        val registry = RaylibSlotRegistry()
        val trackingFactory = TrackingRaylibWidgetFactory(RaylibWidgetFactory(registry))
        val mounted = BirchRaylibRuntime.runtime.mountScreen(
            screen = screen,
            widgetFactory = trackingFactory,
            initialProps = Props("Direct", 99),
            events = { lastPing = it },
            onDispose = {
                trackingFactory.root().onRemoved()
                registry.clear()
            },
        )
        try {
            assertEquals(1, BirchRaylibRuntime.runtime.activeMountCount)
            mounted.handle.update(Props("Clicked", 99))
            BirchRaylibRuntime.clock.tick(48_000_000L)
            runLayout(mounted.mount.rootNode, 400f, 300f, measurer = fakeRaylibMeasurer)
            val btn = mounted.mount.rootNode.childAt(0).childAt(0) as RaylibButtonNode
            assertTrue(dispatchClick(mounted.mount.rootNode, btn.bounds.x + 4f, btn.bounds.y + 4f))
            assertEquals(99, lastPing)
            mounted.handle.dispose()
            trackingFactory.verifyAllDisposed()
            assertEquals(0, BirchRaylibRuntime.runtime.activeMountCount)
        } finally {
            mounted.handle.dispose()
        }
    }

    @Test
    fun raylibRoundnessAndColorClampingAreSafeUnderExtremeValues() {
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 0f, 0f), Dp(Float.NaN)))
        assertEquals(0f, roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(-20f)))
        assertTrue(roundnessOf(Frame(0f, 0f, 100f, 50f), Dp(Float.POSITIVE_INFINITY)) in 0f..1f)
        cColor(Color(0xFF112233u), alphaMultiplier = Float.NaN)
        cColor(Color(0xFF112233u), alphaMultiplier = 5f)
    }

    private fun mountConditionalAndUnmount(harness: RendererContractHarness): List<WeakReference<BirchNode>> {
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

    private fun mountSurfaceAndDisposeWeakRefs(): List<WeakReference<BirchNode>> {
        val harness = createHarness()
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
        harness.afterDisposeVerify()
        return refs
    }

    @Test
    fun unmountedNodesAndDisposedHarnessesAreGarbageCollectedWithZeroLeaks() {
        val harness = createHarness()
        try {
            val subRefs = mountConditionalAndUnmount(harness)
            awaitCollectedSinglePass(subRefs, "Raylib conditional unmount")
            harness.dispose()
            harness.afterDisposeVerify()

            val fullRefs = mountSurfaceAndDisposeWeakRefs()
            awaitCollectedSinglePass(fullRefs, "Raylib full harness dispose")
        } finally {
            harness.dispose()
        }
    }
}
