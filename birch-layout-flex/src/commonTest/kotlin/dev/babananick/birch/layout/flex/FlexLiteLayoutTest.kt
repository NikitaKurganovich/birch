package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.ui.AlignElement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.ScaleElement
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlexLiteLayoutTest {

    private val engine = FlexLiteLayoutEngine()

    private fun text(value: String, modifier: Modifier = Modifier): FlexTestTextNode =
        FlexTestTextNode().apply {
            text = value
            this.modifier = modifier
        }

    @Test
    fun defaultTextMeasurerUsesZeroIntrinsicSize() {
        val defaultMeasurer = object : LayoutMeasurer {}
        val label = text("label")
        val paddedLabel = text("padded", Modifier.padding(all = 5.dp))
        val root = FlexTestColumnNode().apply { alignment = Alignment.Start }
        attach(root, label, paddedLabel)

        assertEquals(LayoutSize.Zero, defaultMeasurer.measureText(label))
        assertEquals(LayoutSize.Zero, defaultMeasurer.measureText(label, 100f))

        val result = engine.layout(root, 200f, 100f, defaultMeasurer)
        assertEquals(0f, result.rectOf(label).width)
        assertEquals(0f, result.rectOf(label).height)
        assertEquals(10f, result.rectOf(paddedLabel).width)
        assertEquals(10f, result.rectOf(paddedLabel).height)
    }

    @Test
    fun columnArrangementsDistributeSpaceAlongVerticalAxis() {
        fun layoutColumn(arrangement: Arrangement): List<LayoutRect> {
            val root = FlexTestRootNode()
            val col = FlexTestColumnNode().apply {
                this.arrangement = arrangement
                this.alignment = Alignment.Start
                this.modifier = Modifier.grow(1f)
            }
            val a = spacer(40f, 20f)
            val b = spacer(40f, 20f)
            attach(col, a, b)
            attach(root, col)
            val result = engine.layout(root, 200f, 100f, fakeTextMeasurer)
            return listOf(result.rectOf(a), result.rectOf(b))
        }

        // Start: y = 0, 20
        val start = layoutColumn(Arrangement.Start)
        assertEquals(0f, start[0].y)
        assertEquals(20f, start[1].y)

        // SpacedBy(10): y = 0, 30
        val spaced = layoutColumn(Arrangement.spacedBy(10.dp))
        assertEquals(0f, spaced[0].y)
        assertEquals(30f, spaced[1].y)

        // Center: remaining = 60 -> offset = 30 -> y = 30, 50
        val center = layoutColumn(Arrangement.Center)
        assertEquals(30f, center[0].y)
        assertEquals(50f, center[1].y)

        // End: offset = 60 -> y = 60, 80
        val end = layoutColumn(Arrangement.End)
        assertEquals(60f, end[0].y)
        assertEquals(80f, end[1].y)

        // SpaceBetween: gap = 60 -> y = 0, 80
        val between = layoutColumn(Arrangement.SpaceBetween)
        assertEquals(0f, between[0].y)
        assertEquals(80f, between[1].y)

        // SpaceAround: free = 60, n = 2 -> offset = 15, gap = 30 -> y = 15, 65
        val around = layoutColumn(Arrangement.SpaceAround)
        assertEquals(15f, around[0].y)
        assertEquals(65f, around[1].y)

        // SpaceEvenly: free = 60, n = 2 -> offset = 20, gap = 20 -> y = 20, 60
        val evenly = layoutColumn(Arrangement.SpaceEvenly)
        assertEquals(20f, evenly[0].y)
        assertEquals(60f, evenly[1].y)
    }

    @Test
    fun rowCrossAxisAlignmentAndSpacedByOverride() {
        val root = FlexTestRootNode()
        val row = FlexTestRowNode().apply {
            modifier = Modifier.size(200.dp, 100.dp)
            alignment = Alignment.Start
            arrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        }
        val a = spacer(30f, 20f)
        val b = spacer(40f, 30f)
        attach(row, a, b)
        attach(root, row)

        val result = engine.layout(root, 200f, 100f, fakeTextMeasurer)
        assertEquals(LayoutRect(0f, 80f, 30f, 20f), result.rectOf(a))
        assertEquals(LayoutRect(40f, 70f, 40f, 30f), result.rectOf(b))

        // Alignment.Center & Alignment.Fill
        val centerRow = FlexTestRowNode().apply {
            modifier = Modifier.size(200.dp, 100.dp)
            alignment = Alignment.Center
        }
        val c = spacer(20f, 40f)
        attach(centerRow, c)
        val centerRes = engine.layoutSubtree(centerRow, LayoutRect(0f, 0f, 200f, 100f), fakeTextMeasurer)
        assertEquals(LayoutRect(0f, 30f, 20f, 40f), centerRes.rectOf(c))

        centerRow.alignment = Alignment.Fill
        val fillRes = engine.layoutSubtree(centerRow, LayoutRect(0f, 0f, 200f, 100f), fakeTextMeasurer)
        assertEquals(LayoutRect(0f, 0f, 20f, 100f), fillRes.rectOf(c))
    }

    @Test
    fun growWeightsDistributeRemainingSpaceAndAllowShrinkingScrollViewport() {
        val root = FlexTestRootNode()
        val col = FlexTestColumnNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(10.dp)
        }
        val header = spacer(100f, 30f)
        val scroll = FlexTestScrollNode().apply {
            modifier = Modifier.grow(1f)
            arrangement = Arrangement.spacedBy(5.dp)
        }
        attach(scroll, *Array(10) { text("item $it") })
        val footer = FlexTestSpacerNode().apply { modifier = Modifier.grow(2f) }
        attach(col, header, scroll, footer)
        attach(root, col)

        // Total height = 300. Gaps = 2 * 10 = 20. Header = 30. Remaining = 250.
        // scroll gets 250 * 1/3, footer gets 250 * 2/3.
        // Importantly, scroll content height is 10 * 20 + 9 * 5 = 245, which is larger
        // than its allocated viewport (~83.33), verifying grow shrinks below intrinsic.
        val result = engine.layout(root, 200f, 300f, fakeTextMeasurer)
        val scrollRect = result.rectOf(scroll)
        val footerRect = result.rectOf(footer)
        assertEquals(250f / 3f, scrollRect.height, 0.01f)
        assertEquals(500f / 3f, footerRect.height, 0.01f)
        assertEquals(245f, result.contentHeightOf(scroll), 0.01f)
    }

    @Test
    fun rowGrowAndPaddingStayFiniteAcrossExtremeConstraints() {
        val row = FlexTestRowNode().apply {
            modifier = Modifier.padding(2.dp)
            arrangement = Arrangement.spacedBy(3.dp)
        }
        val fixed = spacer(20f, 5f)
        val first = text("", Modifier.grow(1f))
        val second = text("x".repeat(10_001), Modifier.grow(2f))
        attach(row, fixed, first, second)
        for (width in listOf(-1f, 0f, 1f, 120f, Int.MAX_VALUE.toFloat())) {
            val result = engine.layoutSubtree(row, LayoutRect(0f, 0f, width, 60f), fakeTextMeasurer)
            val a = result.rectOf(first)
            val b = result.rectOf(second)
            assertTrue(a.width.isFinite() && b.width.isFinite() && b.x.isFinite())
            assertEquals(((width - 30f).coerceAtLeast(0f) * (1f / 3f)), a.width)
            assertEquals(a.width * 2, b.width)
            assertEquals(a.x + (a.width + 3f), b.x)
        }
    }

    @Test
    fun boxOverlayAnchorsAndGrowFill() {
        val box = FlexTestBoxNode().apply {
            modifier = Modifier.padding(10.dp).size(220.dp, 120.dp)
            alignment = Alignment2D.Center
        }
        val centered = spacer(20f, 20f)
        val topEnd = spacer(30f, 10f, Modifier.then(AlignElement(Alignment2D.TopEnd)))
        val bottomStart = spacer(30f, 10f, Modifier.then(AlignElement(Alignment2D.BottomStart)))
        val fill = FlexTestSpacerNode().apply { modifier = Modifier.grow(1f) }
        attach(box, centered, topEnd, bottomStart, fill)

        // Inner rect is (10, 10, 200, 100)
        val result = engine.layoutSubtree(box, LayoutRect(0f, 0f, 220f, 120f), fakeTextMeasurer)
        assertEquals(LayoutRect(100f, 50f, 20f, 20f), result.rectOf(centered))
        assertEquals(LayoutRect(180f, 10f, 30f, 10f), result.rectOf(topEnd))
        assertEquals(LayoutRect(10f, 100f, 30f, 10f), result.rectOf(bottomStart))
        assertEquals(LayoutRect(10f, 10f, 200f, 100f), result.rectOf(fill))
    }

    @Test
    fun absolutePaddingAddsPhysicalInsetsToLogicalPadding() {
        val modifier = Modifier.padding(start = 2.dp, end = 5.dp)
            .absolutePadding(left = 7.dp, top = 4.dp, right = 11.dp, bottom = 3.dp)
        val label = text("Hello", modifier)

        assertEquals(LayoutInsets(9f, 4f, 16f, 3f), modifier.toLayoutSpec().padding)
        assertEquals(LayoutSize(75f, 27f), engine.measureOuterSize(label, fakeTextMeasurer))
    }

    @Test
    fun rtlMixedLogicalAndAbsolutePaddingSwapsOnlyLogicalEdges() {
        val mixed = Modifier.padding(start = 12.dp).absolutePadding(left = 5.dp)
        assertEquals(LayoutInsets(17f, 0f, 0f, 0f), mixed.toLayoutSpec(isRtl = false).padding)
        assertEquals(LayoutInsets(5f, 0f, 12f, 0f), mixed.toLayoutSpec(isRtl = true).padding)

        val root = FlexTestRootNode()
        val column = FlexTestColumnNode().apply {
            modifier = mixed
            alignment = Alignment.Start
        }
        val child = spacer(20f, 10f)
        attach(column, child)
        attach(root, column)

        val ltr = engine.layout(root, 100f, 40f, fakeTextMeasurer)
        assertEquals(17f, ltr.rectOf(child).x)

        val perNodeRtlMeasurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize = fakeTextMeasurer.measureText(node)
            override fun isRtl(node: BirchNode): Boolean = node === column
        }
        val perNode = engine.layout(root, 100f, 40f, perNodeRtlMeasurer)
        assertEquals(5f, perNode.rectOf(child).x)
        // Right inset is 12f in RTL, so a Fill child width is 100 - 5 - 12 = 83f.
        column.alignment = Alignment.Fill
        val fillRtl = engine.layout(root, 100f, 40f, perNodeRtlMeasurer)
        assertEquals(LayoutRect(5f, 0f, 83f, 10f), fillRtl.rectOf(child))
    }

    @Test
    fun paddingAndSizeModifiersComposeWithNativeOuterOverride() {
        val label = text("Hello", Modifier.padding(start = 4.dp, top = 6.dp, end = 4.dp, bottom = 6.dp))
        val explicitLabel = text("Hello", Modifier.width(120.dp).height(44.dp))
        val button = FlexTestButtonNode().apply {
            attach(this, text("Go"))
        }

        // Built-in measurement: "Hello" = 50x20 + padding(8x12) = 58x32
        assertEquals(LayoutSize(58f, 32f), engine.measureOuterSize(label, fakeTextMeasurer))
        // Explicit size overrides intrinsic + padding
        assertEquals(LayoutSize(120f, 44f), engine.measureOuterSize(explicitLabel, fakeTextMeasurer))

        // Native outer measurement override (e.g. GtkLabel/GtkButton)
        val nativeMeasurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize = LayoutSize(50f, 20f)
            override fun measureNativeOuter(node: BirchNode): LayoutSize? = when (node) {
                is BirchTextNode -> LayoutSize(64f, 28f)
                is FlexTestButtonNode -> LayoutSize(88f, 40f)
                else -> null
            }
        }
        assertEquals(LayoutSize(64f, 28f), engine.measureOuterSize(label, nativeMeasurer))
        assertEquals(LayoutSize(120f, 44f), engine.measureOuterSize(explicitLabel, nativeMeasurer))
        assertEquals(LayoutSize(88f, 40f), engine.measureOuterSize(button, nativeMeasurer))
    }

    @Test
    fun lazyListHasZeroIntrinsicSizeAndRespectsGrowAndExplicitSize() {
        val emptyLazy = FlexTestLazyListNode()
        assertEquals(LayoutSize.Zero, engine.measureOuterSize(emptyLazy, fakeTextMeasurer))

        val explicitLazy = FlexTestLazyListNode().apply {
            modifier = Modifier.size(320.dp, 240.dp)
        }
        assertEquals(LayoutSize(320f, 240f), engine.measureOuterSize(explicitLazy, fakeTextMeasurer))

        val root = FlexTestRootNode()
        val col = FlexTestColumnNode().apply { modifier = Modifier.grow(1f) }
        val header = spacer(100f, 40f)
        val grownLazy = FlexTestLazyListNode().apply { modifier = Modifier.grow(1f) }
        val footer = spacer(100f, 60f)
        attach(col, header, grownLazy, footer)
        attach(root, col)

        val result = engine.layout(root, 400f, 300f, fakeTextMeasurer)
        assertEquals(LayoutRect(0f, 40f, 400f, 200f), result.rectOf(grownLazy))
    }

    @Test
    fun lazySlotMeasuresAndLaysOutInBothOrientations() {
        val vSlot = BirchLazySlotNode().apply { orientation = Orientation.Vertical }
        val va = spacer(30f, 20f)
        val vb = spacer(50f, 25f)
        attach(vSlot, va, vb)

        assertEquals(LayoutSize(50f, 45f), engine.measureOuterSize(vSlot, fakeTextMeasurer))
        val vRes = engine.layoutSubtree(vSlot, LayoutRect(10f, 20f, 100f, 45f), fakeTextMeasurer)
        assertEquals(LayoutRect(10f, 20f, 100f, 20f), vRes.rectOf(va))
        assertEquals(LayoutRect(10f, 40f, 100f, 25f), vRes.rectOf(vb))

        val hSlot = BirchLazySlotNode().apply { orientation = Orientation.Horizontal }
        val ha = spacer(30f, 20f)
        val hb = spacer(50f, 40f)
        attach(hSlot, ha, hb)

        assertEquals(LayoutSize(80f, 40f), engine.measureOuterSize(hSlot, fakeTextMeasurer))
        val hRes = engine.layoutSubtree(hSlot, LayoutRect(5f, 10f, 80f, 60f), fakeTextMeasurer)
        assertEquals(LayoutRect(5f, 10f, 30f, 60f), hRes.rectOf(ha))
        assertEquals(LayoutRect(35f, 10f, 50f, 60f), hRes.rectOf(hb))
    }

    @Test
    fun nestedColumnsReuseIdenticalTextMeasurementsWithinOnePass() {
        val root = FlexTestRootNode()
        var parent: BirchNode = root
        repeat(5) {
            val column = FlexTestColumnNode()
            attach(parent, column)
            parent = column
        }
        attach(parent, *Array(100) { FlexTestTextNode() })
        var calls = 0
        val measurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize = error("unexpected unbounded request")
            override fun measureText(node: BirchTextNode, maxWidth: Float): LayoutSize {
                assertEquals(300f, maxWidth)
                calls++
                return LayoutSize(10f, 10f)
            }
        }
        val result = engine.layout(root, 300f, 2000f, measurer)
        assertEquals(990f, result.rectOf(parent.childAt(99)).y)
        assertEquals(100, calls, "Identical measurement requests per pass")
    }

    @Test
    fun measurementsRefreshForDifferentConstraintsWithinOnePass() {
        val root = FlexTestRootNode()
        val row = FlexTestRowNode().apply { modifier = Modifier.grow(1f) }
        val column = FlexTestColumnNode().apply {
            modifier = Modifier.grow(1f)
            alignment = Alignment.Start
        }
        val label = text("x")
        attach(column, label)
        attach(row, column)
        attach(root, row)

        var unboundedCalls = 0
        val boundedWidths = mutableListOf<Float>()
        val measurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize {
                unboundedCalls++
                return LayoutSize(200f, 20f)
            }

            override fun measureText(node: BirchTextNode, maxWidth: Float): LayoutSize {
                boundedWidths += maxWidth
                return LayoutSize(minOf(200f, maxWidth), 40f)
            }
        }
        val result = engine.layout(root, 120f, 200f, measurer)
        assertEquals(40f, result.rectOf(label).height)
        assertEquals(120f, result.rectOf(label).width)
        assertEquals(1, unboundedCalls)
        assertEquals(listOf(120f), boundedWidths)
    }

    @Test
    fun nativeOverrideMeasurementsRefreshForDifferentWidthsWithinPass() {
        val root = FlexTestRootNode()
        val row = FlexTestRowNode().apply { modifier = Modifier.grow(1f) }
        val column = FlexTestColumnNode().apply {
            modifier = Modifier.grow(1f)
            alignment = Alignment.Start
        }
        val label = text("x")
        attach(column, label)
        attach(row, column)
        attach(root, row)

        var unboundedCalls = 0
        val boundedWidths = mutableListOf<Float>()
        val nativeMeasurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize = error("native override expected")
            override fun measureNativeOuter(node: BirchNode): LayoutSize? =
                if (node is BirchTextNode) {
                    unboundedCalls++
                    LayoutSize(200f, 20f)
                } else null

            override fun measureNativeOuter(node: BirchNode, maxWidth: Float): LayoutSize? =
                if (node is BirchTextNode) {
                    boundedWidths += maxWidth
                    LayoutSize(minOf(200f, maxWidth), 30f)
                } else null
        }
        val result = engine.layout(root, 120f, 200f, nativeMeasurer)
        assertEquals(120f, result.rectOf(label).width)
        assertEquals(30f, result.rectOf(label).height)
        assertEquals(1, unboundedCalls)
        assertEquals(listOf(120f), boundedWidths)
    }

    @Test
    fun measurementsRefreshAfterContentChangesAcrossPasses() {
        val root = FlexTestRootNode()
        val column = FlexTestColumnNode().apply { alignment = Alignment.Start }
        val label = FlexTestTextNode().apply { text = "a" }
        attach(column, label)
        attach(root, column)

        var calls = 0
        val measurer = object : LayoutMeasurer {
            override fun measureText(node: BirchTextNode): LayoutSize {
                calls++
                return LayoutSize(node.text.length * 10f, 20f)
            }
        }
        assertEquals(10f, engine.layout(root, 300f, 200f, measurer).rectOf(label).width)
        label.text = "abc"
        val second = engine.layout(root, 300f, 200f, measurer)
        assertEquals(30f, second.rectOf(label).width)

        val extra = FlexTestTextNode().apply { text = "zz" }
        attach(column, extra)
        val third = engine.layout(root, 300f, 200f, measurer)
        assertEquals(30f, third.rectOf(label).width)
        assertEquals(20f, third.rectOf(extra).width)
        assertEquals(20f, third.rectOf(extra).y)
        assertEquals(4, calls)
        assertTrue(third.rectOf(label).height > 0f)
    }

    @Test
    fun scaleElementReflectsTheCurrentResolvedModifier() {
        val node = FlexTestTextNode().apply { modifier = Modifier.scale(2f).scale(3f) }
        assertEquals(ScaleElement(3f, 3f), node.scaleElement())

        node.modifier = Modifier.scale(2f).scale(1f)
        assertNull(node.scaleElement())
    }
}
