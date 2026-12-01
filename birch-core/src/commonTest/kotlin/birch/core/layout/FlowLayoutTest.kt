package birch.core.layout

import birch.core.BirchNode
import birch.core.BirchTextNode
import birch.core.TestFlowColumnNode
import birch.core.TestFlowRowNode
import birch.core.TestRootNode
import birch.core.TestSpacerNode
import birch.core.ui.Alignment
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.padding
import birch.core.ui.grow
import birch.core.ui.size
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
        val col = birch.core.TestColumnNode().apply { alignment = Alignment.Start }
        val flow = TestFlowRowNode()
        attach(flow, spacer(60f, 20f), spacer(60f, 20f), spacer(60f, 20f))
        col.insertChildAt(0, flow)
        root.insertChildAt(0, col)

        val result = engine.layout(root, 100f, 100f, fakeMeasurer)

        // flow is clamped to available width (100) and wraps, not overflowing at 180.
        assertTrue(result.rectOf(flow).width <= 100f + 0.01f, "flow width ${result.rectOf(flow).width} exceeds 100")
        assertEquals(100f, result.rectOf(flow).width)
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

}
