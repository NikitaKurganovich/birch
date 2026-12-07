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

        val root = factory.root() as GtkRootNode
        val box = factory.box() as GtkBoxNode
        val col = factory.column() as GtkColumnNode
        val row = factory.row() as GtkRowNode
        val scroll = factory.scrollColumn() as GtkScrollNode
        val lazy = factory.lazyList() as GtkLazyListNode
        val text = factory.text() as GtkTextNode
        val button = factory.button() as GtkButtonNode
        val spacer = factory.spacer() as GtkSpacerNode

        assertEquals(1u, birch_gtk_object_ref_count(root.widget))
        assertEquals(1u, birch_gtk_object_ref_count(box.widget))
        assertEquals(1u, birch_gtk_object_ref_count(col.widget))
        assertEquals(1u, birch_gtk_object_ref_count(row.widget))
        assertEquals(1u, birch_gtk_object_ref_count(scroll.widget))
        assertEquals(1u, birch_gtk_object_ref_count(lazy.widget))
        assertEquals(1u, birch_gtk_object_ref_count(text.widget))
        assertEquals(1u, birch_gtk_object_ref_count(button.widget))
        assertEquals(1u, birch_gtk_object_ref_count(spacer.widget))

        assertEquals(1, birch_gtk_widget_has_css_class(root.widget, "birch-root"))
        assertEquals(1, birch_gtk_widget_has_css_class(box.widget, "birch-box"))
        assertEquals(1, birch_gtk_widget_has_css_class(col.widget, "birch-column"))
        assertEquals(1, birch_gtk_widget_has_css_class(row.widget, "birch-row"))
        assertEquals(1, birch_gtk_widget_has_css_class(scroll.widget, "birch-scroll"))
        assertEquals(1, birch_gtk_widget_has_css_class(scroll.widget, "birch-column"))
        assertEquals(1, birch_gtk_widget_has_css_class(lazy.widget, "birch-lazy-list"))
        assertEquals(1, birch_gtk_widget_has_css_class(lazy.widget, "birch-lazy-vertical"))
        assertEquals(1, birch_gtk_widget_has_css_class(text.widget, "birch-text"))
        assertEquals(1, birch_gtk_widget_has_css_class(button.widget, "birch-button"))
        assertEquals(1, birch_gtk_widget_has_css_class(spacer.widget, "birch-spacer"))

        val nodes = listOf(spacer, button, text, lazy, scroll, row, col, box, root)
        nodes.forEach { birch_gtk_object_ref(it.widget) }
        try {
            nodes.forEach { it.disposePeer() }
            nodes.forEach { node ->
                assertTrue(node.isDisposed)
                assertEquals(1u, birch_gtk_object_ref_count(node.widget))
            }
        } finally {
            nodes.forEach { birch_gtk_object_unref(it.widget) }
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

            val mainCol = rootNode.children[0] as GtkColumnNode
            val tapLabel = mainCol.children[0] as GtkTextNode
            val row = mainCol.children[1] as GtkRowNode
            val incButton = row.children[0] as GtkButtonNode
            val multiButton = row.children[1] as GtkButtonNode
            val bannerBox = mainCol.children[2] as GtkBoxNode

            assertEquals("Taps: 0", birch_gtk_label_get_text(tapLabel.widget)?.toKString())
            assertNotNull(birch_gtk_widget_get_parent(bannerBox.widget))
            assertTrue(birch_gtk_object_ref_count(bannerBox.widget) >= 2u)
            assertNotNull(birch_gtk_widget_get_parent(multiButton.children[0].let { (it as GtkWidgetNode).widget }))

            val heldNodes = listOf(mainCol, tapLabel, row, incButton, multiButton)
            heldNodes.forEach { birch_gtk_object_ref(it.widget) }
            try {
                // Hold a test reference on bannerBox.widget so we can safely verify
                // unparenting and zero leaked peer references after removal.
                birch_gtk_object_ref(bannerBox.widget)
                try {
                    // Emit real GTK "clicked" signals on both buttons and pump main loop + frame clock.
                    birch_gtk_button_emit_clicked(incButton.widget)
                    birch_gtk_button_emit_clicked(multiButton.widget)
                    drainMainLoop()
                    clock.pulse(16_666_666L)
                    drainMainLoop()

                    assertEquals("Taps: 1", birch_gtk_label_get_text(tapLabel.widget)?.toKString())
                    assertTrue(bannerBox.isDisposed)
                    assertNull(birch_gtk_widget_get_parent(bannerBox.widget))
                    assertEquals(1u, birch_gtk_object_ref_count(bannerBox.widget))
                } finally {
                    birch_gtk_object_unref(bannerBox.widget)
                }

                session.birchRoot.dispose()
                session = null
                drainMainLoop()

                heldNodes.forEach { node ->
                    assertTrue(node.isDisposed)
                    assertNull(birch_gtk_widget_get_parent(node.widget))
                    assertEquals(1u, birch_gtk_object_ref_count(node.widget))
                }
            } finally {
                heldNodes.forEach { birch_gtk_object_unref(it.widget) }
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
