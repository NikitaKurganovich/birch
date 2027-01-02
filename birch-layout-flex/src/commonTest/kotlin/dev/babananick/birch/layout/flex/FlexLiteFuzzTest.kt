package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import kotlin.test.Test
import kotlin.test.assertTrue

class FlexLiteFuzzTest {

    private val engine = FlexLiteLayoutEngine()

    private val measurer = object : LayoutMeasurer {
        override fun measureText(node: BirchNode): LayoutSize =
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
                    val root = BirchRootNode()
                    val col = BirchNode(BirchNodeKind.Column).apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.padding(dim.dp).grow(dim)
                    }
                    val row = BirchNode(BirchNodeKind.Row).apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.size(dim.dp, dim.dp).grow(Float.MAX_VALUE)
                    }
                    val box = BirchNode(BirchNodeKind.Box).apply {
                        alignment2D = Alignment2D.Center
                        modifier = Modifier.padding(dim.dp)
                    }
                    val scroll = BirchNode(BirchNodeKind.Scroll).apply {
                        arrangement = arr
                        alignment = align
                        modifier = Modifier.grow(1f)
                    }
                    val texts = strings.map { s ->
                        BirchNode(BirchNodeKind.Text).apply {
                            text = s
                            modifier = Modifier.padding(dim.dp).scale(dim)
                        }
                    }
                    val btn = BirchNode(BirchNodeKind.Button).apply {
                        attach(this, BirchNode(BirchNodeKind.Text).apply { text = strings.last() })
                    }
                    val spacer = BirchNode(BirchNodeKind.Spacer).apply {
                        modifier = Modifier.size(dim.dp, dim.dp)
                    }

                    attach(row, *texts.toTypedArray())
                    attach(box, spacer)
                    attach(scroll, btn)
                    attach(col, row, box, scroll)
                    attach(root, col, BirchLazyListNode())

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
}
