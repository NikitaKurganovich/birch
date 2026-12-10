package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LocalizedResourceResolverTest {
    @Test
    fun resolvesLocalizedStringsWithRegionalMatchingReorderAndFormatting() {
        val translations = mapOf(
            "en" to "Hello, %1\$s! (%2\$d pts)",
            "fr" to "%2\$d pts pour %1\$s",
            "fr-CA" to "%2\$d pts pour %1\$s, eh",
            "de" to "Hallo %1\$s! (%2\$d Punkte)",
        )
        val args = listOf("Alice", 42)
        assertEquals(
            "Hello, Alice! (42 pts)",
            resolveString(translations, ResourceEnvironment(localeTags = listOf("en-US")), args),
        )
        assertEquals(
            "42 pts pour Alice, eh",
            resolveString(translations, ResourceEnvironment(localeTags = listOf("fr-CA")), args),
        )
        assertEquals(
            "42 pts pour Alice",
            resolveString(translations, ResourceEnvironment(localeTags = listOf("fr-FR")), args),
        )
    }

    @Test
    fun localePriorityAndFallbackLocale() {
        val translations = mapOf("en" to "English", "fr" to "French", "de" to "German")
        assertEquals(
            "French",
            resolveString(translations, ResourceEnvironment(localeTags = listOf("fr-CA", "de-DE")), fallbackLocale = null),
        )
        assertEquals(
            "German",
            resolveString(translations, ResourceEnvironment(localeTags = listOf("es")), fallbackLocale = "de"),
        )
        assertNull(resolveString(translations, ResourceEnvironment(localeTags = listOf("es")), fallbackLocale = null))
        assertNull(resolveString(emptyMap(), ResourceEnvironment(localeTags = listOf("en"))))
    }

    @Test
    fun matchingTemplateWithBadArgumentsDoesNotSilentlyFallBack() {
        assertFailsWith<IllegalArgumentException> {
            resolveString(mapOf("en" to "Hello %1\$s %2\$d"), args = listOf("x", "not-an-int"))
        }
        assertFailsWith<IllegalArgumentException> {
            resolveString(mapOf("en" to "Hello %1\$s %2\$d"), args = listOf("x"))
        }
    }

    @Test
    fun resolvesEnglishPlurals() {
        val en = mapOf(
            PluralCategory.One to "%1\$d pt for %2\$s",
            PluralCategory.Other to "%1\$d pts for %2\$s",
        )
        val translations = mapOf("en" to en)
        fun render(n: Int) = resolvePlural(
            translations,
            quantity = n,
            environment = ResourceEnvironment(localeTags = listOf("en-US")),
            args = listOf(n, "Alice"),
        )
        assertEquals("1 pt for Alice", render(1))
        assertEquals("0 pts for Alice", render(0))
        assertEquals("2 pts for Alice", render(2))
    }

    @Test
    fun pluralUsesMatchedLocaleRulesAndCategoryFallback() {
        val fr = mapOf(
            PluralCategory.One to "%1\$d point",
            PluralCategory.Other to "%1\$d points",
            // French Many exists in CLDR cardinal for 1_000_000; deliberately omitted -> Other.
        )
        val ru = mapOf(
            PluralCategory.One to "%1\$d один",
            PluralCategory.Few to "%1\$d несколько",
            PluralCategory.Many to "%1\$d много",
            PluralCategory.Other to "%1\$d другие",
        )
        val translations = mapOf("fr" to fr, "ru" to ru)
        fun render(locale: String, n: Int) = resolvePlural(
            translations,
            quantity = n,
            environment = ResourceEnvironment(localeTags = listOf(locale)),
            args = listOf(n),
        )
        assertEquals("1 point", render("fr-CA", 1))
        assertEquals("1000000 points", render("fr", 1000000)) // Many omitted -> Other
        assertEquals("1 один", render("ru-RU", 1))
        assertEquals("2 несколько", render("ru", 2))
        assertEquals("5 много", render("ru", 5))
    }

    @Test
    fun pluralRequiresSomeTemplateForSelectedLocale() {
        assertNull(
            resolvePlural(
                mapOf("en" to emptyMap()),
                quantity = 1,
                environment = ResourceEnvironment(localeTags = listOf("en")),
            ),
        )
        val otherOnly = mapOf("en" to mapOf(PluralCategory.Other to "%1\$d"))
        assertEquals(
            "2",
            resolvePlural(otherOnly, quantity = 2, args = listOf(2)),
        )
    }

    @Test
    fun pluralFallsBackAcrossLocaleChainPerCategory() {
        val translations = mapOf(
            "fr" to mapOf(
                PluralCategory.One to "%1\$d point",
                PluralCategory.Other to "%1\$d points",
            ),
            // Regional override ships only the singular; plural quantities must
            // fall through to the base locale instead of returning null.
            "fr-CA" to mapOf(PluralCategory.One to "%1\$d point, eh"),
        )
        fun render(locale: String, n: Int) = resolvePlural(
            translations,
            quantity = n,
            environment = ResourceEnvironment(localeTags = listOf(locale)),
            args = listOf(n),
        )
        assertEquals("1 point, eh", render("fr-CA", 1))
        assertEquals("2 points", render("fr-CA", 2))
        assertEquals("0 point", render("fr-FR", 0))
    }

    @Test
    fun resolvesLocalizedStringArrays() {
        val translations = mapOf(
            "en" to listOf("One", "Two"),
            "fr" to listOf("Un", "Deux"),
        )
        assertEquals(listOf("Un", "Deux"), resolveStringArray(translations, ResourceEnvironment(localeTags = listOf("fr-CA"))))
        assertEquals(listOf("One", "Two"), resolveStringArray(translations, ResourceEnvironment(localeTags = listOf("en-US"))))
        assertNull(resolveStringArray(translations, ResourceEnvironment(localeTags = listOf("de")), fallbackLocale = null))
    }
}
