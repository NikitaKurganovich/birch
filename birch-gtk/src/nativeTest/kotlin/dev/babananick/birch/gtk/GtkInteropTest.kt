@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_init_check
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_set_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_main_context_iteration
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_count
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_sink
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_has_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_measure
import dev.babananick.birch.interop.BirchScreen
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private data class GtkInteropProps(
    val title: String,
    val confirmOpen: Boolean,
)

private interface GtkInteropEvents {
    fun onAction()
}

private fun drainGlib(steps: Int = 25) {
    repeat(steps) {
        if (birch_gtk_main_context_iteration(0) == 0) return
    }
}

class GtkInteropTest {

    @Test
    fun scopedCssTokensAvoidGlobalDefineColorPollution() {
        val cssA = buildScopedThemeTokensCss(1L, DeviceTheme.Light, BirchPresetThemes.Light)
        val cssB = buildScopedThemeTokensCss(2L, DeviceTheme.Dark, BirchPresetThemes.Dark)
        assertContains(cssA, ".birch-s1.birch-root")
        assertContains(cssB, ".birch-s2.birch-root")
        assertFalse(cssA.contains("@define-color"))
        assertFalse(cssA.contains("window.birch-window"))
        assertFalse(buildEmbeddedBaseStylesheet().contains("window.birch-window"))
    }

    @Test
    fun multiMountIsolationNativeSlotMeasurementAndLifecycle() {
        if (!requireGtkDisplay()) return
        val display = birch_gtk_display_get_default()

        val nativeSlotLabel = birch_gtk_label_new("Native GTK4 Slot Content")!!
        birch_gtk_object_ref_sink(nativeSlotLabel)
        val replacementSlotLabel = birch_gtk_label_new("Replaced GTK4 Slot")!!
        birch_gtk_object_ref_sink(replacementSlotLabel)

        val screen = BirchScreen<GtkInteropProps, GtkInteropEvents>("gtk-interop") { props, _ ->
            var localClicks by remember { mutableStateOf(0) }
            BackHandler(enabled = props.confirmOpen) {
                localClicks += 10
            }
            Column(
                modifier = Modifier.padding(8.dp),
                arrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("${props.title}:$localClicks")
                NativeSlot("native-widget", modifier = Modifier.padding(4.dp))
                Button(onClick = { localClicks++ }) {
                    Text("Inc")
                }
            }
        }

        val events = object : GtkInteropEvents {
            override fun onAction() {}
        }

        val host1 = BirchGtk.mountWidget(
            screen = screen,
            initialProps = GtkInteropProps("First", confirmOpen = true),
            events = events,
            display = display,
            theme = BirchPresetThemes.Light,
            deviceTheme = DeviceTheme.Light,
            slots = mapOf("native-widget" to nativeSlotLabel),
        )
        val host2 = BirchGtk.mountWidget(
            screen = screen,
            initialProps = GtkInteropProps("Second", confirmOpen = false),
            events = events,
            display = display,
            theme = BirchPresetThemes.Dark,
            deviceTheme = DeviceTheme.Dark,
        )

        try {
            assertNotEquals(host1.sessionId, host2.sessionId)
            assertEquals(1, birch_gtk_widget_has_css_class(host1.widget, "birch-s${host1.sessionId}"))
            assertEquals(1, birch_gtk_widget_has_css_class(host2.widget, "birch-s${host2.sessionId}"))
            assertEquals(2, sharedEmbeddedBaseRefCount(display))
            assertEquals(2, BirchGtkRuntime.runtime.activeMountCount)

            // Native GTK4 widget inside Birch NativeSlot must have a non-null parent & positive measurement
            assertNotNull(birch_gtk_widget_get_parent(nativeSlotLabel))
            memScoped {
                val minW = alloc<IntVar>()
                val natW = alloc<IntVar>()
                birch_gtk_widget_measure(host1.widget, 0, -1, minW.ptr, natW.ptr)
                // host1 root delegates natural size through children; check slot container directly via parent
                val slotHostContainer = birch_gtk_widget_get_parent(nativeSlotLabel)!!
                birch_gtk_widget_measure(slotHostContainer, 0, -1, minW.ptr, natW.ptr)
                assertTrue(natW.value > 8, "Expected native slot width > padding, got ${natW.value}")
            }

            // BackHandler dispatch & prop update preserving remember state
            assertTrue(host1.dispatchBack())
            assertFalse(host2.dispatchBack())
            host1.update(GtkInteropProps("UpdatedFirst", confirmOpen = false))
            drainGlib()
            assertFalse(host1.dispatchBack())

            // Dynamic slot replacement unparents old slot widget and attaches new one
            birch_gtk_label_set_text(replacementSlotLabel, "Swapped Native Label")
            host1.setSlot("native-widget", replacementSlotLabel)
            assertNull(birch_gtk_widget_get_parent(nativeSlotLabel))
            assertNotNull(birch_gtk_widget_get_parent(replacementSlotLabel))

            // Dispose host1: shared base provider remains ref-counted for host2!
            host1.dispose()
            drainGlib()
            assertEquals(1, sharedEmbeddedBaseRefCount(display))
            assertEquals(1, BirchGtkRuntime.runtime.activeMountCount)
            assertNull(birch_gtk_widget_get_parent(replacementSlotLabel))
            assertEquals(1u, birch_gtk_object_ref_count(replacementSlotLabel))

            host2.dispose()
            drainGlib()
            assertEquals(0, sharedEmbeddedBaseRefCount(display))
            assertEquals(0, BirchGtkRuntime.runtime.activeMountCount)
            assertEquals(1u, birch_gtk_object_ref_count(nativeSlotLabel))
            assertEquals(1u, birch_gtk_object_ref_count(replacementSlotLabel))
        } finally {
            host1.dispose()
            host2.dispose()
            birch_gtk_object_unref(nativeSlotLabel)
            birch_gtk_object_unref(replacementSlotLabel)
            drainGlib()
        }
    }

