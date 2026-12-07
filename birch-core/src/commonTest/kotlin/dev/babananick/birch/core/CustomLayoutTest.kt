package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.layout.FlexLiteLayoutEngine
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutMeasurer
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.LayoutRect
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.elements
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scrollable
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.ScrollableLayout
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Custom-layout widget ([dev.babananick.birch.core.widgets.Layout] + [LayoutPolicy]) contracts:
 * node emission, policy propagation, and [FlexLiteLayoutEngine] measure+place.
 */
class CustomLayoutTest {

    private val measurer = object : LayoutMeasurer {
        override fun measureText(node: BirchTextNode): LayoutSize {
            // deterministic fake: 8px per char, 16px line height
            return LayoutSize(node.text.length * 8f, 16f)
        }
    }

    @Test
    fun layoutEmitsBirchLayoutNodeWithChildrenInOrder() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout {
                    Text("a")
                    Text("b")
                }
            }
            harness.pumpFrames()
            val node = assertIs<BirchLayoutNode>(harness.root.childAt(0))
            assertEquals(listOf("a", "b"), node.children.filterIsInstance<BirchTextNode>().map { it.text })
            assertEquals(LayoutPolicy.Default, node.layoutPolicy)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun layoutPropagatesMeasurePolicyAndModifier() = runTest {
        val policy = LayoutPolicy { _, _ -> layout(10f, 10f) }
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(
                    modifier = Modifier.padding(4.dp).grow(2f),
                    measurePolicy = policy,
                ) { Text("x") }
            }
            harness.pumpFrames()
            val node = assertIs<BirchLayoutNode>(harness.root.childAt(0))
            assertEquals(policy, node.layoutPolicy)
            assertTrue(node.modifier.elements().isNotEmpty())
            assertEquals(2f, node.growWeight())
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollableLayoutWrapsCustomNodeInScrollNode() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                ScrollableLayout(modifier = Modifier.size(100.dp, 100.dp)) { Text("a") }
            }
            harness.pumpFrames()
            val scroll = assertIs<BirchScrollNode>(harness.root.childAt(0))
            assertIs<BirchLayoutNode>(scroll.childAt(0))
            // scrollable element itself is consumed by the core wrapper
            assertTrue(scroll.modifier.elements().none { it is dev.babananick.birch.core.ui.ScrollableElement })
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollableModifierOnLayoutWrapsInScrollNode() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(modifier = Modifier.scrollable(Orientation.Vertical)) { Text("a") }
            }
            harness.pumpFrames()
            val scroll = assertIs<BirchScrollNode>(harness.root.childAt(0))
            assertIs<BirchLayoutNode>(scroll.childAt(0))
        } finally {
            harness.dispose()
        }
    }

    // ---------------- FlexLiteLayoutEngine custom measure + place ----------------

    @Test
    fun flexLiteCustomLayoutMeasuresAndPlacesChildren() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            val recorded = mutableListOf<Pair<String, LayoutSize>>()
            harness.setContent {
                Layout(
                    modifier = Modifier.size(200.dp, 200.dp),
                    measurePolicy = LayoutPolicy { measurables, constraints ->
                        // children in order; intrinsic sizes available
                        recorded += "n" to LayoutSize(measurables.size.toFloat(), 0f)
                        val placeables = measurables.map { it.measure(constraints) }
                        // stack vertically with 4px gap
                        var y = 0f
                        val result = layout(100f, 100f) {
                            placeables.forEach { p ->
                                p.place(10f, y)
                                y += p.height + 4f
                            }
                        }
                        result
                    },
                ) {
                    Text("a")
                    Text("bb")
                }
            }
            harness.pumpFrames()

            val root = harness.root
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(root, 500f, 500f, measurer)
            val layoutNode = assertIs<BirchLayoutNode>(root.childAt(0))
            val a = layoutNode.children[0]
            val b = layoutNode.children[1]

            // explicit height wins; root stretches cross-axis (Fill) to full width
            assertEquals(200f, result.rectOf(layoutNode).height)

            // children placed per policy inside content origin
            val ra = result.rectOf(a)
            val rb = result.rectOf(b)
            assertEquals(10f, ra.x)
            assertEquals(10f, rb.x)
            assertEquals(8f, ra.width)   // intrinsic "a"
            assertEquals(16f, rb.width)  // intrinsic "bb"
            assertTrue(rb.y > ra.y, "second child placed below first")
            assertEquals(ra.y + 16f + 4f, rb.y)
            assertTrue(recorded.isNotEmpty())
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun flexLiteCustomLayoutReportsOwnSizeWhenNoExplicitSize() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(
                    measurePolicy = LayoutPolicy { measurables, _ ->
                        // own size = sum of intrinsic child widths, max height
                        var w = 0f
                        var h = 0f
                        val ps = measurables.map { it.measure(LayoutConstraints.Unbounded) }
                        ps.forEach { w += it.width; if (it.height > h) h = it.height }
                        layout(w, h) { ps.forEachIndexed { i, p -> p.place(ps.take(i).sumOf { it.width.toDouble() }.toFloat(), 0f) } }
                    },
                ) { Text("a"); Text("bb") }
            }
            harness.pumpFrames()
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(harness.root, 500f, 500f, measurer)
            val node = assertIs<BirchLayoutNode>(harness.root.childAt(0))
            // own size 24x16; root stretches cross-axis width (Fill) to full width
            assertEquals(16f, result.rectOf(node).height)
            val kids = node.children
            // children placed side by side per policy
            assertEquals(result.rectOf(kids[0]).x + 8f, result.rectOf(kids[1]).x)
        } finally {
            harness.dispose()
        }
    }


    @Test
    fun scrollableCustomLayoutReportsScrollContent() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                ScrollableLayout(
                    modifier = Modifier.size(100.dp, 100.dp),
                    measurePolicy = LayoutPolicy { _, _ ->
                        // tall content: report 100 wide x 1000 tall
                        layout(100f, 1000f) { }
                    },
                ) { Text("a") }
            }
            harness.pumpFrames()
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(harness.root, 500f, 500f, measurer)
            val scroll = assertIs<BirchScrollNode>(harness.root.childAt(0))
            assertEquals(100f, result.rectOf(scroll).height)
            val contentHeight = result.contentHeightOf(scroll)
            assertTrue(contentHeight >= 1000f - 1f, "scroll content height = $contentHeight")
        } finally {
            harness.dispose()
        }
    }
    @Test
    fun flexLiteCustomLayoutPaddingInsetsContent() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(
                    modifier = Modifier.size(100.dp, 100.dp).padding(10.dp),
                    measurePolicy = LayoutPolicy { measurables, constraints ->
                        val ps = measurables.map { it.measure(constraints) }
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            ps.forEach { it.place(0f, 0f) }
                        }
                    },
                ) { Text("a") }
            }
            harness.pumpFrames()
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(harness.root, 500f, 500f, measurer)
            val node = assertIs<BirchLayoutNode>(harness.root.childAt(0))
            val child = node.children[0]
            // content origin inset by padding
            assertEquals(10f, result.rectOf(child).x - result.rectOf(node).x)
            assertEquals(10f, result.rectOf(child).y - result.rectOf(node).y)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollableGridLayoutReceivesBoundedWidthAndUnplacedChildrenGetZeroRect() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            val gridPolicy = LayoutPolicy { measurables, constraints ->
                val availableWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else 0f
                val gap = 8f
                val cols = 3
                val cellW = ((availableWidth - gap * (cols - 1)) / cols).coerceAtLeast(0f)
                // Place only the first 4 items; leave the 5th unplaced.
                val placedCount = (measurables.size - 1).coerceAtLeast(0)
                val ps = measurables.take(placedCount).map {
                    it.measure(LayoutConstraints(minWidth = cellW, maxWidth = cellW, minHeight = 0f, maxHeight = Float.POSITIVE_INFINITY))
                }
                val rows = (ps.size + cols - 1) / cols
                val totalH = rows * 30f + ((rows - 1).coerceAtLeast(0) * gap)
                layout(availableWidth, totalH) {
                    ps.forEachIndexed { idx, p ->
                        val r = idx / cols
                        val c = idx % cols
                        p.place(c * (cellW + gap), r * (30f + gap), cellW, 30f)
                    }
                }
            }
            harness.setContent {
                ScrollableLayout(
                    modifier = Modifier.size(300.dp, 100.dp),
                    measurePolicy = gridPolicy,
                ) {
                    repeat(5) { idx -> Text("item-$idx") }
                }
            }
            harness.pumpFrames()
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(harness.root, 500f, 500f, measurer)
            val scroll = assertIs<BirchScrollNode>(harness.root.childAt(0))
            val layoutNode = assertIs<BirchLayoutNode>(scroll.childAt(0))
            // 4 placed items in 3 columns = 2 rows * 30 + 8 = 68f (would be 0f if width was Infinity!)
            assertEquals(68f, result.contentHeightOf(scroll))
            val fifthChild = layoutNode.childAt(4)
            assertEquals(LayoutRect.Zero, result.rectOf(fifthChild))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun layoutConstraintsNormalizeInvalidAndNanBoundsAndDynamicScrollablePreservesState() = runTest {
        val inverted = LayoutConstraints(minWidth = 50f, maxWidth = 20f, minHeight = Float.NaN, maxHeight = -5f)
        assertEquals(50f, inverted.minWidth)
        assertEquals(50f, inverted.maxWidth)
        assertEquals(0f, inverted.minHeight)
        assertEquals(0f, inverted.maxHeight)
        assertEquals(50f, inverted.constrainWidth(10f))
        assertEquals(0f, inverted.constrainHeight(Float.NaN))

        val harness = RecompositionBudgetHarness()
        try {
            var isScrollable by mutableStateOf(false)
            var counter = 0
            val tokens = mutableListOf<Int>()
            harness.setContent {
                Layout(
                    modifier = Modifier.size(120.dp, 80.dp).let {
                        if (isScrollable) it.scrollable(Orientation.Vertical) else it
                    },
                ) {
                    val token = remember { ++counter }
                    tokens += token
                    Text("tok-$token")
                }
            }
            harness.pumpFrames()
            assertEquals(listOf(1), tokens)
            assertIs<BirchLayoutNode>(harness.root.childAt(0))

            isScrollable = true
            harness.pumpFrames()
            assertIs<BirchScrollNode>(harness.root.childAt(0))
            assertEquals(1, tokens.last())

            // Horizontal scrollable layout must fail fast while unsupported.
            assertFailsWith<IllegalArgumentException> {
                val bad = RecompositionBudgetHarness()
                try {
                    bad.setContent {
                        ScrollableLayout(orientation = Orientation.Horizontal) { Text("x") }
                    }
                } finally {
                    bad.dispose()
                }
            }
        } finally {
            harness.dispose()
        }
    }
}
