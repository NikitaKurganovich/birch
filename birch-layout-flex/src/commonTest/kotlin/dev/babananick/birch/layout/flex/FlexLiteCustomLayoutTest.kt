package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.ScrollableLayout
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class FlexLiteCustomLayoutTest {

    private val measurer = object : LayoutMeasurer {
        override fun measureText(node: BirchTextNode): LayoutSize {
            // deterministic fake: 8px per char, 16px line height
            return LayoutSize(node.text.length * 8f, 16f)
        }
    }

    @Test
    fun flexLiteCustomLayoutMeasuresAndPlacesChildren() = runTest {
        val harness = StandaloneRendererHarness(FlexTestWidgetFactory, onClickButton = {})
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
            harness.pump(maxFrames = 10)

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
        val harness = StandaloneRendererHarness(FlexTestWidgetFactory, onClickButton = {})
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
            harness.pump(maxFrames = 10)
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
        val harness = StandaloneRendererHarness(FlexTestWidgetFactory, onClickButton = {})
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
            harness.pump(maxFrames = 10)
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
        val harness = StandaloneRendererHarness(FlexTestWidgetFactory, onClickButton = {})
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
            harness.pump(maxFrames = 10)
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
        val harness = StandaloneRendererHarness(FlexTestWidgetFactory, onClickButton = {})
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
            harness.pump(maxFrames = 10)
            val engine = FlexLiteLayoutEngine()
            val result = engine.layout(harness.root, 500f, 500f, measurer)
            val scroll = assertIs<BirchScrollNode>(harness.root.childAt(0))
            val layoutNode = assertIs<BirchLayoutNode>(scroll.childAt(0))
            // 4 placed items in 3 columns = 2 rows * 30 + 8 = 68f (would be 0f if width was Infinity!)
            assertEquals(68f, result.contentHeightOf(scroll))
            // Root Column alignment fills the cross axis, so the bounded grid width is the 500f root width.
            assertEquals(500f, result.rectOf(scroll).width, 0.01f)
            assertEquals(100f, result.rectOf(scroll).height, 0.01f)
            assertEquals(500f, result.rectOf(layoutNode).width, 0.01f)
            val cellWidth = (500f - 8f * 2) / 3f
            for (index in 0 until 4) {
                val rect = result.rectOf(layoutNode.childAt(index))
                val row = index / 3
                val col = index % 3
                assertEquals(col * (cellWidth + 8f), rect.x, 0.01f, "child $index x")
                assertEquals(row * (30f + 8f), rect.y, 0.01f, "child $index y")
                assertEquals(cellWidth, rect.width, 0.01f, "child $index width")
                assertEquals(30f, rect.height, 0.01f, "child $index height")
            }
            val fifthChild = layoutNode.childAt(4)
            assertEquals(LayoutRect.Zero, result.rectOf(fifthChild))
        } finally {
            harness.dispose()
        }
    }
}
