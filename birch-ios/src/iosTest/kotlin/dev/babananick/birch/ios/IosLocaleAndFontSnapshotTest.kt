@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.ios.swiftui.SwiftUIBridge
import dev.babananick.birch.ios.swiftui.SwiftUINode
import dev.babananick.birch.ios.swiftui.SwiftUIPeer
import dev.babananick.birch.ios.swiftui.fillModifierInto
import dev.babananick.birch.ios.swiftui.swiftNode
import platform.UIKit.UIView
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

    @Test
    fun swiftUIModifierSnapshotPreservesLogicalAndAbsolutePaddingSeparately() {
        val node = BirchNode(BirchNodeKind.Text)
        val snapshot = SwiftUINode(kind = SwiftUINode.KIND_TEXT)
        node.modifier = Modifier
            .padding(start = 1.dp, top = 2.dp, end = 3.dp, bottom = 4.dp)
            .padding(2.dp)
            .absolutePadding(left = 4.dp, top = 5.dp, right = 6.dp, bottom = 7.dp)

        node.fillModifierInto(snapshot)

        assertEquals(3.0, snapshot.paddingStart)
        assertEquals(4.0, snapshot.paddingTop)
        assertEquals(5.0, snapshot.paddingEnd)
        assertEquals(6.0, snapshot.paddingBottom)
        assertEquals(4.0, snapshot.absolutePaddingLeft)
        assertEquals(5.0, snapshot.absolutePaddingTop)
        assertEquals(6.0, snapshot.absolutePaddingRight)
        assertEquals(7.0, snapshot.absolutePaddingBottom)
        assertEquals(10.0, snapshot.padding)
    }

    @Test
    fun swiftUIModifierSnapshotWritesScaleAndResetsToIdentity() {
        val node = BirchNode(BirchNodeKind.Text)
        val snapshot = SwiftUINode(kind = SwiftUINode.KIND_TEXT)
        node.modifier = Modifier.scale(2f, 3f)
        node.fillModifierInto(snapshot)
        assertEquals(2.0, snapshot.scaleX)
        assertEquals(3.0, snapshot.scaleY)

        node.modifier = Modifier.scale(2f).scale(1f)
        node.fillModifierInto(snapshot)
        assertEquals(1.0, snapshot.scaleX)
        assertEquals(1.0, snapshot.scaleY)
    }

    @Test
    fun swiftUITextSnapshotPrefersExplicitTextColorThenForegroundThenStyleTextColor() {
        val node = BirchNode(BirchNodeKind.Text, SwiftUIPeer(SnapshotBridge, SwiftUINode.KIND_TEXT))
        node.style = StyleSpec(
            foreground = Color(0xFFFF0000u),
            textStyle = TextStyle(color = Color(0xFF0000FFu)),
        )
        node.textStyle = TextStyle(color = Color(0xFF00FF00u))
        node.onInserted()
        assertEquals(0xFF00FF00L, node.swiftNode.foregroundArgb)

        node.textStyle = TextStyle()
        node.onUpdated()
        assertEquals(0xFFFF0000L, node.swiftNode.foregroundArgb)

        node.style = node.style.copy(foreground = null)
        node.onUpdated()
        assertEquals(0xFF0000FFL, node.swiftNode.foregroundArgb)
    }

    private object SnapshotBridge : SwiftUIBridge {
        override fun rootContainerView(): UIView = error("Text snapshots do not use a root view")
        override fun didCreate(node: SwiftUINode) = Unit
        override fun didAttach(parent: SwiftUINode, child: SwiftUINode, index: Int) = Unit
        override fun didRemoveChildren(parent: SwiftUINode, index: Int, count: Int) = Unit
        override fun didMoveChildren(parent: SwiftUINode, from: Int, to: Int, count: Int) = Unit
        override fun didUpdate(node: SwiftUINode) = Unit
        override fun didDispose(node: SwiftUINode) = Unit
    }
}
