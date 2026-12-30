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
        assertEquals(a.payloadKey, b.payloadKey)
        assertEquals(a.payloadKey, d.payloadKey)
        assertNotEquals(a.payloadKey, c.payloadKey)
        // Byte arrays with colliding 32-bit content hashes must not share a face.
        val x = FontSource.Bytes(byteArrayOf(0, 31))
        val y = FontSource.Bytes(byteArrayOf(1, 0))
        assertEquals(x.hashCode(), y.hashCode())
        assertNotEquals(x.payloadKey, y.payloadKey)
        assertEquals("14695981039346656037_0", FontSource.Bytes(byteArrayOf()).payloadKey)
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
