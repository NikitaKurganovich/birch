package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlaceholderAstTest {
    @Test
    fun parsesLiteralPercentAndTypedArguments() {
        val parts = parsePlaceholders("Hello %1\$s! (%2\$d pts) 100%% total %3\$.2f")
        val arguments = parts.filterIsInstance<PlaceholderPart.Argument>()
        assertEquals(3, arguments.size)
        assertEquals(PlaceholderType.String, arguments[0].type)
        assertEquals(1, arguments[0].argumentIndex)
        assertTrue(arguments[0].explicitlyIndexed)
        assertEquals(PlaceholderType.Integer, arguments[1].type)
        assertEquals(2, arguments[1].argumentIndex)
        assertEquals(PlaceholderType.Float, arguments[2].type)
        assertEquals(3, arguments[2].argumentIndex)
        assertEquals(2, arguments[2].precision)
        assertTrue(parts.filterIsInstance<PlaceholderPart.Percent>().isNotEmpty())
        assertTrue(parts.filterIsInstance<PlaceholderPart.Literal>().any { it.text.contains("Hello ") })
    }

    @Test
    fun implicitExplicitAndReorderedSignaturesMatch() {
        val explicit = placeholderSignature("Hello, %1\$s! (%2\$d pts)")
        assertEquals(
            mapOf(1 to PlaceholderType.String, 2 to PlaceholderType.Integer),
            explicit,
        )
        assertEquals(explicit, placeholderSignature("Hello, %s! (%d pts)"))
        assertEquals(explicit, placeholderSignature("%2\$d pts for %1\$s"))
        assertEquals(explicit, placeholderSignature("%1\$s %1\$s %2\$d"))
        assertEquals(mapOf(1 to PlaceholderType.Float), placeholderSignature("Total %1\$.2f"))
        assertEquals(emptyMap(), placeholderSignature("100%% ready"))
    }

    @Test
    fun rejectsConflictsAndMalformedPlaceholders() {
        assertFailsWith<IllegalArgumentException> { placeholderSignature("%1\$s %1\$d") }
        assertFailsWith<IllegalArgumentException> { placeholderSignature("%q") }
        assertFailsWith<IllegalArgumentException> { placeholderSignature("%1\$") }
        assertFailsWith<IllegalArgumentException> { placeholderSignature("%") }
        assertFailsWith<IllegalArgumentException> { placeholderSignature("%1\$.2d") }
    }

    @Test
    fun validatesLocalizationSignatureAgainstBase() {
        val base = "Hello, %1\$s! (%2\$d pts)"
        assertEquals(emptyList(), validatePlaceholderCompatibility(base, base, key = "welcome"))
        assertEquals(
            emptyList(),
            validatePlaceholderCompatibility(base, "%2\$d pts for %1\$s", key = "welcome"),
        )
        assertEquals(
            emptyList(),
            validatePlaceholderCompatibility(base, "Bonjour %1\$s! (%2\$d points)", key = "welcome"),
        )
        assertEquals(
            emptyList(),
            validatePlaceholderCompatibility(
                "Total: %1\$.2f",
                "Total: %1\$.4f",
                key = "total",
            ),
        )
    }

    @Test
    fun validationDiagnosticsCatchMissingExtraAndTypeMismatch() {
        val base = "Hello, %1\$s! (%2\$d pts)"
        val missing = validatePlaceholderCompatibility(base, "Hello, %1\$s!", key = "welcome")
        assertTrue(missing.any { it.startsWith("welcome:") && it.contains("missing argument 2") }, missing.toString())

        val extra = validatePlaceholderCompatibility(base, base + " %3\$s", key = "welcome")
        assertTrue(extra.any { it.contains("extra argument 3") }, extra.toString())

        val mismatched = validatePlaceholderCompatibility(base, "Hello, %1\$s! (%2\$s pts)", key = "welcome")
        assertTrue(
            mismatched.any { it.contains("argument 2 type mismatch") && it.contains("Integer") && it.contains("String") },
            mismatched.toString(),
        )

        val percentOnly = validatePlaceholderCompatibility("100%% ready", "100%% ready", key = "ready")
        assertEquals(emptyList(), percentOnly)
        assertTrue(validatePlaceholderCompatibility("%1\$s", "%1\$s").isEmpty())
    }

    @Test
    fun invalidBaseOrLocalizedTemplatesReturnDiagnosticsNotThrow() {
        val invalidLocalized = validatePlaceholderCompatibility("%1\$s", "%1\$x", key = "k")
        assertEquals(1, invalidLocalized.size)
        assertTrue(invalidLocalized.single().startsWith("k:"))

        val invalidBase = validatePlaceholderCompatibility("%1\$s %1\$d", "%1\$s")
        assertEquals(1, invalidBase.size)
        assertTrue(invalidBase.single().contains("base argument 1"), invalidBase.single())
    }
}
