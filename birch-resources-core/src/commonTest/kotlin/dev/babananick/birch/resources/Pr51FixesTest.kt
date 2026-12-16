package dev.babananick.birch.resources

import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class Pr51FixesTest {

    @AfterTest
    fun tearDown() {
        BirchAsyncResources.reset()
    }

    @Test
    fun localeMatcherStopsAtSingletonsAndMapsLegacyAliases() {
        assertEquals("en", normalizeLocaleTag("en-u-ca-gregory"))
        assertEquals("ar", normalizeLocaleTag("ar-u-nu-arab"))
        assertEquals("en", normalizeLocaleTag("en-x-test"))
        assertEquals("he", normalizeLocaleTag("iw"))
        assertEquals("id", normalizeLocaleTag("in"))
        assertEquals("yi", normalizeLocaleTag("ji"))
        assertNull(normalizeLocaleTag("b+invalidtoolong+US"))
        assertEquals(PluralCategory.One, pluralCategory("iw", 1))
    }

    @Test
    fun pluralRulesCompactOperandsAndPrecision() {
        assertEquals(PluralCategory.Other, pluralCategoryCompact("cs", "1.5", 3))
        assertEquals(PluralCategory.Many, pluralCategoryCompact("ru", "1.1", 3))
        assertEquals(PluralCategory.One, pluralCategoryCompact("en", "0.1", 1))
        assertEquals(PluralCategory.Other, pluralCategory("ru", "103.0000000000000001"))
        assertFailsWith<IllegalArgumentException> {
            pluralCategoryCompact("en", "1", 19)
        }
    }

    @Test
    fun placeholderFormatterPrecisionAndIntegerRange() {
        assertEquals("1000000000000001.00", formatFixed(1_000_000_000_000_001.0, 2))
        assertFailsWith<IllegalArgumentException> {
            formatPlaceholders("%d", listOf(9223372036854775808.0))
        }
        assertFailsWith<IllegalArgumentException> {
            parsePlaceholders("%.20f")
        }
    }

    @Test
    fun jsonParserRejectsDeepNestingLeadingZerosAndNonFiniteNumbers() {
        val deep = "[".repeat(130) + "]".repeat(130)
        assertFailsWith<IllegalArgumentException> { parseJson(deep) }
        assertFailsWith<IllegalArgumentException> { parseJson("01") }
        assertFailsWith<IllegalArgumentException> { parseJson("-00") }
        assertFailsWith<IllegalArgumentException> { parseJson("1e500") }
    }

    @Test
    fun asyncRegistryNormalizesLocaleTagsAndRejectsMalformedChunks() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr_ca" to "fr-CA.json"))
        BirchAsyncResources.fetchOverride = { """{"strings": "bad"}""".encodeToByteArray() }
        assertFailsWith<IllegalArgumentException> {
            BirchAsyncResources.preloadLocale("fr-ca")
        }

        BirchAsyncResources.fetchOverride = { """{"strings": {"hello": "Bonjour"}}""".encodeToByteArray() }
        BirchAsyncResources.preloadLocale("fr-CA")
        assertEquals("fr-CA.json", BirchAsyncResources.localeChunkUrl("fr-CA"))
    }
}
