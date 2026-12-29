package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.BoxScope
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ApplierInvariantsAndLifecycleTest {

    @Test
    fun dynamicListReorderMiddleInsertAndBoundaryRemovalsExecuteMinimalOps() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var items by mutableStateOf(listOf("A", "B", "C", "D"))
            harness.setContent {
                Column {
                    for (item in items) {
                        key(item) {
                            Text(item)
                        }
                    }
                }
            }

            val col = harness.root.childAt(0)
            val nodeA = col.childAt(0)
            val nodeB = col.childAt(1)
            val nodeC = col.childAt(2)
            val nodeD = col.childAt(3)
            assertEquals(6, harness.backend.activeNativeHandles)

            // Reorder [A, B, C, D] -> [D, B, A, C] without teardown/recreation.
            harness.backend.clearOps()
            items = listOf("D", "B", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("D", "B", "A", "C"), col.children.map { it.text })
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(2))
            assertSame(nodeC, col.childAt(3))
            assertTrue(harness.backend.ops.none { it.startsWith("insert:") || it.startsWith("remove:") })
            assertTrue(harness.backend.ops.any { it.startsWith("move:${col.recording.tag}") })
            assertEquals(6, harness.backend.activeNativeHandles)

            // Middle insertion: [D, B, A, C] -> [D, B, X, A, C]
            harness.backend.clearOps()
            items = listOf("D", "B", "X", "A", "C")
            assertEquals(1, harness.pumpFrames())
            val nodeX = col.childAt(2)
            assertEquals("X", nodeX.text)
            assertEquals(listOf("attach:${nodeX.recording.tag}", "insert:${col.recording.tag}@2->${nodeX.recording.tag}"), harness.backend.ops)
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(3))
            assertSame(nodeC, col.childAt(4))
            assertEquals(7, harness.backend.activeNativeHandles)

            // Remove from start: [D, B, X, A, C] -> [B, X, A, C]
            harness.backend.clearOps()
            items = listOf("B", "X", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.recording.tag}@0:1"), harness.backend.ops)
            assertTrue(nodeD.recording.isDisposed)
            assertEquals(1, nodeD.recording.disposeCount)

            // Remove from middle: [B, X, A, C] -> [B, A, C]
            harness.backend.clearOps()
            items = listOf("B", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.recording.tag}@1:1"), harness.backend.ops)
            assertTrue(nodeX.recording.isDisposed)
            assertEquals(1, nodeX.recording.disposeCount)

            // Remove from end: [B, A, C] -> [B, A]
            harness.backend.clearOps()
            items = listOf("B", "A")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.recording.tag}@2:1"), harness.backend.ops)
            assertTrue(nodeC.recording.isDisposed)
            assertEquals(1, nodeC.recording.disposeCount)
            assertFalse(nodeB.recording.isDisposed)
            assertFalse(nodeA.recording.isDisposed)
            assertEquals(listOf("B", "A"), col.children.map { it.text })

            harness.dispose()
            assertEquals(1, nodeA.recording.disposeCount)
            assertEquals(1, nodeB.recording.disposeCount)
            assertEquals(1, col.recording.disposeCount)
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun conditionalBranchToggleCyclesMaintainChildCountsAndDisposeExitedNodes() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var showA by mutableStateOf(true)
            harness.setContent {
                Column {
                    if (showA) {
                        Column {
                            Text("Branch A")
                        }
                    } else {
                        Row {
                            Button(onClick = {}) {
                                Text("Branch B")
                            }
                        }
                    }
                }
            }

            val outer = harness.root.childAt(0)
            val seenNodes = mutableListOf<RecordingBirchNode>()

            for (cycle in 0 until 8) {
                assertEquals(1, outer.childCount, "cycle=$cycle")
                if (showA) {
                    val branchCol = outer.childAt(0)
                    val branchText = branchCol.childAt(0)
                    seenNodes += listOf(branchCol.recording, branchText.recording)
                    assertEquals("Branch A", branchText.text)
                    // Root + outer Column + branch Column + branch Text = 4 handles
                    assertEquals(4, harness.backend.activeNativeHandles)
                } else {
                    val branchRow = outer.childAt(0)
                    val branchButton = branchRow.childAt(0)
                    val branchText = branchButton.childAt(0)
                    seenNodes += listOf(branchRow.recording, branchButton.recording, branchText.recording)
                    assertTrue(branchButton.recording.listenersConnected)
                    assertEquals("Branch B", branchText.text)
                    // Root + outer Column + branch Row + Button + Text = 5 handles
                    assertEquals(5, harness.backend.activeNativeHandles)
                }
                showA = !showA
                assertEquals(1, harness.pumpFrames())
            }

            // Every exited branch node must have been disposed exactly once and disconnected.
            val currentLive = mutableSetOf<RecordingBirchNode>()
            fun collectLive(node: BirchNode) {
                node.recordingOrNull?.let { currentLive += it }
                for (child in node.children) collectLive(child)
            }
            collectLive(harness.root)

            for (node in seenNodes) {
                if (node !in currentLive) {
                    assertTrue(node.isDisposed)
                    assertEquals(1, node.disposeCount)
                    assertFalse(node.listenersConnected)
                }
            }

            harness.dispose()
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun buttonAndLazySlotAndDirectRendererCaptureFreshLambdasAfterRecomposition() = runTest {
        // 1. Standard node-tree Button closure freshness across count = 0 -> 1 -> 2.
        // The click closure reads the immutable local `current` captured at composition
        // time, so a stale (never-recomposed) lambda would observe 0 instead of 2.
        val harness = RecompositionBudgetHarness()
        try {
            var count by mutableStateOf(0)
            var observed = -1
            harness.setContent {
                val current = count
                Button(onClick = { observed = current }) {
                    Text("Count $count")
                }
            }

            val button = harness.root.childAt(0)
            count = 1
            assertEquals(1, harness.pumpFrames())
            count = 2
            assertEquals(1, harness.pumpFrames())

            assertSame(button, harness.root.childAt(0))
            assertTrue(button.simulateNativeClick())
            assertEquals(2, observed)
            harness.dispose()
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }

        // 2. Recycled LazyColumn slot closure freshness when pooled slots are reused
        val lazyHarness = RecompositionBudgetHarness()
        try {
            var multiplier by mutableStateOf(1)
            var clickedValue = -1
            lazyHarness.setContent {
                LazyColumn {
                    items(30, key = { "k-$it" }, contentType = { "btn" }) { idx ->
                        val factor = multiplier
                        Button(onClick = { clickedValue = idx * factor }) {
                            Text("Item $idx x$factor")
                        }
                    }
                }
            }

            val lazyNode = lazyHarness.root.childAt(0) as RecordingLazyListFake
            lazyNode.bindWindow(0..2)
            val originalButton = lazyNode.activeSlotsInOrder()[0].root.childAt(0)

            // Scroll far forward so slot 0 is pooled and reused for item 10, then mutate state.
            lazyNode.bindWindow(10..12)
            val reusedButton = lazyNode.activeSlotsInOrder()[0].root.childAt(0)
            assertSame(originalButton, reusedButton)

            multiplier = 3
            assertEquals(1, lazyHarness.pumpFrames())
            assertTrue(reusedButton.simulateNativeClick())
            assertEquals(30, clickedValue)

            lazyHarness.dispose()
            assertEquals(0, lazyHarness.backend.activeNativeHandles)
        } finally {
            lazyHarness.dispose()
        }

        // 3. Direct renderer mode closure freshness
        val directHarness = RecompositionBudgetHarness()
        try {
            var latestDirectOnClick: (() -> Unit)? = null
            val directRenderer = object : BirchDirectRenderer {
                @Composable @BirchComposable
                override fun Box(modifier: Modifier, alignment: Alignment2D, style: StyleSpec, content: @Composable @BirchComposable BoxScope.() -> Unit) {
                    BoxScope.Instance.content()
                }
                @Composable @BirchComposable
                override fun Column(modifier: Modifier, arrangement: Arrangement, alignment: Alignment, style: StyleSpec, content: @Composable @BirchComposable () -> Unit) = content()
                @Composable @BirchComposable
                override fun Row(modifier: Modifier, arrangement: Arrangement, alignment: Alignment, style: StyleSpec, content: @Composable @BirchComposable () -> Unit) = content()
                @Composable @BirchComposable
                override fun ScrollableColumn(modifier: Modifier, arrangement: Arrangement, alignment: Alignment, style: StyleSpec, content: @Composable @BirchComposable () -> Unit) = content()
                @Composable @BirchComposable
                override fun LazyList(orientation: Orientation, modifier: Modifier, state: LazyListState, arrangement: Arrangement, alignment: Alignment, overscan: Int, estimatedItemSize: Dp, style: StyleSpec, itemProvider: LazyItemProvider) = Unit
                @Composable @BirchComposable
                override fun Text(text: String, modifier: Modifier, textStyle: TextStyle, style: StyleSpec) = Unit
                @Composable @BirchComposable
                override fun Button(onClick: () -> Unit, modifier: Modifier, enabled: Boolean, style: StyleSpec, content: @Composable @BirchComposable () -> Unit) {
                    latestDirectOnClick = onClick
                    content()
                }
                @Composable @BirchComposable
                override fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean, style: StyleSpec) = Unit
                @Composable @BirchComposable
                override fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean, style: StyleSpec) = Unit
                @Composable @BirchComposable
                override fun RadioButton(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier, enabled: Boolean, style: StyleSpec) = Unit
                @Composable @BirchComposable
                override fun Spacer(modifier: Modifier) = Unit
                @Composable @BirchComposable
                override fun Host(modifier: Modifier, style: StyleSpec, spec: Any?) = Unit
            }

            var directCount by mutableStateOf(0)
            var directObserved = -1
            directHarness.setContent {
                CompositionLocalProvider(LocalBirchDirectRenderer provides directRenderer) {
                    // Immutable local: a stale (never-recomposed) click lambda would
                    // observe 0 instead of 2.
                    val directCurrent = directCount
                    Button(onClick = { directObserved = directCurrent }) {
                        Text("Direct $directCount")
                    }
                }
            }
            directCount = 1
            assertEquals(1, directHarness.pumpFrames())
            directCount = 2
            assertEquals(1, directHarness.pumpFrames())
            latestDirectOnClick!!.invoke()
            assertEquals(2, directObserved)
            directHarness.dispose()
            assertEquals(0, directHarness.backend.activeNativeHandles)
        } finally {
            directHarness.dispose()
        }
    }

    @Test
    fun deterministicBottomUpDisposalIdempotencyAndNavigationSwap() = runTest {
        // 1. Nested subtree bottom-up disposal order & idempotency
        val harness = RecompositionBudgetHarness()
        try {
            var leafClicked = 0
            harness.setContent {
                Column {
                    Row {
                        Button(onClick = { leafClicked++ }) {
                            Text("Leaf")
                        }
                    }
                }
            }

            val col = harness.root.childAt(0)
            val row = col.childAt(0)
            val btn = row.childAt(0)
            val txt = btn.childAt(0)
            assertTrue(btn.simulateNativeClick())
            assertEquals(1, leafClicked)

            harness.dispose()
            // Double dispose on nodes and harness must remain idempotent.
            txt.recording.dispose()
            btn.recording.dispose()
            row.recording.dispose()
            col.recording.dispose()
            harness.root.recording.dispose()
            harness.dispose()

            assertEquals(
                listOf(txt.recording.tag, btn.recording.tag, row.recording.tag, col.recording.tag, harness.root.recording.tag),
                harness.backend.disposalOrder,
            )
            assertEquals(1, txt.recording.disposeCount)
            assertEquals(1, btn.recording.disposeCount)
            assertEquals(1, row.recording.disposeCount)
            assertEquals(1, col.recording.disposeCount)
            assertEquals(1, harness.root.recording.disposeCount)
            assertFalse(btn.recording.listenersConnected)
            assertFalse(btn.simulateNativeClick())
            assertEquals(1, leafClicked)
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }

        // 2. Navigation stack push / pop / replace swap
        val navHarness = RecompositionBudgetHarness()
        try {
            var stack by mutableStateOf(listOf("Home"))
            var activeClicks = 0
            navHarness.setContent {
                val top = stack.last()
                Box {
                    key(top) {
                        Column {
                            Text("Screen:$top")
                            Button(onClick = { activeClicks++ }) {
                                Text("Action:$top")
                            }
                            Host(spec = "native-$top")
                        }
                    }
                }
            }

            val box = navHarness.root.childAt(0)
            fun currentScreenNodes(): List<BirchNode> {
                val col = box.childAt(0)
                val title = col.childAt(0)
                val btn = col.childAt(1)
                val label = btn.childAt(0)
                val host = col.childAt(2)
                return listOf(col, title, btn, label, host)
            }

            val homeNodes = currentScreenNodes()
            // Push Details
            stack = listOf("Home", "Details")
            assertEquals(1, navHarness.pumpFrames())
            val detailsNodes = currentScreenNodes()
            for (n in homeNodes) {
                assertTrue(n.recording.isDisposed)
                assertEquals(1, n.recording.disposeCount)
                assertFalse(n.recording.listenersConnected)
            }
            for (n in detailsNodes) {
                assertFalse(n.recording.isDisposed)
            }
            assertTrue(detailsNodes[2].simulateNativeClick())
            assertEquals(1, activeClicks)

            // Replace Settings
            stack = listOf("Home", "Settings")
            assertEquals(1, navHarness.pumpFrames())
            val settingsNodes = currentScreenNodes()
            for (n in detailsNodes) {
                assertTrue(n.recording.isDisposed)
                assertEquals(1, n.recording.disposeCount)
            }
            assertTrue(settingsNodes[2].simulateNativeClick())
            assertEquals(2, activeClicks)

            // Pop back to Home
            stack = listOf("Home")
            assertEquals(1, navHarness.pumpFrames())
            for (n in settingsNodes) {
                assertTrue(n.recording.isDisposed)
                assertEquals(1, n.recording.disposeCount)
            }
            val newHomeNodes = currentScreenNodes()
            assertTrue(newHomeNodes[2].simulateNativeClick())
            assertEquals(3, activeClicks)

            navHarness.dispose()
            assertEquals(0, navHarness.backend.activeNativeHandles)
        } finally {
            navHarness.dispose()
        }
    }

    @Test
    fun initialMountBatchesPropertiesWithoutRedundantOnUpdatedOrOnChildUpdated() = runTest {
        var boxUpdated = 0
        var boxChildUpdated = 0
        var textUpdated = 0
        var boxInserted = 0
        var textInserted = 0
        val observedTextMasks = mutableListOf<Int>()
        val observedChildMasks = mutableListOf<Int>()

        val countingFactory = object : WidgetFactory {
            override fun createPeer(kind: BirchNodeKind): BirchPeer? = when (kind) {
                BirchNodeKind.Box -> object : BirchPeer {
                    override fun onInserted(node: BirchNode) { boxInserted++ }
                    override fun onUpdated(node: BirchNode, changedMask: Int) { boxUpdated++ }
                    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
                        boxChildUpdated++
                        observedChildMasks += changedMask
                    }
                }
                BirchNodeKind.Text -> object : BirchPeer {
                    override fun onInserted(node: BirchNode) { textInserted++ }
                    override fun onUpdated(node: BirchNode, changedMask: Int) {
                        textUpdated++
                        observedTextMasks += changedMask
                    }
                }
                else -> null
            }
        }

        val clock = BudgetFrameClock()
        val runtime = BirchRuntime(
            mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
            frameClock = clock,
        )
        var label by mutableStateOf("hi")
        var pad by mutableStateOf(4.dp)
        val mount = runtime.mount(countingFactory) {
            Box {
                Text(
                    text = label,
                    modifier = Modifier.padding(pad),
                    style = style { background = SolidColor(Color(0xFFFF0000u)) },
                )
            }
        }
        try {
            assertEquals(1, boxInserted)
            assertEquals(1, textInserted)
            assertEquals(0, boxUpdated)
            assertEquals(0, textUpdated)
            assertEquals(0, boxChildUpdated)

            // Updating two properties in one recomposition pass coalesces into 1 update with exact bitmask.
            label = "bye"
            pad = 8.dp
            clock.pulseNextFrame()
            assertEquals(1, textUpdated)
            assertEquals(1, boxChildUpdated)
            assertEquals(listOf(BirchPropFlags.TEXT or BirchPropFlags.MODIFIER), observedTextMasks)
            assertEquals(listOf(BirchPropFlags.TEXT or BirchPropFlags.MODIFIER), observedChildMasks)

            // Updating text alone emits ONLY BirchPropFlags.TEXT.
            label = "only-text"
            clock.pulseNextFrame()
            assertEquals(2, textUpdated)
            assertEquals(BirchPropFlags.TEXT, observedTextMasks.last())
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun onReleaseOfStillAttachedNodeUnparentsThroughContainerHookAndTearsDownOnce() {
        val backend = RecordingFakeBackend()
        val factory = RecordingWidgetFactory(backend)
        val parent = factory.createNode(BirchNodeKind.Column)
        val child = factory.createNode(BirchNodeKind.Text)
        parent.insertChildAt(0, child)
        parent.insertChildAt(1, factory.createNode(BirchNodeKind.Text))

        child.onRelease()

        assertEquals(1, parent.childCount, "released child must leave the parent's list")
        assertTrue("remove:${parent.recording.tag}@0:1" in backend.ops, "container hook must fire, ops=${backend.ops}")
        assertTrue(child.recording.isDisposed)
        assertEquals(1, child.recording.disposeCount)

        child.onRelease()
        assertEquals(1, child.recording.disposeCount)
    }

    @Test
    fun releaseDispatchTearsDownDeadSubtreeBottomUpExactlyOnce() {
        val backend = RecordingFakeBackend()
        val factory = RecordingWidgetFactory(backend)
        val root = factory.createRoot()
        val col = factory.createNode(BirchNodeKind.Column)
        val a = factory.createNode(BirchNodeKind.Text)
        val b = factory.createNode(BirchNodeKind.Text)
        root.insertChildAt(0, col)
        col.insertChildAt(0, a)
        col.insertChildAt(1, b)

        root.detachChildrenForComposition(0, 1)
        assertTrue("remove:${root.recording.tag}@0:1" in backend.ops, "ops=${backend.ops}")
        assertEquals(2, col.childCount)
        assertEquals(0, backend.totalDisposals, "detach must not dispose")

        b.onRelease()
        a.onRelease()
        col.onRelease()

        assertEquals(listOf(b.recording.tag, a.recording.tag, col.recording.tag), backend.disposalOrder)
        assertEquals(1, a.recording.disposeCount)
        assertEquals(1, b.recording.disposeCount)
        assertEquals(1, col.recording.disposeCount)
        assertEquals(1, a.removals)
        assertEquals(1, b.removals)
        assertEquals(1, col.removals)
        assertEquals(0, col.childCount)
        assertTrue(col.recording.isDisposed)
        assertTrue("remove:${col.recording.tag}@1:1" in backend.ops, "ops=${backend.ops}")
        assertTrue("remove:${col.recording.tag}@0:1" in backend.ops, "ops=${backend.ops}")

        a.onRelease()
        col.onRelease()
        assertEquals(1, a.recording.disposeCount)
        assertEquals(1, col.recording.disposeCount)
        assertEquals(3, backend.totalDisposals)
    }

    @Test
    fun regularDeletionAndUnmountDisposeEveryNodeExactlyOnce() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var showSecond by mutableStateOf(true)
            harness.setContent {
                Column {
                    Text("first")
                    if (showSecond) {
                        Text("second")
                    }
                }
            }

            val col = harness.root.childAt(0)
            val first = col.childAt(0)
            val second = col.childAt(1)

            showSecond = false
            harness.pumpFrames()
            assertTrue(second.recording.isDisposed)
            assertEquals(1, second.recording.disposeCount)
            assertEquals(1, second.removals)
            assertFalse(first.recording.isDisposed)
            assertEquals(0, first.recording.disposeCount)
            assertEquals(1, col.childCount)

            harness.dispose()
            assertEquals(1, first.recording.disposeCount)
            assertEquals(1, col.recording.disposeCount)
            assertEquals(1, harness.root.recording.disposeCount)
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }
}
