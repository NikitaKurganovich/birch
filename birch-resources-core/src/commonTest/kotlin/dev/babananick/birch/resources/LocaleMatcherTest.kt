package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocaleMatcherTest {
    @Test
    fun parsesLanguageScriptRegionCaseInsensitive() {
        assertEquals(LocaleTag("fr", region = "CA"), LocaleTag.parse("fr-ca"))
        assertEquals(LocaleTag("fr", region = "CA"), LocaleTag.parse("FR_rCA"))
        assertEquals(LocaleTag("zh", script = "Hans", region = "CN"), LocaleTag.parse("zh-hans-cn"))
        assertEquals(LocaleTag("zh", script = "Hant", region = "TW"), LocaleTag.parse("zh-Hant-TW"))
        assertEquals(LocaleTag("sr", script = "Latn", region = "RS"), LocaleTag.parse("b+sr+Latn+RS"))
        assertEquals("zh-Hans-CN", normalizeLocaleTag("zh_hans_cn"))
        assertNull(LocaleTag.parse(""))
        assertNull(LocaleTag.parse("1x"))
    }

    @Test
    fun fallbackChainSimple() {
        assertEquals(listOf("fr-CA", "fr"), localeFallbackChain("fr-CA"))
        assertEquals(listOf("en"), localeFallbackChain("en"))
        assertEquals(emptyList(), localeFallbackChain("nope nope"))
    }

    @Test
    fun fallbackChainScriptRegion() {
        assertEquals(
            listOf("zh-Hans-CN", "zh-Hans", "zh-CN", "zh"),
            localeFallbackChain("zh-Hans-CN"),
        )
        assertEquals(
            listOf("sr-Latn-RS", "sr-Latn", "sr-RS", "sr"),
            localeFallbackChain("sr-Latn-RS"),
        )
    }

    @Test
    fun bestMatchRespectsPriorityAndFallback() {
        val available = listOf("en", "fr", "zh-Hans", "zh-Hans-CN", "es-MX")
        assertEquals("fr", bestLocaleMatch(listOf("fr-CA", "en-US"), available))
        assertEquals("en", bestLocaleMatch(listOf("fr-CA"), listOf("en"), fallbackTag = "en"))
        assertEquals("fr", bestLocaleMatch(listOf("fr-CA"), available))
        assertEquals("zh-Hans", bestLocaleMatch(listOf("zh-Hans-TW"), available))
        assertEquals("zh-Hans-CN", bestLocaleMatch(listOf("zh-Hans-CN"), available))
        assertEquals("en", bestLocaleMatch(listOf("de-DE"), available, fallbackTag = "en-US"))
        assertNull(bestLocaleMatch(listOf("de"), listOf("fr", "en"), fallbackTag = "es"))
        // case + separator insensitivity; original spelling returned
        assertEquals("EN_us", bestLocaleMatch(listOf("en-US"), listOf("EN_us")))
    }

    @Test
    fun allMatchesKeepChainOrderWithoutDuplicates() {
        assertEquals(
            listOf("fr-CA", "fr", "en"),
            bestLocaleMatches(
                preferredTags = listOf("fr-CA"),
                availableTags = listOf("fr", "fr-CA", "en"),
                fallbackTag = "en-US",
            ),
        )
        assertEquals(
            listOf("zh-Hans-CN", "zh-Hans", "zh"),
            bestLocaleMatches(listOf("zh-Hans-CN"), listOf("zh", "zh-Hans", "zh-Hans-CN")),
        )
        // A repeated preferred tag does not duplicate matches.
        assertEquals(
            listOf("fr"),
            bestLocaleMatches(listOf("fr-CA", "fr-FR"), listOf("fr")),
        )
        assertEquals(emptyList(), bestLocaleMatches(listOf("fr"), emptyList()))
    }
}
