package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals

/** Spot checks across CLDR rule shapes; full CLDR sample sweep runs against generated tables. */
class CldrCoverageTest {
    @Test
    fun czechCardinalRules() {
        fun cs(n: String) = pluralCategory("cs", n)
        assertEquals(PluralCategory.One, cs("1"))
        assertEquals(PluralCategory.Few, cs("2"))
        assertEquals(PluralCategory.Few, cs("3"))
        assertEquals(PluralCategory.Few, cs("4"))
        assertEquals(PluralCategory.Other, cs("5"))
        assertEquals(PluralCategory.Many, cs("1.0"))
        assertEquals(PluralCategory.Many, cs("1.5"))
    }

    @Test
    fun polishCardinalRules() {
        fun pl(n: String) = pluralCategory("pl", n)
        assertEquals(PluralCategory.One, pl("1"))
        assertEquals(PluralCategory.Few, pl("2"))
        assertEquals(PluralCategory.Few, pl("4"))
        assertEquals(PluralCategory.Many, pl("5"))
        assertEquals(PluralCategory.Many, pl("12"))
        assertEquals(PluralCategory.Few, pl("22"))
    }

    @Test
    fun welshSixCategories() {
        fun cy(n: Int) = pluralCategory("cy", n)
        assertEquals(PluralCategory.Zero, cy(0))
        assertEquals(PluralCategory.One, cy(1))
        assertEquals(PluralCategory.Two, cy(2))
        assertEquals(PluralCategory.Few, cy(3))
        assertEquals(PluralCategory.Other, cy(4))
        assertEquals(PluralCategory.Many, cy(6))
    }

    @Test
    fun regionalAndScriptMatching() {
        assertEquals(PluralCategory.Other, pluralCategory("pt-PT", 0)) // pt-PT differs from pt-BR
        assertEquals(PluralCategory.One, pluralCategory("pt-BR", 0))
        assertEquals(PluralCategory.Other, pluralCategory("zh-Hans-CN", 1))
    }

    @Test
    fun compactExponentRules() {
        assertEquals(PluralCategory.Many, pluralCategoryCompact("ca", "1", 6)) // 1c6
        assertEquals(PluralCategory.Other, pluralCategoryCompact("ca", "1", 3)) // 1c3
        assertEquals(PluralCategory.Many, pluralCategoryCompact("fr", "1.1", 6)) // 1.1c6
    }

    @Test
    fun frenchMillionMany() {
        assertEquals(PluralCategory.Many, pluralCategory("fr", 1000000))
        assertEquals(PluralCategory.Other, pluralCategory("fr", 1000))
    }
}
