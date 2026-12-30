package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldLabelPosition
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class LayeredTextFieldLayoutTest {
    private val engine = FlexLiteLayoutEngine()
    private val measurer = object : LayoutMeasurer by fakeTextMeasurer {
        override fun measureNativeOuter(node: BirchNode): LayoutSize? =
            if (node is BirchTextFieldNode) LayoutSize(32f, 20f) else null
    }
    private val surface = SolidColor(Color(221, 229, 237))
    private val indicator = Color(23, 55, 87)

    @Test
    fun filledSurfaceContainsLabelAndInputRowWithFullWidthIndicator() = runTest {
        val harness = textFieldHarness()
        try {
            harness.setContent {
                TextField(
                    value = "",
                    onValueChange = {},
                    label = { Text("Label") },
                    placeholder = { Text("Hint") },
                    leadingIcon = { Text("L") },
                    prefix = { Text("P") },
                    suffix = { Text("S") },
                    trailingIcon = { Text("T") },
                    supportingText = { Text("Help") },
                    style = StyleSpec(background = surface, borderColor = indicator),
                )
            }
            harness.pump(maxFrames = 10)
            val field = harness.root.children.single()
            val size = engine.measureOuterSize(field, measurer)
            assertEquals(200f, size.width)
            val result = engine.layout(field, 320f, size.height, measurer)
            val chrome = result.rectMatching { it.style.background == surface }
            val line = result.rectMatching { it.style.background == SolidColor(indicator) }
            val editor = result.rectMatching { it is BirchTextFieldNode }
            val label = result.textRect("Label")
            val hint = result.textRect("Hint")

            assertTrue(chrome.height >= 48f, "Filled surface is at least 48dp tall")
            assertEquals(320f, chrome.width)
            assertEquals(chrome.x, line.x)
            assertEquals(chrome.width, line.width)
            assertEquals(chrome.bottom, line.bottom)
            assertEquals(1f, line.height)
            assertTrue(result.textRect("Help").y >= chrome.bottom + 4f)
            assertTrue(label.bottom <= editor.y)
            assertTrue(editor.bottom <= line.y)
            assertEquals(editor.x, hint.x)
            assertEquals(editor.y, hint.y)
            assertTrue(result.textRect("L").right <= result.textRect("P").x)
            assertTrue(result.textRect("P").right <= editor.x)
            assertTrue(editor.right <= result.textRect("S").x)
            assertTrue(result.textRect("S").right <= result.textRect("T").x)
            assertTrue(hint.right <= editor.right)
        } finally {
            harness.dispose()
        }
        assertEquals(0, harness.root.childCount)
    }

    @Test
    fun outlinedFloatingLabelCrossesBorderWhileAboveLabelClearsIt() = runTest {
        val harness = textFieldHarness()
        try {
            for (position in TextFieldLabelPosition.entries) {
                harness.setContent {
                    OutlinedTextField(
                        value = "",
                        onValueChange = {},
                        label = { Text("Label") },
                        labelPosition = position,
                        style = StyleSpec(borderColor = indicator),
                    )
                }
                harness.pump(maxFrames = 10)
                val field = harness.root.children.single()
                val size = engine.measureOuterSize(field, measurer)
                val result = engine.layout(field, size.width, size.height, measurer)
                val outline = result.rectMatching { it.style.borderColor == indicator && it.style.borderWidth == 1.dp }
                val editor = result.rectMatching { it is BirchTextFieldNode }
                val label = result.textRect("Label")

                assertEquals(200f, outline.width, "$position outline width")
                assertEquals(48f, outline.height, "$position outline height")
                assertTrue(editor.y >= label.bottom, "$position editor clears the label")
                assertTrue(editor.bottom <= outline.bottom, "$position editor fits the outline")
                if (position == TextFieldLabelPosition.Floating) {
                    val chip = result.rectMatching { (it.style.background as? Paint.Solid)?.color?.alpha == 1f }
                    assertTrue(chip.y < outline.y && outline.y < chip.bottom)
                    assertTrue(chip.contains(label.x, label.y))
                    assertTrue(label.y >= 0f)
                } else {
                    assertTrue(label.bottom < outline.y)
                }
            }
        } finally {
            harness.dispose()
        }
        assertEquals(0, harness.root.childCount)
    }

    @Test
    fun outlinedMultilineEditorClearsFloatingLabelAndGrowsOutline() = runTest {
        val harness = textFieldHarness()
        try {
            val (oneLineHeight, threeLineHeight) = listOf(1, 3).map { minLines ->
                harness.setContent {
                    OutlinedTextField(
                        value = "",
                        onValueChange = {},
                        label = { Text("Label") },
                        placeholder = { Text("Hint") },
                        minLines = minLines,
                        style = StyleSpec(borderColor = indicator),
                    )
                }
                harness.pump(maxFrames = 10)
                val field = harness.root.children.single()
                val size = engine.measureOuterSize(field, fakeTextMeasurer)
                val result = engine.layout(field, size.width, size.height, fakeTextMeasurer)
                val outline = result.rectMatching { it.style.borderColor == indicator && it.style.borderWidth == 1.dp }
                val editor = result.rectMatching { it is BirchTextFieldNode }
                val label = result.textRect("Label")
                val hint = result.textRect("Hint")

                assertEquals(minLines * 20f, editor.height)
                assertTrue(label.bottom <= editor.y)
                assertTrue(outline.y <= editor.y && editor.bottom <= outline.bottom)
                assertEquals(editor.x, hint.x)
                assertEquals(editor.y, hint.y)
                outline.height
            }
            assertTrue(threeLineHeight > oneLineHeight)
        } finally {
            harness.dispose()
        }
    }

    private fun textFieldHarness(): StandaloneRendererHarness {
        val factory = object : WidgetFactory by FlexTestWidgetFactory {
            override fun textField(): BirchTextFieldNode = object : BirchTextFieldNode() {}
        }
        return StandaloneRendererHarness(factory, onClickButton = {})
    }

    private fun LayoutResult.rectMatching(predicate: (BirchNode) -> Boolean): LayoutRect =
        rectOf(bounds.keys.single(predicate))

    private fun LayoutResult.textRect(text: String): LayoutRect =
        rectMatching { it is BirchTextNode && it.text == text }

    private val LayoutRect.right: Float get() = x + width
    private val LayoutRect.bottom: Float get() = y + height
}
