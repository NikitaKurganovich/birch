package dev.babananick.birch.core.layout

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.TestColumnNode
import dev.babananick.birch.core.TestFlowColumnNode
import dev.babananick.birch.core.TestFlowRowNode
import dev.babananick.birch.core.TestRootNode
import dev.babananick.birch.core.TestRowNode
import dev.babananick.birch.core.TestScrollNode
import dev.babananick.birch.core.TestSpacerNode
import dev.babananick.birch.core.TestTextNode
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Flow (wrap) layout in [FlexLiteLayoutEngine], plus constraint fuzzing. */
class FlowLayoutTest {

    private val engine = FlexLiteLayoutEngine()

    private val fakeMeasurer = object : LayoutMeasurer {
        override fun measureText(node: BirchTextNode): LayoutSize =
            LayoutSize(node.text.length * 10f, 20f)
    }

    private fun attach(parent: BirchNode, vararg children: BirchNode) {
        children.forEachIndexed { index, child -> parent.insertChildAt(index, child) }
    }

    private fun spacer(width: Float, height: Float, modifier: Modifier = Modifier): TestSpacerNode =
        TestSpacerNode().apply {
            this.modifier = modifier.size(width.dp, height.dp)
        }

    // ---- FlowRow ----

    @Test
    fun flowRowWrapsChildrenOntoNewLinesWhenOutgrowingWidth() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        // 3x 60px children, no gap, in a 150px container: 2 per line -> 2 lines.
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        val c = spacer(60f, 20f)
        attach(flow, a, b, c)
        attach(root, flow)

        val result = engine.layout(root, 150f, 200f, fakeMeasurer)

