package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals

class OrdinalCategoryTest {
    @Test
    fun englishOrdinals() {
        fun en(n: Int) = ordinalCategory("en", n)
        assertEquals(PluralCategory.One, en(1))
        assertEquals(PluralCategory.Two, en(2))
        assertEquals(PluralCategory.Few, en(3))
        assertEquals(PluralCategory.Other, en(4))
        assertEquals(PluralCategory.Other, en(11))
        assertEquals(PluralCategory.Other, en(12))
        assertEquals(PluralCategory.Other, en(13))
        assertEquals(PluralCategory.One, en(21))
        assertEquals(PluralCategory.Two, en(22))
        assertEquals(PluralCategory.Few, en(23))
        assertEquals(PluralCategory.One, en(101))
    }

    @Test
    fun frenchAndSwedishAndUkrainian() {
        assertEquals(PluralCategory.One, ordinalCategory("fr", 1))
        assertEquals(PluralCategory.Other, ordinalCategory("fr", 2))

        assertEquals(PluralCategory.One, ordinalCategory("sv", 1))
        assertEquals(PluralCategory.One, ordinalCategory("sv", 2))
        assertEquals(PluralCategory.Other, ordinalCategory("sv", 3))
        assertEquals(PluralCategory.Other, ordinalCategory("sv", 4))

        assertEquals(PluralCategory.Few, ordinalCategory("uk", 3))
        assertEquals(PluralCategory.Few, ordinalCategory("uk", 23))
        assertEquals(PluralCategory.Other, ordinalCategory("uk", 13))
    }

    @Test
    fun otherOnlyLocalesAndUnknowns() {
        assertEquals(PluralCategory.Other, ordinalCategory("cs", 1))
        assertEquals(PluralCategory.Other, ordinalCategory("ja", 1))
        assertEquals(PluralCategory.Other, ordinalCategory("xx", 1))
    }
}
