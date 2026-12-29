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
    fun fallbackChainAddsLikelyScriptForMultiScriptLanguages() {
        // Scriptless tags of multi-script languages gain likely-script
        // candidates: a zh-TW user matches zh-Hant resources, not scriptless zh.
        assertEquals(
            listOf("zh-TW", "zh-Hant-TW", "zh-Hant", "zh"),
            localeFallbackChain("zh-TW"),
        )
        assertEquals(
            listOf("zh-CN", "zh-Hans-CN", "zh-Hans", "zh"),
            localeFallbackChain("zh-CN"),
        )
        assertEquals(listOf("zh", "zh-Hans"), localeFallbackChain("zh"))
        assertEquals(listOf("yue", "yue-Hant"), localeFallbackChain("yue"))
        // Single-script languages gain nothing.
        assertEquals(listOf("fr-CA", "fr"), localeFallbackChain("fr-CA"))
    }

    @Test
    fun bestMatchUsesLikelyScriptCandidates() {
        val available = listOf("en", "zh-Hans", "zh-Hant")
        assertEquals("zh-Hant", bestLocaleMatch(listOf("zh-TW"), available))
        assertEquals("zh-Hans", bestLocaleMatch(listOf("zh-CN"), available))
        assertEquals("zh-Hant", bestLocaleMatch(listOf("zh-HK"), available))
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

    @Test
    fun bestMatchFastPathAndLargeAvailableSetMatchIdentically() {
        // First-provided spelling wins when duplicate normalized keys appear in small fast path (<=16).
        assertEquals("en_US", bestLocaleMatch(listOf("en-US"), listOf("fr", "en_US", "en-us")))
        assertEquals("en", bestLocaleMatch(listOf("en"), listOf("de", "en", "fr")))

        // >16 available locales exercises the map-backed fallback path with identical semantics.
        val largeAvailable = listOf(
            "ar", "bg", "cs", "da", "de", "el", "es", "fi",
            "fr", "he", "hi", "hu", "id", "it", "ja", "ko",
            "nb", "nl", "pl", "pt-BR", "ro", "ru", "zh-Hans", "zh-Hant", "EN_us",
        )
        assertEquals("EN_us", bestLocaleMatch(listOf("en-US"), largeAvailable))
        assertEquals("zh-Hant", bestLocaleMatch(listOf("zh-TW"), largeAvailable))
        assertEquals("zh-Hans", bestLocaleMatch(listOf("zh-CN"), largeAvailable))
        assertEquals("pt-BR", bestLocaleMatch(listOf("pt-BR"), largeAvailable))
        assertEquals("de", bestLocaleMatch(listOf("de-AT"), largeAvailable))
        assertEquals("EN_us", bestLocaleMatch(listOf("sv-SE"), largeAvailable, fallbackTag = "en-US"))
    }
}
