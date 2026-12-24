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

            val col = harness.root.childAt(0) as RecordingColumnFake
            val nodeA = col.childAt(0) as RecordingTextFake
            val nodeB = col.childAt(1) as RecordingTextFake
            val nodeC = col.childAt(2) as RecordingTextFake
            val nodeD = col.childAt(3) as RecordingTextFake
            assertEquals(6, harness.backend.activeNativeHandles)

            // Reorder [A, B, C, D] -> [D, B, A, C] without teardown/recreation.
            harness.backend.clearOps()
            items = listOf("D", "B", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("D", "B", "A", "C"), col.children.map { (it as BirchTextNode).text })
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(2))
            assertSame(nodeC, col.childAt(3))
            assertTrue(harness.backend.ops.none { it.startsWith("insert:") || it.startsWith("remove:") })
            assertTrue(harness.backend.ops.any { it.startsWith("move:${col.tag}") })
            assertEquals(6, harness.backend.activeNativeHandles)

            // Middle insertion: [D, B, A, C] -> [D, B, X, A, C]
            harness.backend.clearOps()
            items = listOf("D", "B", "X", "A", "C")
            assertEquals(1, harness.pumpFrames())
            val nodeX = col.childAt(2) as RecordingTextFake
            assertEquals("X", nodeX.text)
            assertEquals(listOf("attach:${nodeX.tag}", "insert:${col.tag}@2->${nodeX.tag}"), harness.backend.ops)
            assertSame(nodeD, col.childAt(0))
            assertSame(nodeB, col.childAt(1))
            assertSame(nodeA, col.childAt(3))
            assertSame(nodeC, col.childAt(4))
            assertEquals(7, harness.backend.activeNativeHandles)

            // Remove from start: [D, B, X, A, C] -> [B, X, A, C]
            harness.backend.clearOps()
            items = listOf("B", "X", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.tag}@0:1"), harness.backend.ops)
            assertTrue(nodeD.isDisposed)
            assertEquals(1, nodeD.disposeCount)

            // Remove from middle: [B, X, A, C] -> [B, A, C]
            harness.backend.clearOps()
            items = listOf("B", "A", "C")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.tag}@1:1"), harness.backend.ops)
            assertTrue(nodeX.isDisposed)
            assertEquals(1, nodeX.disposeCount)

            // Remove from end: [B, A, C] -> [B, A]
            harness.backend.clearOps()
            items = listOf("B", "A")
            assertEquals(1, harness.pumpFrames())
            assertEquals(listOf("remove:${col.tag}@2:1"), harness.backend.ops)
            assertTrue(nodeC.isDisposed)
            assertEquals(1, nodeC.disposeCount)
            assertFalse(nodeB.isDisposed)
            assertFalse(nodeA.isDisposed)
            assertEquals(listOf("B", "A"), col.children.map { (it as BirchTextNode).text })

            harness.dispose()
            assertEquals(1, nodeA.disposeCount)
            assertEquals(1, nodeB.disposeCount)
            assertEquals(1, col.disposeCount)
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

            val outer = harness.root.childAt(0) as RecordingColumnFake
            val seenNodes = mutableListOf<RecordingBirchNode>()

            for (cycle in 0 until 8) {
                assertEquals(1, outer.childCount, "cycle=$cycle")
                if (showA) {
                    val branchCol = outer.childAt(0) as RecordingColumnFake
                    val branchText = branchCol.childAt(0) as RecordingTextFake
                    seenNodes += listOf(branchCol, branchText)
                    assertEquals("Branch A", branchText.text)
                    // Root + outer Column + branch Column + branch Text = 4 handles
                    assertEquals(4, harness.backend.activeNativeHandles)
                } else {
                    val branchRow = outer.childAt(0) as RecordingRowFake
                    val branchButton = branchRow.childAt(0) as RecordingButtonFake
                    val branchText = branchButton.childAt(0) as RecordingTextFake
                    seenNodes += listOf(branchRow, branchButton, branchText)
                    assertTrue(branchButton.listenersConnected)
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
                if (node is RecordingBirchNode) currentLive += node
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

            val button = harness.root.childAt(0) as RecordingButtonFake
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
            val originalButton = lazyNode.activeSlotsInOrder()[0].root.childAt(0) as RecordingButtonFake

            // Scroll far forward so slot 0 is pooled and reused for item 10, then mutate state.
            lazyNode.bindWindow(10..12)
            val reusedButton = lazyNode.activeSlotsInOrder()[0].root.childAt(0) as RecordingButtonFake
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

            val col = harness.root.childAt(0) as RecordingColumnFake
            val row = col.childAt(0) as RecordingRowFake
            val btn = row.childAt(0) as RecordingButtonFake
            val txt = btn.childAt(0) as RecordingTextFake
            assertTrue(btn.simulateNativeClick())
            assertEquals(1, leafClicked)

            harness.dispose()
            // Double dispose on nodes and harness must remain idempotent.
            txt.dispose()
            btn.dispose()
            row.dispose()
            col.dispose()
            harness.root.dispose()
            harness.dispose()

            assertEquals(listOf(txt.tag, btn.tag, row.tag, col.tag, harness.root.tag), harness.backend.disposalOrder)
            assertEquals(1, txt.disposeCount)
            assertEquals(1, btn.disposeCount)
            assertEquals(1, row.disposeCount)
            assertEquals(1, col.disposeCount)
            assertEquals(1, harness.root.disposeCount)
            assertFalse(btn.listenersConnected)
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

            val box = navHarness.root.childAt(0) as RecordingBoxFake
            fun currentScreenNodes(): List<RecordingBirchNode> {
                val col = box.childAt(0) as RecordingColumnFake
                val title = col.childAt(0) as RecordingTextFake
                val btn = col.childAt(1) as RecordingButtonFake
                val label = btn.childAt(0) as RecordingTextFake
                val host = col.childAt(2) as RecordingHostFake
                return listOf(col, title, btn, label, host)
            }

            val homeNodes = currentScreenNodes()
            // Push Details
            stack = listOf("Home", "Details")
            assertEquals(1, navHarness.pumpFrames())
            val detailsNodes = currentScreenNodes()
            for (n in homeNodes) {
                assertTrue(n.isDisposed)
                assertEquals(1, n.disposeCount)
                assertFalse(n.listenersConnected)
            }
            for (n in detailsNodes) {
                assertFalse(n.isDisposed)
            }
            assertTrue((detailsNodes[2] as RecordingButtonFake).simulateNativeClick())
            assertEquals(1, activeClicks)

            // Replace Settings
            stack = listOf("Home", "Settings")
            assertEquals(1, navHarness.pumpFrames())
            val settingsNodes = currentScreenNodes()
            for (n in detailsNodes) {
                assertTrue(n.isDisposed)
                assertEquals(1, n.disposeCount)
            }
            assertTrue((settingsNodes[2] as RecordingButtonFake).simulateNativeClick())
            assertEquals(2, activeClicks)

            // Pop back to Home
            stack = listOf("Home")
            assertEquals(1, navHarness.pumpFrames())
            for (n in settingsNodes) {
                assertTrue(n.isDisposed)
                assertEquals(1, n.disposeCount)
            }
            val newHomeNodes = currentScreenNodes()
            assertTrue((newHomeNodes[2] as RecordingButtonFake).simulateNativeClick())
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

        val countingFactory = object : WidgetFactory {
            private val delegate = TestWidgetFactory()
            override fun root(): BirchRootNode = delegate.root()
            override fun box(): BirchBoxNode = object : BirchBoxNode() {
                override fun onInserted() { boxInserted++ }
                override fun onUpdated() { boxUpdated++ }
                override fun onChildUpdated(child: BirchNode) { boxChildUpdated++ }
            }
            override fun column(): BirchColumnNode = delegate.column()
            override fun row(): BirchRowNode = delegate.row()
            override fun scrollColumn(): BirchScrollNode = delegate.scrollColumn()
            override fun lazyList(): dev.babananick.birch.core.lazy.BirchLazyListNode = delegate.lazyList()
            override fun text(): BirchTextNode = object : BirchTextNode() {
                override fun onInserted() { textInserted++ }
                override fun onUpdated() { textUpdated++ }
            }
            override fun button(): BirchButtonNode = delegate.button()
            override fun switch(): BirchSwitchNode = delegate.switch()
            override fun checkbox(): BirchCheckboxNode = delegate.checkbox()
            override fun radioButton(): BirchRadioButtonNode = delegate.radioButton()
            override fun spacer(): BirchSpacerNode = delegate.spacer()
            override fun host(): BirchHostNode = delegate.host()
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

            // Updating two properties in one recomposition pass must flush <= 1 onUpdated / onChildUpdated.
            label = "bye"
            pad = 8.dp
            clock.pulseNextFrame()
            assertEquals(1, textUpdated)
            assertEquals(1, boxChildUpdated)
        } finally {
            mount.dispose()
        }
    }

    @Test
    fun onReleaseOfStillAttachedNodeUnparentsThroughContainerHookAndTearsDownOnce() {
        // Compose's default path detaches nodes before onRelease, but a runtime path may
        // release a node while it is still attached. The parent must be notified through
        // onChildrenRemoved (so native peers unparent) instead of a silent list mutation.
        val backend = RecordingFakeBackend()
        val parent = RecordingColumnFake(backend)
        val child = RecordingTextFake(backend)
        parent.insertChildAt(0, child)
        parent.insertChildAt(1, RecordingTextFake(backend))

        child.onRelease()

        assertEquals(1, parent.childCount, "released child must leave the parent's list")
        assertTrue("remove:${parent.tag}@0:1" in backend.ops, "container hook must fire, ops=${backend.ops}")
        assertTrue(child.isDisposed)
        assertEquals(1, child.disposeCount)

        // A second release dispatch (Compose dispatches per node; guards must hold).
        child.onRelease()
        assertEquals(1, child.disposeCount)
    }

    @Test
    fun releaseDispatchTearsDownDeadSubtreeBottomUpExactlyOnce() {
        // Mirrors the real Compose release flow: the applier detaches the subtree root
        // from its live parent, then onRelease fires for every node of the dead subtree
        // bottom-up. Containers inside the dead subtree must still be notified so peers
        // unparent, and each node must tear down exactly once.
        val backend = RecordingFakeBackend()
        val root = RecordingRootFake(backend)
        val col = RecordingColumnFake(backend)
        val a = RecordingTextFake(backend)
        val b = RecordingTextFake(backend)
        root.insertChildAt(0, col)
        col.insertChildAt(0, a)
        col.insertChildAt(1, b)

        // Applier removal: detach only, subtree stays intact for movable-content reuse.
        root.detachChildrenForComposition(0, 1)
        assertTrue("remove:${root.tag}@0:1" in backend.ops, "ops=${backend.ops}")
        assertEquals(2, col.childCount)
        assertEquals(0, backend.totalDisposals, "detach must not dispose")

        // Bottom-up release dispatch: b, a, then the subtree root.
        b.onRelease()
        a.onRelease()
        col.onRelease()

        assertEquals(listOf(b.tag, a.tag, col.tag), backend.disposalOrder)
        assertEquals(1, a.disposeCount)
        assertEquals(1, b.disposeCount)
        assertEquals(1, col.disposeCount)
        assertEquals(1, a.removals)
        assertEquals(1, b.removals)
        assertEquals(1, col.removals)
        assertEquals(0, col.childCount)
        assertTrue(col.isDisposed)
        // Dead-subtree containers were notified per child (native unparenting contract).
        assertTrue("remove:${col.tag}@1:1" in backend.ops, "ops=${backend.ops}")
        assertTrue("remove:${col.tag}@0:1" in backend.ops, "ops=${backend.ops}")

        // Late duplicate dispatches (e.g. a stray second onRelease) change nothing.
        a.onRelease()
        col.onRelease()
        assertEquals(1, a.disposeCount)
        assertEquals(1, col.disposeCount)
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

            val col = harness.root.childAt(0) as RecordingColumnFake
            val first = col.childAt(0) as RecordingTextFake
            val second = col.childAt(1) as RecordingTextFake

            showSecond = false
            harness.pumpFrames()
            assertTrue(second.isDisposed)
            assertEquals(1, second.disposeCount)
            assertEquals(1, second.removals)
            assertFalse(first.isDisposed)
            assertEquals(0, first.disposeCount)
            assertEquals(1, col.childCount)

            // Unmount the whole harness: every remaining node disposes exactly once.
            harness.dispose()
            assertEquals(1, first.disposeCount)
            assertEquals(1, col.disposeCount)
            assertEquals(1, harness.root.disposeCount)
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }
}
