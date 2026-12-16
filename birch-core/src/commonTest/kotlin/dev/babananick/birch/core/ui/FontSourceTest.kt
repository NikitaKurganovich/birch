package dev.babananick.birch.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FontSourceTest {
    @Test
    fun bytesEqualsByContent() {
        val a = FontSource.Bytes(byteArrayOf(1, 2, 3), familyHint = "Inter")
        val b = FontSource.Bytes(byteArrayOf(1, 2, 3), familyHint = "Inter")
        val c = FontSource.Bytes(byteArrayOf(1, 2, 4), familyHint = "Inter")
        val d = FontSource.Bytes(byteArrayOf(1, 2, 3), familyHint = "Other")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun systemDefaultsToDefaultFamily() {
        assertEquals(FontFamily.Default, FontSource.System().family)
    }

    @Test
    fun textStyleFontSourceDefaultsNullAndMerges() {
        val base = TextStyle(fontSize = 18.dp, fontFamily = FontFamily.Serif)
        assertEquals(null, base.fontSource)

        val custom = FontSource.Named("Inter SemiBold")
        val merged = base.merge(TextStyle(fontSource = custom))
        assertEquals(custom, merged.fontSource)
        assertEquals(FontFamily.Serif, merged.fontFamily) // FontFamily preserved
        assertEquals(custom, merged.merge(TextStyle(fontWeight = FontWeight.Bold)).fontSource)
        assertEquals(custom, merged.merge(TextStyle(fontSource = null)).fontSource)

        val overriddenByFamily = merged.merge(TextStyle(fontFamily = FontFamily.Monospace))
        assertEquals(null, overriddenByFamily.fontSource)
        assertEquals(FontFamily.Monospace, overriddenByFamily.fontFamily)
    }
}
