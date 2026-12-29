package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlaceholderFormatterTest {
    @Test
    fun implicitAndPositionalStrings() {
        assertEquals("Hello, Alice! (42 pts)", formatPlaceholders("Hello, %s! (%d pts)", listOf("Alice", 42)))
        assertEquals(
            "Hello, Alice! (42 pts)",
            formatPlaceholders("Hello, %1\$s! (%2\$d pts)", listOf("Alice", 42)),
        )
        // positional reorder + reuse
        assertEquals("42 pts for Alice", formatPlaceholders("%2\$d pts for %1\$s", listOf("Alice", 42)))
        assertEquals("Alice Alice", formatPlaceholders("%1\$s %1\$s", listOf("Alice")))
        // Explicit `n$` doesn't advance implicit numbering; implicit placeholders start at argument 1.
        assertEquals("a a b", formatPlaceholders("%1\$s %s %s", listOf("a", "b")))
        assertEquals("b a", formatPlaceholders("%2\$s %s", listOf("a", "b")))
        assertEquals("null", formatPlaceholders("%s", listOf(null)))
    }

    @Test
    fun integerTypes() {
        assertEquals("1", formatPlaceholders("%d", listOf(1)))
        assertEquals("1", formatPlaceholders("%d", listOf(1.0))) // Kotlin/JS cannot distinguish source `1.0` from `1`.
        assertEquals("1", formatPlaceholders("%d", listOf(1L)))
        assertEquals("1", formatPlaceholders("%d", listOf(1.toShort())))
        assertEquals("1", formatPlaceholders("%d", listOf(1.toByte())))
        assertEquals("-5", formatPlaceholders("%1\$d", listOf(-5)))
    }

    @Test
    fun fixedFloats() {
        assertEquals("Total: 3.50", formatPlaceholders("Total: %.2f", listOf(3.5)))
        assertEquals("Total: 3.50", formatPlaceholders("Total: %1\$.2f", listOf(3.5)))
        assertEquals("Total: 3.50", formatPlaceholders("Total: %1\$.2f", listOf(3.5f)))
        assertEquals("3.141593", formatPlaceholders("%f", listOf(3.14159265)))
        assertEquals("3.14", formatPlaceholders("%.2f", listOf(3.14159)))
        assertEquals("1.00", formatPlaceholders("%.2f", listOf(1)))
        assertEquals("1.50", formatFixed(1.5, 2))
        assertEquals("1.50", formatFixed(1.5, 2))
        assertEquals("2", formatFixed(1.5, 0))      // half away from zero
        assertEquals("-2", formatFixed(-1.5, 0))
        assertEquals("-1.50", formatFixed(-1.5, 2))
        assertEquals("0.10", formatFixed(0.1, 2))
        assertEquals("0.30", formatFixed(0.1 + 0.2, 2))
        assertEquals("1.01", formatFixed(1.005 + 1e-9, 2))
        assertEquals("100.00", formatFixed(100.0, 2))
        assertEquals("NaN", formatFixed(Double.NaN, 2))
        assertEquals("Infinity", formatFixed(Double.POSITIVE_INFINITY, 2))
    }

    @Test
    fun percentLiteralConsumesNoArgument() {
        assertEquals("100% ready", formatPlaceholders("100%% ready", emptyList()))
        assertEquals("100% ready 5", formatPlaceholders("100%% ready %d", listOf(5)))
        assertEquals("%", formatPlaceholders("%%", emptyList()))
    }

    @Test
    fun errorsAreDeterministic() {
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%s %s", listOf("a")) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%1\$s", emptyList()) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%2\$s", listOf("a")) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%d", listOf("x")) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%d", listOf(1.5)) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%f", listOf("x")) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%q", listOf("x")) }
        assertFailsWith<IllegalArgumentException> { formatPlaceholders("%", listOf("x")) }
    }

    @Test
    fun canonicalTranslationExamples() {
        // Hello, %1$s! (%2$d pts) -> Hello, %1$s! (%2$lld pts) Apple; here Kotlin typed
        assertEquals(
            "Hello, Alice! (42 pts)",
            formatPlaceholders("Hello, %1\$s! (%2\$d pts)", listOf("Alice", 42)),
        )
        assertEquals(
            "Total: 3.14",
            formatPlaceholders("Total: %1\$.2f", listOf(3.14159)),
        )
    }

    @Test
    fun formatFixedHandlesOverflowAndSignedZero() {
        // Rounding to zero drops the sign.
        assertEquals("0.00", formatFixed(-0.001, 2))
        assertEquals("-0.50", formatFixed(-0.5, 2))
        // Values beyond Long range must not saturate into garbage digits.
        assertEquals("100000000000000000000.00", formatFixed(1e20, 2))
        assertEquals("12500000000000000000.00", formatFixed(1.25e19, 2))
        assertEquals("100000000000000000000", formatFixed(1e20, 0))
        // Carry propagation through the digit string.
        assertEquals("100000000000000000000.00", formatFixed(99999999999999999999.99, 2))
    }

    @Test
    fun plainStringsWithoutPercentUseFastPathWithoutPollutingTemplateCache() {
        // Formatting >512 unique plain labels (larger than the 512-entry AST cache) must
        // return the original string directly and leave subsequent formatted templates working.
        for (i in 0 until 600) {
            val label = "Plain label number $i"
            assertEquals(label, formatPlaceholders(label, emptyList()))
            assertEquals(label, formatPlaceholders(label, listOf("ignored")))
        }
        assertEquals("Hello, Alice! (7)", formatPlaceholders("Hello, %1\$s! (%2\$d)", listOf("Alice", 7)))
        assertEquals("100%", formatPlaceholders("100%%", emptyList()))
    }
}
