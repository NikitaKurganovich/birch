package dev.babananick.birch.core.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextFieldTransformationTest {
    @Test
    fun filteringPreservesDirectedCaretOffsetsAndScalesToLargePastes() {
        val buffer = TextFieldBuffer("1a2😺34".repeat(7_150), TextRange(7, 4))
        with(InputTransformations.digitsOnly()) { buffer.transformInput() }
        assertEquals("1234".repeat(7_150), buffer.asCharSequence().toString())
        assertEquals(TextRange(4, 2), buffer.selection)

        val middle = TextFieldBuffer("12x34", TextRange(3))
        with(InputTransformations.digitsOnly()) { middle.transformInput() }
        assertEquals(TextRange(2), middle.selection)
    }

    @Test
    fun chainedTransformsRunInOrderAndRegexCanRestoreOriginalSelection() {
        val buffer = TextFieldBuffer("123", TextRange(2, 1))
        val transform = InputTransformations.digitsOnly() then
            InputTransformations.maxLength(4) then InputTransformations.regex(Regex("\\d{4}"))
        buffer.append("x4x5")
        with(transform) { buffer.transformInput() }
        assertEquals("1234", buffer.asCharSequence().toString())
        assertEquals(TextRange(2, 1), buffer.selection)

        buffer.delete(0, 2)
        with(transform) { buffer.transformInput() }
        assertEquals("123", buffer.asCharSequence().toString())
        assertEquals(TextRange(2, 1), buffer.selection)
    }

    @Test
    fun inputFormattingHandlesFractionLimitsCaseExpansionAndSurrogateBoundaries() {
        val decimal = TextFieldBuffer(" x-1,2-3,,4 ", TextRange(10, 4))
        with(InputTransformations.decimal(2, allowNegative = true, decimalSeparator = ',')) {
            decimal.transformInput()
        }
        assertEquals("-1,23", decimal.asCharSequence().toString())
        assertEquals(TextRange(5, 2), decimal.selection)

        val integer = TextFieldBuffer("-12.3")
        with(InputTransformations.decimal(0)) { integer.transformInput() }
        assertEquals("12", integer.asCharSequence().toString())

        val capped = TextFieldBuffer("A😺B")
        with(InputTransformations.maxLength(2)) { capped.transformInput() }
        assertEquals("A", capped.asCharSequence().toString())
        assertEquals(TextRange(1), capped.selection)

        val case = TextFieldBuffer(" ß\r\nİ ", TextRange(2))
        val transform = InputTransformations.trimWhitespace() then
            InputTransformations.singleLine() then InputTransformations.allCaps()
        with(transform) { case.transformInput() }
        assertEquals("SSİ", case.asCharSequence().toString())
        assertEquals(TextRange(2), case.selection)
        with(InputTransformations.lowercase()) { case.transformInput() }
        assertEquals("ssi\u0307", case.asCharSequence().toString())
        assertEquals(TextRange(2), case.selection)
    }

    @Test
    fun visualMaskUsesWholeCodePointsAndBoundsPartialAndOverfullOffsets() {
        val mask = VisualTransformations.Mask("(###) ###-####")
        val partial = mask.filter("12")
        assertEquals("(12", partial.text)
        assertEquals(1, partial.offsetMapping.originalToTransformed(0))
        assertEquals(0, partial.offsetMapping.transformedToOriginal(1))
        assertMappingBounds(partial, 2)

        val placeholders = mask.copy(placeholderChar = '_').filter("12")
        assertEquals("(12_) ___-____", placeholders.text)
        assertEquals(3, placeholders.offsetMapping.originalToTransformed(2))
        assertEquals(2, placeholders.offsetMapping.transformedToOriginal(14))
        assertMappingBounds(placeholders, 2)

        val overfull = mask.filter("123456789012")
        assertEquals("(123) 456-789012", overfull.text)
        assertEquals(6, overfull.offsetMapping.originalToTransformed(3))
        assertEquals(3, overfull.offsetMapping.transformedToOriginal(4))
        assertEquals(16, overfull.offsetMapping.originalToTransformed(12))
        assertMappingBounds(overfull, 12)

        val unicode = VisualTransformations.Mask("#-#").filter("😺a")
        assertEquals("😺-a", unicode.text)
        assertEquals(3, unicode.offsetMapping.originalToTransformed(2))
        assertMappingBounds(unicode, 3)
    }

    @Test
    fun visualMaskPreservesRawCaretOffsetsThroughUnicodeAndOverflow() {
        val mask = VisualTransformations.Mask("[##]")
        val tail = "e\u0301😺אב".repeat(8_333)
        val cases = listOf(
            Triple(mask, "", ""),
            Triple(mask.copy(placeholderChar = '_'), "", "[__]"),
            Triple(mask, "😺", "[😺"),
            Triple(mask.copy(placeholderChar = '_'), "😺", "[😺_]"),
            Triple(mask, "😺א", "[😺א]"),
            Triple(mask, "😺א$tail", "[😺א]$tail"),
        )
        for ((transformation, raw, expected) in cases) {
            val display = transformation.filter(raw)
            assertEquals(expected, display.text)
            assertMappingBounds(display, raw.length)
            val mapping = display.offsetMapping
            for (offset in 0..raw.length) {
                assertEquals(offset, mapping.transformedToOriginal(mapping.originalToTransformed(offset)))
            }
        }

        val overflow = mask.filter("😺אe").offsetMapping
        assertEquals(5, overflow.originalToTransformed(3))
        assertEquals(3, overflow.transformedToOriginal(4))
    }

    @Test
    fun displayPasswordAffixesAndNumberGroupingMapCaretOffsets() {
        val password = VisualTransformations.Password().filter("a😺b")
        assertEquals("•••", password.text)
        assertEquals(1, password.offsetMapping.originalToTransformed(2))
        assertEquals(3, password.offsetMapping.transformedToOriginal(2))
        assertMappingBounds(password, 4)

        val prefix = VisualTransformations.Prefix("USD ").filter("42")
        assertEquals("USD 42", prefix.text)
        assertEquals(4, prefix.offsetMapping.originalToTransformed(0))
        assertEquals(0, prefix.offsetMapping.transformedToOriginal(3))
        assertMappingBounds(prefix, 2)

        val suffix = VisualTransformations.Suffix(" kg").filter("42")
        assertEquals("42 kg", suffix.text)
        assertEquals(2, suffix.offsetMapping.originalToTransformed(2))
        assertEquals(2, suffix.offsetMapping.transformedToOriginal(4))
        assertMappingBounds(suffix, 2)

        val grouped = VisualTransformations.NumberFormat('.', ',').filter("-1234567,089")
        assertEquals("-1.234.567,089", grouped.text)
        assertEquals(3, grouped.offsetMapping.originalToTransformed(2))
        assertEquals(2, grouped.offsetMapping.transformedToOriginal(2))
        assertEquals(2, grouped.offsetMapping.transformedToOriginal(3))
        assertMappingBounds(grouped, 12)
        assertEquals("1234x,5", VisualTransformations.NumberFormat('.', ',').filter("1234x,5").text)
    }

    private fun assertMappingBounds(result: TransformedText, originalLength: Int) {
        val mapping = result.offsetMapping
        var previous = 0
        for (offset in 0..originalLength) {
            val mapped = mapping.originalToTransformed(offset)
            assertTrue(mapped in previous..result.text.length)
            previous = mapped
        }
        previous = 0
        for (offset in 0..result.text.length) {
            val mapped = mapping.transformedToOriginal(offset)
            assertTrue(mapped in previous..originalLength)
            previous = mapped
        }
    }
}