    @Test
    fun postDisposalSetSlotDoesNotAcquireNativeRef() {
        if (!requireGtkDisplay()) return
        val display = birch_gtk_display_get_default()
        val nativeLabel = birch_gtk_label_new("stale")!!
        birch_gtk_object_ref_sink(nativeLabel)
        val screen = BirchScreen<GtkInteropProps, GtkInteropEvents>("stale-slot") { _, _ -> }
        val events = object : GtkInteropEvents { override fun onAction() {} }
        val host = BirchGtk.mountWidget(
            screen = screen,
            initialProps = GtkInteropProps("x", confirmOpen = false),
            events = events,
            display = display,
        )
        val refCountBefore = birch_gtk_object_ref_count(nativeLabel)

        try {
            host.dispose()
            drainGlib()
            host.setSlot("native-widget", nativeLabel)
            drainGlib()

            assertEquals(refCountBefore, birch_gtk_object_ref_count(nativeLabel))
            assertNull(birch_gtk_widget_get_parent(nativeLabel))
        } finally {
            host.dispose()
            birch_gtk_object_unref(nativeLabel)
            drainGlib()
        }
    }

    @Test
    fun terminalMountRetirementMakesLateSetSlotInert() {
        if (!requireGtkDisplay()) return
        val nativeLabel = birch_gtk_label_new("retired")!!
        birch_gtk_object_ref_sink(nativeLabel)
        val screen = BirchScreen<GtkInteropProps, GtkInteropEvents>("retired-slot") { _, _ -> }
        val events = object : GtkInteropEvents { override fun onAction() {} }
        val host = BirchGtk.mountWidget(
            screen = screen,
            initialProps = GtkInteropProps("x", confirmOpen = false),
            events = events,
            display = birch_gtk_display_get_default(),
        )
        val refCountBefore = birch_gtk_object_ref_count(nativeLabel)

        try {
            val failingScreen = BirchScreen<GtkInteropProps, GtkInteropEvents>("failure") { _, _ ->
                error("terminal mount failure")
            }
            kotlin.test.assertFailsWith<IllegalStateException> {
                BirchGtk.mountWidget(failingScreen, GtkInteropProps("x", confirmOpen = false), events)
            }
            host.setSlot("native-widget", nativeLabel)
            drainGlib()

            assertEquals(refCountBefore, birch_gtk_object_ref_count(nativeLabel))
            assertNull(birch_gtk_widget_get_parent(nativeLabel))
            assertFalse(host.dispatchBack())
            assertFalse(host.flushPendingUpdates())
        } finally {
            host.dispose()
            birch_gtk_object_unref(nativeLabel)
            drainGlib()
        }
    }
}
