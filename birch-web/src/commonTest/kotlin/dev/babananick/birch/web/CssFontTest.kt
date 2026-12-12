package dev.babananick.birch.web

import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CssFontTest {

    @Test
    fun systemAndNamedFamilies() {
        assertEquals("serif", cssFontFamilyForStyle(FontSource.System(FontFamily.Serif), null))
        assertEquals("monospace", cssFontFamilyForStyle(FontSource.System(FontFamily.Monospace), FontFamily.Default))
        assertEquals("\"Inter SemiBold\"", cssFontFamilyForStyle(FontSource.Named("Inter SemiBold"), FontFamily.Serif))
    }

    @Test
    fun fontFamilyFallbackAndStringHandle() {
        assertEquals("serif", cssFontFamilyForStyle(null, FontFamily.Serif))
        assertEquals("\"My Font\"", cssFontFamilyForStyle(FontSource.PlatformHandle("My Font"), null))
        assertEquals("system-ui, sans-serif", cssFontFamilyForStyle(FontSource.PlatformHandle(42), null))
    }

    @Test
    fun fontDataUrlSniffsMime() {
        assertTrue(fontDataUrl(byteArrayOf(0, 1, 0, 0)).startsWith("data:font/ttf;base64,"))
        assertTrue(fontDataUrl("wOF2".encodeToByteArray()).startsWith("data:font/woff2;base64,"))
        assertTrue(fontDataUrl("OTTO".encodeToByteArray()).startsWith("data:font/otf;base64,"))
        assertContains(fontDataUrl(byteArrayOf(0, 1, 0, 0)), "AAEAAA")
    }

    @Test
    fun bytesFamilyUsesHint() {
        val css = cssFontFamilyForStyle(FontSource.Bytes(byteArrayOf(0, 1, 0, 0), familyHint = "Inter"), null)
        assertEquals("\"Inter\"", css)
    }

    @Test
    fun bytesWithoutHintGetsStableUnsignedFamilyName() {
        val first = cssFontFamilyForStyle(FontSource.Bytes(byteArrayOf(0, 1, 0, 0)), null)
        val second = cssFontFamilyForStyle(FontSource.Bytes(byteArrayOf(0, 1, 0, 0)), null)
        val changed = cssFontFamilyForStyle(FontSource.Bytes(byteArrayOf(0, 2, 0, 0)), null)

        assertEquals(first, second)
        assertTrue(Regex("\"BirchFont-[0-9a-f]+\"").matches(first.orEmpty()), "unexpected family: $first")
        assertTrue(first != changed)
    }
}
