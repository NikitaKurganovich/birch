@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.scrollable
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.gtk.cinterop.birch_gtk_button_emit_clicked
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_label_get_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import kotlinx.cinterop.toKString
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * GTK renderer regression for the Compose movable-content release flow: toggling a
 * `Layout`'s scrollable modifier moves the body through `movableContentOf`. The removed
 * scroll peer must be disposed and unparented, the body's GTK widgets must survive the
 * move with intact parent links, and clicks must keep working in both directions.
 */
class GtkScrollToggleLifecycleTest {

    private fun toggleScrollBodyAndDispose(): List<WeakReference<*>>? {
        if (!requireGtkDisplay()) return null
        val display = birch_gtk_display_get_default()
        val styleSheets = GtkStyleSheetManager(
            display = display,
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        val hostContext = GtkHostContext(
            styleSheets = styleSheets,
            onTreeDirty = {},
        )
        val trackingFactory = TrackingGtkWidgetFactory(GtkWidgetFactory(hostContext))
        val harness = GtkContractHarness(styleSheets, hostContext, trackingFactory)
        var disposed = false
        val refs = mutableListOf<WeakReference<*>>()
        try {
            var scrollable by mutableStateOf(true)
            var clicks = 0
            harness.setContent {
                Layout(
                    modifier = Modifier.size(120.dp, 80.dp).let {
                        if (scrollable) it.scrollable(Orientation.Vertical) else it
                    },
                ) {
                    Button(onClick = { clicks++ }) {
                        Text("label")
                    }
                }
            }
            harness.pump()

            fun bodyContainer(node: BirchNode): BirchNode = when (node) {
                is BirchScrollNode -> node.childAt(0)
                is BirchLayoutNode -> node
                else -> error("unexpected top node ${node::class.simpleName}")
            }

            val initialTop = harness.root.childAt(0)
            val initialContainer = bodyContainer(initialTop)
            val button = initialContainer.childAt(0) as GtkButtonNode
            val label = button.childAt(0) as GtkTextNode
            assertEquals("label", birch_gtk_label_get_text(label.widget)?.toKString())
            val initialButtonWidgetParent = birch_gtk_widget_get_parent(button.widget)
            assertNotNull(initialButtonWidgetParent, "button widget must be parented after mount")

            var previousTop: BirchNode = initialTop
            // 6 toggles (> 5 cycles) exercise repeated movable-content detach/release and
            // confirm retired wrappers are disposed rather than accumulated.
            for (step in 0 until 6) {
                scrollable = step % 2 != 0
                harness.pump()

                val top = harness.root.childAt(0)
                assertEquals(1, harness.root.childCount)
                assertTrue(previousTop !== top, "toggle $step must replace the movable wrapper")
                val retiredWrapper = previousTop as GtkWidgetNode
                assertTrue(retiredWrapper.isDisposed, "retired wrapper must be disposed after toggle $step")
                assertNull(
                    birch_gtk_widget_get_parent(retiredWrapper.widget),
                    "retired wrapper must be unparented after toggle $step",
                )
                refs += WeakReference<Any>(previousTop)

                val container = bodyContainer(top)
                if (scrollable) {
                    assertTrue(top is BirchScrollNode, "expected a scroll wrapper while enabled")
                } else {
                    assertTrue(top is BirchLayoutNode, "expected a plain layout while disabled")
                }
                assertEquals(1, container.childCount)

                // The movable body survived: same button node, live widget, parented into
                // the CURRENT container (native unparent/parent ran on both sides).
                assertSame(button, container.childAt(0))
                assertTrue(!button.isDisposed)
                val parent = birch_gtk_widget_get_parent(button.widget)
                assertNotNull(parent, "button widget must stay parented after toggle $step")
                val containerWidget = (container as GtkWidgetNode).widget
                assertEquals(containerWidget, parent, "button widget must live in the current container")
                assertEquals(
                    "label",
                    birch_gtk_label_get_text(label.widget)?.toKString(),
                    "label must survive the movable-body move",
                )

                birch_gtk_button_emit_clicked(button.widget)
                assertEquals(step + 1, clicks)
                previousTop = top
            }

            refs += WeakReference<Any>(harness.root)
            refs += WeakReference<Any>(previousTop)
            refs += WeakReference<Any>(button)
            refs += WeakReference<Any>(label)

            // The final wrapper and movable body are disposed and fully unparented.
            harness.dispose()
            disposed = true
            assertTrue(button.isDisposed)
            assertNull(birch_gtk_widget_get_parent(button.widget))
            harness.afterDisposeVerify()
            return refs
        } finally {
            if (!disposed) {
                runCatching { harness.dispose() }
            }
            trackingFactory.releaseGuardsBestEffort()
        }
    }

    @Test
    fun scrollableToggleMovesBodyWidgetsKeepingParentLinksAndClicks() {
        val refs = toggleScrollBodyAndDispose() ?: run {
            requireGtkDisplay()
            return
        }
        // Strong locals from the scenario have left scope; retired wrappers, the final
        // wrapper, root, button and label must all be collectable in a single GC pass.
        awaitCollectedSinglePass(refs, "GTK scrollable toggle movable body")
    }
}