        assertEquals(LayoutRect(0f, 0f, 60f, 20f), result.rectOf(a))
        assertEquals(LayoutRect(60f, 0f, 60f, 20f), result.rectOf(b))
        assertEquals(LayoutRect(0f, 20f, 60f, 20f), result.rectOf(c)) // wrapped
    }

    @Test
    fun flowRowAppliesMainAxisGapAndCrossAxisSpacing() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(10.dp)
            crossAxisSpacing = 30.dp
        }
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        val c = spacer(60f, 20f)
        attach(flow, a, b, c)
        attach(root, flow)

        val result = engine.layout(root, 150f, 200f, fakeMeasurer)

        assertEquals(0f, result.rectOf(a).x)
        assertEquals(70f, result.rectOf(b).x) // 60 + gap 10
        assertEquals(0f, result.rectOf(c).x) // wrapped
        assertEquals(50f, result.rectOf(c).y) // line 1 height 20 + lineGap 30
    }

    @Test
    fun flowRowAlignsItemsWithinLineOnCrossAxis() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply {
            modifier = Modifier.grow(1f)
            alignment = Alignment.Center
        }
        val a = spacer(40f, 10f)
        val b = spacer(40f, 30f)
        attach(flow, a, b)
        attach(root, flow)

        val result = engine.layout(root, 200f, 100f, fakeMeasurer)

        // same line; line cross = 30; 10px child centered at y=10
        assertEquals(10f, result.rectOf(a).y)
        assertEquals(0f, result.rectOf(b).y)
    }

    @Test
    fun flowRowChildLargerThanContainerKeepsOwnSlot() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        val huge = spacer(500f, 20f)
        val small = spacer(10f, 10f)
        attach(flow, huge, small)
        attach(root, flow)

        val result = engine.layout(root, 100f, 100f, fakeMeasurer)

        assertEquals(0f, result.rectOf(huge).x)
        // huge takes its own line; small wraps to next line at cross = 20
        assertEquals(0f, result.rectOf(small).x)
        assertEquals(20f, result.rectOf(small).y)
    }

    @Test
    fun flowRowDoesNotOverflowParentWhenParentAlignmentIsNotFill() {
        val root = TestRootNode()
        val col = dev.babananick.birch.core.TestColumnNode().apply { alignment = Alignment.Start }
        val flow = TestFlowRowNode()
        attach(flow, spacer(60f, 20f), spacer(60f, 20f), spacer(60f, 20f))
        col.insertChildAt(0, flow)
        root.insertChildAt(0, col)

        val result = engine.layout(root, 100f, 100f, fakeMeasurer)

        // flow is clamped to available width (100) and wraps, not overflowing at 180.
        assertEquals(100f, result.rectOf(flow).width)
    }

    @Test
    fun flowRowInGrownRowWrapsAtAllocatedWidthWithinPass() {
        val root = TestRootNode()
        val row = TestRowNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        val c = spacer(60f, 20f)
        attach(flow, a, b, c)
        attach(row, flow)
        attach(root, row)

        val result = engine.layout(root, 100f, 200f, fakeMeasurer)

        assertEquals(100f, result.rectOf(flow).width)
        assertEquals(0f, result.rectOf(a).y)
        assertEquals(20f, result.rectOf(b).y)
        assertEquals(40f, result.rectOf(c).y)
    }

    @Test
    fun flowRowTextChildrenRemeasureAtAllocatedWidthWithinPass() {
        val root = TestRootNode()
        val row = TestRowNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        val a = TestTextNode().apply { text = "aaaa" }
        val b = TestTextNode().apply { text = "bbbb" }
        val c = TestTextNode().apply { text = "cccc" }
        attach(flow, a, b, c)
        attach(row, flow)
        attach(root, row)

        var unboundedCalls = 0
        val boundedWidths = mutableListOf<Float>()
        val measurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize {
                unboundedCalls++
                return LayoutSize(100f, 20f)
            }

            override fun measureText(node: BirchTextNode, maxWidth: Float): LayoutSize {
                boundedWidths += maxWidth
                return LayoutSize(50f, 20f)
            }
        }
        val result = engine.layout(root, 120f, 200f, measurer)

        assertEquals(3, unboundedCalls)
        assertEquals(List(3) { 120f }, boundedWidths)
        assertEquals(0f, result.rectOf(a).y)
        assertEquals(0f, result.rectOf(b).y)
        assertEquals(20f, result.rectOf(c).y)
    }

    @Test
    fun flowRowOverflowingAtFloatMaxMainWrapsForMeasurementAndPlacement() {
        val flow = TestFlowRowNode()
        val a = spacer(2e38f, 20f)
        val b = spacer(2e38f, 20f)
        attach(flow, a, b)

        val measured = engine.measureOuterSize(
            flow,
            fakeMeasurer,
            maxWidth = Float.MAX_VALUE,
            maxHeight = Float.MAX_VALUE,
        )
        assertEquals(Float.MAX_VALUE, measured.width)
        assertEquals(40f, measured.height)

        val result = engine.layout(flow, Float.MAX_VALUE, 200f, fakeMeasurer)
        assertEquals(0f, result.rectOf(a).y)
        assertEquals(20f, result.rectOf(b).y)
        assertEquals(measured.height, result.rectOf(b).y + result.rectOf(b).height)
    }

    // ---- FlowColumn ----

    @Test
    fun flowColumnWrapsChildrenOntoNewColumnsWhenOutgrowingHeight() {
        val root = TestRootNode()
        val flow = TestFlowColumnNode().apply { modifier = Modifier.grow(1f) }
        val a = spacer(20f, 60f)
        val b = spacer(20f, 60f)
        val c = spacer(20f, 60f)
        attach(flow, a, b, c)
        attach(root, flow)

        val result = engine.layout(root, 200f, 150f, fakeMeasurer)

        assertEquals(LayoutRect(0f, 0f, 20f, 60f), result.rectOf(a))
        assertEquals(LayoutRect(0f, 60f, 20f, 60f), result.rectOf(b))
        assertEquals(LayoutRect(20f, 0f, 20f, 60f), result.rectOf(c)) // wrapped to new column
    }

    @Test
    fun flowColumnAppliesMainAxisGapAndCrossAxisSpacing() {
        val root = TestRootNode()
        val flow = TestFlowColumnNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(10.dp)
            crossAxisSpacing = 30.dp
        }
        val a = spacer(20f, 60f)
        val b = spacer(20f, 60f)
        val c = spacer(20f, 60f)
        attach(flow, a, b, c)
        attach(root, flow)

        val result = engine.layout(root, 200f, 150f, fakeMeasurer)

        assertEquals(0f, result.rectOf(a).y)
        assertEquals(70f, result.rectOf(b).y) // 60 + gap 10
        assertEquals(0f, result.rectOf(c).y) // wrapped
        assertEquals(50f, result.rectOf(c).x) // column 1 width 20 + lineGap 30
    }

    // ---- shared stack properties ----

    @Test
    fun flowContainersRespectPadding() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply {
            modifier = Modifier.grow(1f).padding(10.dp)
        }
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        attach(flow, a, b)
        attach(root, flow)

        val result = engine.layout(root, 150f, 200f, fakeMeasurer)

        assertEquals(10f, result.rectOf(a).x)
        assertEquals(10f, result.rectOf(a).y)
        assertEquals(70f, result.rectOf(b).x)
    }

    @Test
    fun flowRowIntrinsicSizeFallsBackToUnwrappedStackMeasure() {
        val root = TestRootNode()
        val flow = TestFlowRowNode()
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        attach(flow, a, b)
        attach(root, flow)

        val size = engine.measureOuterSize(flow, fakeMeasurer)
        assertEquals(120f, size.width)
        assertEquals(20f, size.height)
    }

    @Test
    fun flowChildrenWithGrowModifierDoNotCrash() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        val a = spacer(60f, 20f, Modifier.grow(1f))
        val b = spacer(60f, 20f)
        attach(flow, a, b)
        attach(root, flow)

        val result = engine.layout(root, 150f, 100f, fakeMeasurer)
        assertTrue(result.rectOf(a).width >= 0f)
        assertTrue(result.rectOf(b).width >= 0f)
    }

    // ---- constraint fuzzing ----

    @Test
    fun extremeValuesDoNotCrashOrProduceNegatives() {
        val cases = listOf(
            Triple(0f, 0f, 0f),
            Triple(1f, 1f, 1f),
            Triple(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE),
            Triple(-5f, -5f, -5f),
            Triple(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, 1f),
        )
        for ((width, height, size) in cases) {
            val root = TestRootNode()
            val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
            val a = spacer(size, size)
            val b = spacer(size, size)
            attach(flow, a, b)
            attach(root, flow)

            val result = engine.layout(root, width, height, fakeMeasurer)
            val ra = result.rectOf(a)
            val rb = result.rectOf(b)
            assertTrue(ra.width.isFinite() && ra.height.isFinite() && ra.x.isFinite() && ra.y.isFinite())
            assertTrue(rb.width.isFinite() && rb.height.isFinite() && rb.x.isFinite() && rb.y.isFinite())
            assertTrue(ra.width >= 0f && ra.height >= 0f && rb.width >= 0f && rb.height >= 0f)
        }
    }

    @Test
    fun negativeCrossAxisSpacingIsTreatedAsZero() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply {
            modifier = Modifier.grow(1f)
            crossAxisSpacing = (-50f).dp
        }
        val a = spacer(200f, 20f) // full width -> own line
        val b = spacer(200f, 20f)
        attach(flow, a, b)
        attach(root, flow)

        val result = engine.layout(root, 150f, 200f, fakeMeasurer)
        assertEquals(20f, result.rectOf(b).y) // no negative lineGap overlap
    }

    @Test
    fun emptyFlowContainerIsLegal() {
        val root = TestRootNode()
        val flow = TestFlowRowNode().apply { modifier = Modifier.grow(1f) }
        attach(root, flow)
        val result = engine.layout(root, 100f, 100f, fakeMeasurer)
        assertEquals(LayoutRect(0f, 0f, 100f, 100f), result.rectOf(flow))
    }

    @Test
    fun flowRowInsideColumnWrapsAndPushesFollowingSiblingBelow() {
        for (columnAlign in listOf(Alignment.Fill, Alignment.Start)) {
            val root = TestRootNode()
            val col = TestColumnNode().apply {
                alignment = columnAlign
                arrangement = Arrangement.spacedBy(8.dp)
            }
            val flow = TestFlowRowNode().apply {
                arrangement = Arrangement.spacedBy(6.dp)
                crossAxisSpacing = 6.dp
            }
            val a = spacer(60f, 20f)
            val b = spacer(60f, 20f)
            val c = spacer(60f, 20f)
            attach(flow, a, b, c)
            val next = spacer(100f, 20f)
            attach(col, flow, next)
            attach(root, col)

            val result = engine.layout(root, 150f, 200f, fakeMeasurer)
            val flowRect = result.rectOf(flow)
            val cRect = result.rectOf(c)
            val nextRect = result.rectOf(next)

            // 60 + 6 + 60 = 126 fits on row 1; 3rd wraps to row 2 (y = 26, bottom = 46).
            assertEquals(26f, cRect.y)
            assertTrue(flowRect.height >= 46f - 0.01f, "align=$columnAlign flow height=${flowRect.height}")
            assertTrue(nextRect.y >= cRect.y + cRect.height, "align=$columnAlign next.y=${nextRect.y} overlapped row 2 bottom=${cRect.y + cRect.height}")
            assertEquals(54f, nextRect.y)
        }
    }

    @Test
    fun flowRowInsideScrollableColumnWrapsAndPushesFollowingSiblingBelow() {
        val root = TestRootNode()
        val scroll = TestScrollNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(8.dp)
        }
        val flow = TestFlowRowNode().apply {
            arrangement = Arrangement.spacedBy(6.dp)
            crossAxisSpacing = 6.dp
        }
        val a = spacer(60f, 20f)
        val b = spacer(60f, 20f)
        val c = spacer(60f, 20f)
        attach(flow, a, b, c)
        val next = spacer(100f, 20f)
        attach(scroll, flow, next)
        attach(root, scroll)

        val result = engine.layout(root, 150f, 200f, fakeMeasurer)
        val cRect = result.rectOf(c)
        val nextRect = result.rectOf(next)

        assertEquals(26f, cRect.y)
        assertTrue(nextRect.y >= cRect.y + cRect.height, "next.y=${nextRect.y} overlapped row 2")
        assertEquals(54f, nextRect.y)
    }

    @Test
    fun flowColumnWithBoundedHeightInsideRowWrapsAndPushesFollowingSiblingRight() {
        val root = TestRootNode()
        val row = TestRowNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(10.dp)
        }
        val flowCol = TestFlowColumnNode().apply {
            modifier = Modifier.height(160.dp)
            arrangement = Arrangement.spacedBy(6.dp)
            crossAxisSpacing = 8.dp
        }
        val a = spacer(30f, 70f)
        val b = spacer(30f, 70f)
        val c = spacer(30f, 70f)
        attach(flowCol, a, b, c)
        val after = spacer(40f, 50f)
        attach(row, flowCol, after)
        attach(root, row)

        val result = engine.layout(root, 300f, 200f, fakeMeasurer)
        val flowRect = result.rectOf(flowCol)
        val cRect = result.rectOf(c)
        val afterRect = result.rectOf(after)

        // Two 70px items + 6px gap fit in 160px; 3rd wraps to column 2 at x = 30 + 8 = 38, right edge = 68.
        assertEquals(38f, cRect.x)
        assertEquals(68f, flowRect.width)
        assertTrue(afterRect.x >= cRect.x + cRect.width, "after.x=${afterRect.x} overlapped wrapped FlowColumn right=${cRect.x + cRect.width}")
        assertEquals(78f, afterRect.x)
    }

    @Test
    fun nestedColumnPropagatesWidthConstraintsToFlowRow() {
        val root = TestRootNode()
        val outer = TestColumnNode().apply { arrangement = Arrangement.spacedBy(12.dp) }
        val inner = TestColumnNode().apply { arrangement = Arrangement.spacedBy(4.dp) }
        val flow = TestFlowRowNode().apply {
            arrangement = Arrangement.spacedBy(8.dp)
            crossAxisSpacing = 8.dp
        }
        val a = spacer(50f, 20f)
        val b = spacer(50f, 20f)
        val c = spacer(50f, 20f)
        val d = spacer(50f, 20f)
        attach(flow, a, b, c, d)
        val innerSibling = spacer(40f, 16f)
        attach(inner, flow, innerSibling)
        val outerSibling = spacer(40f, 16f)
        attach(outer, inner, outerSibling)
        attach(root, outer)

        val result = engine.layout(root, 120f, 200f, fakeMeasurer)
        val flowRect = result.rectOf(flow)
        val innerRect = result.rectOf(inner)
        val outerSiblingRect = result.rectOf(outerSibling)

        // 50 + 8 + 50 = 108 <= 120 -> 2 items per row -> 2 rows = 20 + 8 + 20 = 48 height.
        assertEquals(48f, flowRect.height)
        assertEquals(52f, result.rectOf(innerSibling).y)
        assertEquals(68f, innerRect.height)
        assertEquals(80f, outerSiblingRect.y)
    }

}
