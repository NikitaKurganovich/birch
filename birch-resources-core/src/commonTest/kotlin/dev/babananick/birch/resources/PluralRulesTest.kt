package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals

class PluralRulesTest {
    @Test
    fun englishStyle() {
        assertEquals(PluralCategory.One, pluralCategory("en", 1))
        assertEquals(PluralCategory.One, pluralCategory("en-US", 1))
        assertEquals(PluralCategory.Other, pluralCategory("en", 0))
        assertEquals(PluralCategory.Other, pluralCategory("en", 2))
        assertEquals(PluralCategory.One, pluralCategory("en", -1))
    }

    @Test
    fun french() {
        assertEquals(PluralCategory.One, pluralCategory("fr", 0))
        assertEquals(PluralCategory.One, pluralCategory("fr", 1))
        assertEquals(PluralCategory.Other, pluralCategory("fr", 2))
    }

    @Test
    fun russianSlavic() {
        fun pq(n: Int) = pluralCategory("ru", n)
        assertEquals(PluralCategory.One, pq(1))
        assertEquals(PluralCategory.One, pq(21))
        assertEquals(PluralCategory.One, pq(101))
        assertEquals(PluralCategory.Few, pq(2))
        assertEquals(PluralCategory.Few, pq(3))
        assertEquals(PluralCategory.Few, pq(4))
        assertEquals(PluralCategory.Few, pq(22))
        assertEquals(PluralCategory.Many, pq(5))
        assertEquals(PluralCategory.Many, pq(11))
        assertEquals(PluralCategory.Many, pq(12))
        assertEquals(PluralCategory.Many, pq(14))
        assertEquals(PluralCategory.Many, pq(25))
        assertEquals(PluralCategory.Many, pq(0))
    }

    @Test
    fun arabicSixCategories() {
        fun ar(n: Int) = pluralCategory("ar", n)
        assertEquals(PluralCategory.Zero, ar(0))
        assertEquals(PluralCategory.One, ar(1))
        assertEquals(PluralCategory.Two, ar(2))
        assertEquals(PluralCategory.Few, ar(3))
        assertEquals(PluralCategory.Few, ar(10))
        assertEquals(PluralCategory.Few, ar(103))
        assertEquals(PluralCategory.Many, ar(11))
        assertEquals(PluralCategory.Many, ar(99))
        assertEquals(PluralCategory.Many, ar(111))
        assertEquals(PluralCategory.Other, ar(100))
        assertEquals(PluralCategory.Other, ar(101))
        assertEquals(PluralCategory.Other, ar(102))
    }

    @Test
    fun eastAsianOtherOnly() {
        for (n in listOf(0, 1, 2, 5, 100)) {
            assertEquals(PluralCategory.Other, pluralCategory("ja", n))
            assertEquals(PluralCategory.Other, pluralCategory("zh-Hans", n))
            assertEquals(PluralCategory.Other, pluralCategory("ko", n))
        }
    }

    @Test
    fun unknownLocaleFallsBackToOther() {
        assertEquals(PluralCategory.Other, pluralCategory("xx", 1))
        assertEquals(PluralCategory.Other, pluralCategory("xx", 2))
    }
}
