package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals

class PluralRangeCategoryTest {
    @Test
    fun englishAndFrenchRanges() {
        assertEquals(
            PluralCategory.Other,
            pluralRangeCategory("en", PluralCategory.One, PluralCategory.Other),
        )
        assertEquals(
            PluralCategory.Other,
            pluralRangeCategory("en", PluralCategory.One, PluralCategory.One),
        )
        assertEquals(
            PluralCategory.One,
            pluralRangeCategory("fr", PluralCategory.One, PluralCategory.One),
        )
        assertEquals(
            PluralCategory.Other,
            pluralRangeCategory("fr", PluralCategory.One, PluralCategory.Other),
        )
    }

    @Test
    fun richLocaleRangesAndRegionalMatching() {
        assertEquals(
            PluralCategory.Zero,
            pluralRangeCategory("ar", PluralCategory.Zero, PluralCategory.Two),
        )
        assertEquals(
            PluralCategory.Few,
            pluralRangeCategory("ar", PluralCategory.Few, PluralCategory.Few),
        )
        assertEquals(
            PluralCategory.One,
            pluralRangeCategory("fr-CA", PluralCategory.One, PluralCategory.One),
        )
    }

    @Test
    fun missingKeysAndUnknownLocalesFallBackToOther() {
        assertEquals(
            PluralCategory.Other,
            pluralRangeCategory("xx", PluralCategory.One, PluralCategory.One),
        )
        assertEquals(
            PluralCategory.Other,
            pluralRangeCategory("en", PluralCategory.Zero, PluralCategory.Zero),
        )
    }
}
