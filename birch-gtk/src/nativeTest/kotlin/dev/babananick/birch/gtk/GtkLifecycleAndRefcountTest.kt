@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_emit_clicked
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_get_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_main_context_iteration
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_count
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_has_css_class
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.channels.Channel
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class TestFrameClock : MonotonicFrameClock {
    private val waiters = mutableListOf<(Long) -> Unit>()
    private val pending = Channel<Unit>(Channel.UNLIMITED)

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            waiters.add { nanos ->
                if (cont.isActive) cont.resumeWith(runCatching { onFrame(nanos) })
            }
            pending.trySend(Unit)
        }
    }

    fun pulse(nanos: Long) {
        val copy = waiters.toList()
        waiters.clear()
        for (w in copy) w(nanos)
    }
}

private fun drainMainLoop(steps: Int = 20) {
    repeat(steps) {
        if (birch_gtk_main_context_iteration(0) == 0) return
    }
}

class GtkLifecycleAndRefcountTest {

    @Test
    fun widgetFactoryNodesHaveExpectedCssClassesAndSingleOwnedRef() {
        if (!requireGtkDisplay()) return

        val manager = GtkStyleSheetManager(
            display = birch_gtk_display_get_default(),
            defaultStyles = true,
            initialDeviceTheme = DeviceTheme.Light,
        )
        val ctx = GtkHostContext(manager, onTreeDirty = {})
        val factory = GtkWidgetFactory(ctx)

        val root = factory.createRoot()
        val box = factory.createNode(BirchNodeKind.Box)
        val col = factory.createNode(BirchNodeKind.Column)
        val row = factory.createNode(BirchNodeKind.Row)
        val scroll = factory.createNode(BirchNodeKind.Scroll)
        val lazy = factory.createLazyList()
        val text = factory.createNode(BirchNodeKind.Text)
        val button = factory.createNode(BirchNodeKind.Button)
        val spacer = factory.createNode(BirchNodeKind.Spacer)

        assertEquals(1u, birch_gtk_object_ref_count(root.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(box.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(col.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(row.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(scroll.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(lazy.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(text.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(button.gtkWidget))
        assertEquals(1u, birch_gtk_object_ref_count(spacer.gtkWidget))

        assertEquals(1, birch_gtk_widget_has_css_class(root.gtkWidget, "birch-root"))
        assertEquals(1, birch_gtk_widget_has_css_class(box.gtkWidget, "birch-box"))
        assertEquals(1, birch_gtk_widget_has_css_class(col.gtkWidget, "birch-column"))
        assertEquals(1, birch_gtk_widget_has_css_class(row.gtkWidget, "birch-row"))
        assertEquals(1, birch_gtk_widget_has_css_class(scroll.gtkWidget, "birch-scroll"))
        assertEquals(1, birch_gtk_widget_has_css_class(scroll.gtkWidget, "birch-column"))
        assertEquals(1, birch_gtk_widget_has_css_class(lazy.gtkWidget, "birch-lazy-list"))
        assertEquals(1, birch_gtk_widget_has_css_class(lazy.gtkWidget, "birch-lazy-vertical"))
        assertEquals(1, birch_gtk_widget_has_css_class(text.gtkWidget, "birch-text"))
        assertEquals(1, birch_gtk_widget_has_css_class(button.gtkWidget, "birch-button"))
        assertEquals(1, birch_gtk_widget_has_css_class(spacer.gtkWidget, "birch-spacer"))

        val nodes = listOf(spacer, button, text, lazy, scroll, row, col, box, root)
        nodes.forEach { birch_gtk_object_ref(it.gtkWidget) }
        try {
            nodes.forEach { it.disposeGtkPeer() }
            nodes.forEach { node ->
                assertTrue(node.isGtkDisposed)
                assertEquals(1u, birch_gtk_object_ref_count(node.gtkWidget))
            }
        } finally {
            nodes.forEach { birch_gtk_object_unref(it.gtkWidget) }
        }
        manager.dispose()
        drainMainLoop()
    }

    @Test
    fun compositionMountsUpdatesViaGtkButtonClickAndDisposesCleanly() {
        if (!requireGtkDisplay()) return

        val clock = TestFrameClock()
        var session: GtkHostSession? = null
        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = ".birch-button { border-radius: 6px; }",
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                var count by remember { mutableStateOf(0) }
                var showExtra by remember { mutableStateOf(true) }

                Column(
                    modifier = Modifier.padding(12.dp).grow(1f),
                    arrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Taps: $count",
                        style = style { foreground = Color(0xFF111111u) },
                    )
                    Row(arrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { count++ }) {
                            Text("Inc")
                        }
                        Button(onClick = { showExtra = !showExtra }) {
                            Text("Toggle")
                            Text("Extra")
                        }
                    }
                    if (showExtra) {
                        Box(style = style { background = SolidColor(Color(0xFFEEEEEEu)) }) {
                            Text("Banner")
                        }
                    }
                    ScrollableColumn(modifier = Modifier.grow(1f)) {
                        for (i in 0 until 5) {
                            Text("row $i")
                        }
                    }
                    Spacer(Modifier.padding(4.dp))
                }
            }

            val rootNode = session.factory.rootNode
            val rootLayout = session.context.layoutEngine.layout(
                rootNode,
                400f,
                500f,
                session.context.measurer,
            )
            assertTrue(rootLayout.rectOf(rootNode).width == 400f)

            val mainCol = rootNode.children[0]
            val tapLabel = mainCol.children[0]
            val row = mainCol.children[1]
            val incButton = row.children[0]
            val multiButton = row.children[1]
            val bannerBox = mainCol.children[2]

            assertEquals("Taps: 0", birch_gtk_label_get_text(tapLabel.gtkWidget)?.toKString())
            assertNotNull(birch_gtk_widget_get_parent(bannerBox.gtkWidget))
            assertTrue(birch_gtk_object_ref_count(bannerBox.gtkWidget) >= 2u)
            assertNotNull(birch_gtk_widget_get_parent(multiButton.children[0].gtkWidget))

            val heldNodes = listOf(mainCol, tapLabel, row, incButton, multiButton)
            heldNodes.forEach { birch_gtk_object_ref(it.gtkWidget) }
            try {
                // Hold a test reference on bannerBox.gtkWidget so we can safely verify
                // unparenting and zero leaked peer references after removal.
                birch_gtk_object_ref(bannerBox.gtkWidget)
                try {
                    // Emit real GTK "clicked" signals on both buttons and pump main loop + frame clock.
                    birch_gtk_button_emit_clicked(incButton.gtkWidget)
                    birch_gtk_button_emit_clicked(multiButton.gtkWidget)
                    drainMainLoop()
                    clock.pulse(16_666_666L)
                    drainMainLoop()

                    assertEquals("Taps: 1", birch_gtk_label_get_text(tapLabel.gtkWidget)?.toKString())
                    assertTrue(bannerBox.isGtkDisposed)
                    assertNull(birch_gtk_widget_get_parent(bannerBox.gtkWidget))
                    assertEquals(1u, birch_gtk_object_ref_count(bannerBox.gtkWidget))
                } finally {
                    birch_gtk_object_unref(bannerBox.gtkWidget)
                }

                session.birchRoot.dispose()
                session = null
                drainMainLoop()

                heldNodes.forEach { node ->
                    assertTrue(node.isGtkDisposed)
                    assertNull(birch_gtk_widget_get_parent(node.gtkWidget))
                    assertEquals(1u, birch_gtk_object_ref_count(node.gtkWidget))
                }
            } finally {
                heldNodes.forEach { birch_gtk_object_unref(it.gtkWidget) }
            }
        } finally {
            session?.birchRoot?.dispose()
            drainMainLoop()
        }
    }

    private fun scheduleCancelledTimeoutAndReturnWeakRunnable(
        dispatcher: GlibMainDispatcher,
        onRun: () -> Unit,
    ): WeakReference<Runnable> {
        val runnable = Runnable { onRun() }
        val handle = dispatcher.invokeOnTimeout(
            timeMillis = 5_000L,
            block = runnable,
            context = EmptyCoroutineContext,
        )
        handle.dispose()
        return WeakReference(runnable)
    }

    @Test
    fun missingUserCssPathAndCancelledDispatcherTimeoutCleanupCleanly() {
        val dispatcher = GlibMainDispatcher()
        var ran = false
        val weakRunnable = scheduleCancelledTimeoutAndReturnWeakRunnable(dispatcher) { ran = true }
        drainMainLoop()
        GC.collect()
        assertEquals(false, ran)
        assertNull(weakRunnable.get(), "Expected GLib GDestroyNotify to dispose StableRef after handle.dispose()")

        if (!requireGtkDisplay()) return
        val manager = GtkStyleSheetManager(
            display = birch_gtk_display_get_default(),
            defaultStyles = true,
            initialDeviceTheme = DeviceTheme.Light,
            userCssPath = "/nonexistent/birch-gtk-missing.css",
        )
        manager.dispose()
    }
}
