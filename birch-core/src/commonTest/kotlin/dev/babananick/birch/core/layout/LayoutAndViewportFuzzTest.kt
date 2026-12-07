package dev.babananick.birch.core.layout

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.RecompositionBudgetHarness
import dev.babananick.birch.core.TestBoxNode
import dev.babananick.birch.core.TestButtonNode
import dev.babananick.birch.core.TestColumnNode
import dev.babananick.birch.core.TestLazyListNode
import dev.babananick.birch.core.TestRootNode
import dev.babananick.birch.core.TestRowNode
import dev.babananick.birch.core.TestScrollNode
import dev.babananick.birch.core.TestSpacerNode
import dev.babananick.birch.core.TestTextNode
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyViewportWindow
import dev.babananick.birch.core.lazy.LazyListScopeImpl
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LayoutAndViewportFuzzTest {

    private val engine = FlexLiteLayoutEngine()

    private val measurer = object : LayoutMeasurer {
        override fun measureText(node: BirchTextNode): LayoutSize =
            LayoutSize(node.text.length * 8f, 18f)
    }

    private fun assertValidRect(rect: LayoutRect, context: String) {
        assertTrue(rect.x.isFinite(), "$context x not finite: ${rect.x}")
        assertTrue(rect.y.isFinite(), "$context y not finite: ${rect.y}")
        assertTrue(rect.width.isFinite() && rect.width >= 0f, "$context invalid width: ${rect.width}")
        assertTrue(rect.height.isFinite() && rect.height >= 0f, "$context invalid height: ${rect.height}")
    }

    @Test
    fun flexLiteLayoutHandlesBoundaryConstraintsNegativeValuesAndHugeText() {
        val boundaryDimensions = listOf(
            0f,
            1f,
            -1f,
            -1_000f,
            Int.MIN_VALUE.toFloat(),
            Int.MAX_VALUE.toFloat(),
            Float.NaN,
            Float.POSITIVE_INFINITY,
        )
        val strings = listOf("", "A", "W".repeat(20_000))
        val arrangements = listOf(
            Arrangement.Start,
            Arrangement.End,
            Arrangement.Center,
            Arrangement.SpaceBetween,
            Arrangement.SpaceAround,
            Arrangement.SpaceEvenly,
            Arrangement.spacedBy(0.dp),
            Arrangement.spacedBy((-10).dp),
            Arrangement.spacedBy(Int.MAX_VALUE.dp),
            Arrangement.spacedBy(Float.NaN.dp),
        )

        for (dim in boundaryDimensions) {
            for (arr in arrangements) {
                for (align in Alignment.entries) {
                    val root = TestRootNode()
                    val col = TestColumnNode().apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.padding(dim.dp).grow(dim)
                    }
                    val row = TestRowNode().apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.size(dim.dp, dim.dp).grow(Float.MAX_VALUE)
                    }
                    val box = TestBoxNode().apply {
                        alignment = Alignment2D.Center
                        modifier = Modifier.padding(dim.dp)
                    }
                    val scroll = TestScrollNode().apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.grow(1f)
                    }
                    val texts = strings.map { s ->
                        TestTextNode().apply {
                            text = s
                            modifier = Modifier.padding(dim.dp).scale(dim)
                        }
                    }
                    val btn = TestButtonNode().apply {
                        insertChildAt(0, TestTextNode().apply { text = strings.last() })
                    }
                    val spacer = TestSpacerNode().apply {
                        modifier = Modifier.size(dim.dp, dim.dp)
                    }

                    texts.forEachIndexed { idx, t -> row.insertChildAt(idx, t) }
                    box.insertChildAt(0, spacer)
                    scroll.insertChildAt(0, btn)
                    col.insertChildAt(0, row)
                    col.insertChildAt(1, box)
                    col.insertChildAt(2, scroll)
                    root.insertChildAt(0, col)
                    root.insertChildAt(1, TestLazyListNode())

                    val result = engine.layout(root, dim, dim, measurer)
                    for ((node, rect) in result.bounds) {
                        assertValidRect(rect, "dim=$dim arr=$arr align=$align node=${node::class.simpleName}")
                    }
                    val scrollH = result.contentHeightOf(scroll)
                    assertTrue(scrollH.isFinite() && scrollH >= 0f)
                }
            }
        }
    }

    @Test
    fun lazyViewportWindowFuzzHandlesExtremeOverscanExtentsAndScrollOffsets() {
        val counts = listOf(0, 1, -5, 250)
        val overscans = listOf(0, 1, -10, Int.MAX_VALUE)
        val floats = listOf(0f, 1f, -50f, Int.MAX_VALUE.toFloat(), Float.NaN, Float.POSITIVE_INFINITY)

        for (count in counts) {
            val provider = if (count <= 0) {
                LazyItemProvider.Empty
            } else {
                LazyListScopeImpl().apply {
                    items(count, key = { "k-$it" }) {}
                }.build()
            }
            for (overscan in overscans) {
                for (value in floats) {
                    val viewport = LazyViewportWindow()
                    viewport.configure(
                        itemCount = count,
                        gap = value,
                        overscan = overscan,
                        estimatedItemSize = value,
                        orientation = Orientation.Vertical,
                        viewportSize = value,
                        provider = provider,
                    )
                    val range = viewport.computeActiveRange()
                    if (count <= 0) {
                        assertTrue(range.isEmpty())
                    } else {
                        assertTrue(!range.isEmpty(), "count=$count overscan=$overscan value=$value produced empty range")
                        assertTrue(range.first >= 0)
                        assertTrue(range.last < count)
                        if (overscan == Int.MAX_VALUE) {
                            assertEquals(0 until count, range)
                        }
                    }

                    viewport.setScrollOffset(value)
                    assertTrue(viewport.scrollOffset.isFinite() && viewport.scrollOffset >= 0f)
                    viewport.scrollToItem(Int.MIN_VALUE, value)
                    viewport.scrollToItem(Int.MAX_VALUE, value)
                    assertTrue(viewport.scrollOffset.isFinite() && viewport.scrollOffset >= 0f)

                    if (count > 0) {
                        viewport.recordMeasurementAndAnchor(0, value)
                        assertTrue(viewport.totalContentSize().isFinite() && viewport.totalContentSize() >= 0f)
                    }
                    val snap = viewport.computeLayoutInfo(provider)
                    assertTrue(snap.totalContentSize.isFinite() && snap.totalContentSize >= 0f)
                }
            }
        }
    }

    @Test
    fun extremeStateMutationsConvergeWithinCappedRecompositionBudget() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var label by mutableStateOf("")
            var pad by mutableStateOf(0.dp)
            var sizeDim by mutableStateOf(0.dp)
            var spacing by mutableStateOf(0.dp)
            var scaleFactor by mutableStateOf(1f)

            harness.setContent {
                Column(arrangement = Arrangement.spacedBy(spacing)) {
                    Box(modifier = Modifier.padding(pad).size(sizeDim, sizeDim).scale(scaleFactor)) {
                        Row(arrangement = Arrangement.spacedBy(spacing)) {
                            Button(onClick = {}) {
                                Text(label)
                            }
                            Spacer(Modifier.size(sizeDim, sizeDim))
                        }
                    }
                }
            }

            val cases = listOf(
                Triple("", (-10).dp, 0.dp),
                Triple("X".repeat(15_000), 1.dp, 1.dp),
                Triple("Max", Int.MAX_VALUE.dp, Int.MAX_VALUE.dp),
                Triple("Negative", (-500).dp, (-1).dp),
            )
            for ((nextLabel, nextPad, nextSize) in cases) {
                label = nextLabel
                pad = nextPad
                sizeDim = nextSize
                spacing = nextPad
                scaleFactor = if (nextSize.value <= 0f) -2f else 2f
                val frames = harness.pumpFrames(maxFrames = 10)
                assertTrue(frames <= 2, "Expected <= 2 recomposition frames, took $frames")
            }

            harness.dispose()
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }
}
