package dev.babananick.birch.ios

import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.ios.swiftui.SwiftUINode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

class IosLocaleAndFontSnapshotTest {

    @Test
    fun appleDeviceLocaleReturnsNonNullLocale() {
        val locale = readAppleDeviceLocale()
        assertNotNull(locale)
    }

    @Test
    fun deviceLocaleDefaultAndCustomTags() {
        assertEquals(listOf("en"), DeviceLocale.Default.preferredTags)

        val custom = DeviceLocale(listOf("en-US", "fr-FR"))
        assertNotEquals(DeviceLocale.Default, custom)
        assertEquals(listOf("en-US", "fr-FR"), custom.preferredTags)
    }

    @Test
    fun appleDeviceLocaleObserverStartsAndDisposes() {
        val observer = AppleDeviceLocaleObserver()
        assertNotNull(observer.state.value)
        observer.start()
        assertNotNull(observer.state.value)
        observer.dispose()
    }

    @Test
    fun swiftUINodeFontSnapshotFieldsAreMutableAndReadable() {
        val node = SwiftUINode(kind = SwiftUINode.KIND_TEXT)
        node.fontKind = 3
        node.fontFamilyName = "Inter"
        node.fontWeight = FontWeight.Bold.ordinal
        assertEquals(3, node.fontKind)
        assertEquals("Inter", node.fontFamilyName)
        assertEquals(FontWeight.Bold.ordinal, node.fontWeight)

        node.fontKind = 4
        node.fontDataBase64 = "AQIDBA=="
        assertEquals(4, node.fontKind)
        assertEquals("AQIDBA==", node.fontDataBase64)

        val named = FontSource.Named("Inter")
        assertEquals("Inter", named.familyName)
        val system = FontSource.System(FontFamily.Serif)
        assertEquals(FontFamily.Serif, system.family)
    }
}
