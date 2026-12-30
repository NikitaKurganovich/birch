package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class FlexLiteTextFieldTest {
    private val engine = FlexLiteLayoutEngine()
    private val headless = object : LayoutMeasurer {}

    @Test
    fun fallbackUsesMinimumLinesAndVerticalPaddingWithinTheAvailableSize() {
        val field = object : BirchTextFieldNode() {}
        assertEquals(LayoutSize(200f, 20f), engine.measureOuterSize(field, headless))

        field.value = "a".repeat(10_000)
        field.minLines = 3
        field.maxLines = 5
        field.textStyle = TextStyle(lineHeight = 24.dp)
        field.modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
        assertEquals(LayoutSize(200f, 88f), engine.measureOuterSize(field, headless))
        assertEquals(
            LayoutSize(120f, 45f),
            engine.measureOuterSize(field, headless, maxWidth = 120f, maxHeight = 45f),
        )
        assertEquals(LayoutSize.Zero, engine.measureOuterSize(field, headless, maxWidth = -1f, maxHeight = 0f))

        field.modifier = field.modifier.width(240.dp)
        assertEquals(LayoutSize(240f, 88f), engine.measureOuterSize(field, headless))
    }

    @Test
    fun fallbackClampsLongMixedUnicodeInputToAvailableBoundsWithOneLine() {
        val field = object : BirchTextFieldNode() {}.apply {
            value = "אe\u0301😀".repeat(10_000)
            minLines = 1
            maxLines = 1
        }
        assertEquals(50_000, field.value.length)

        for ((bound, expected) in listOf(
            0f to LayoutSize.Zero,
            1f to LayoutSize(1f, 1f),
            Int.MAX_VALUE.toFloat() to LayoutSize(200f, 20f),
        )) {
            assertEquals(expected, engine.measureOuterSize(field, headless, maxWidth = bound, maxHeight = bound))
        }
    }

    @Test
    fun singleLineAndLineCountLimitsKeepHeightFinite() {
        val field = object : BirchTextFieldNode() {}.apply {
            minLines = Int.MAX_VALUE
            maxLines = 4
            textStyle = TextStyle(fontSize = 20.dp)
        }
        assertEquals(LayoutSize(200f, 100f), engine.measureOuterSize(field, headless))

        field.singleLine = true
        assertEquals(LayoutSize(200f, 25f), engine.measureOuterSize(field, headless))

        field.singleLine = false
        field.maxLines = Int.MAX_VALUE
        field.textStyle = TextStyle(lineHeight = Float.MAX_VALUE.dp)
        assertEquals(LayoutSize(200f, Float.MAX_VALUE), engine.measureOuterSize(field, headless))

        field.minLines = -1
        field.maxLines = 0
        field.textStyle = TextStyle(lineHeight = (-3).dp, fontSize = 0.dp)
        assertEquals(LayoutSize(200f, 20f), engine.measureOuterSize(field, headless))
    }

    @Test
    fun prefersNativeOuterSizeAndKeepsExplicitDimensions() {
        val field = object : BirchTextFieldNode() {}.apply {
            modifier = Modifier.padding(12.dp)
        }
        val measuredWidths = mutableListOf<Float>()
        val native = object : LayoutMeasurer {
            override fun measureNativeOuter(node: BirchNode): LayoutSize {
                assertSame(field, node)
                return LayoutSize(80f, 33f)
            }

            override fun measureNativeOuter(node: BirchNode, maxWidth: Float): LayoutSize {
                measuredWidths += maxWidth
                return measureNativeOuter(node)
            }
        }

        assertEquals(LayoutSize(80f, 33f), engine.measureOuterSize(field, native))
        assertEquals(LayoutSize(80f, 33f), engine.measureOuterSize(field, native, maxWidth = 100f))
        field.modifier = field.modifier.size(120.dp, 40.dp)
        assertEquals(LayoutSize(120f, 40f), engine.measureOuterSize(field, native))
        assertEquals(listOf(100f, 120f), measuredWidths)
    }
}
