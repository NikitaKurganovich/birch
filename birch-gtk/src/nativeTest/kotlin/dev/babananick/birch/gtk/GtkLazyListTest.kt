@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.gtk

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_init_check
import dev.babananick.birch.gtk.cinterop.birch_gtk_main_context_iteration
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_count
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_get_scroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_scrolled_window_set_scroll
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_allocate_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_compute_bounds
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_has_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_measure
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_set_direction
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.native.ref.WeakReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class LazyTestFrameClock : MonotonicFrameClock {
    private val waiters = mutableListOf<(Long) -> Unit>()

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
        suspendCancellableCoroutine { cont ->
            waiters.add { nanos ->
                if (cont.isActive) cont.resumeWith(runCatching { onFrame(nanos) })
            }
        }
}

private inline fun <reified T : BirchNode> findFirstNode(root: BirchNode): T? {
    val queue = ArrayDeque<BirchNode>()
    queue.addLast(root)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        if (current is T) return current
        for (child in current.children) {
            queue.addLast(child)
        }
    }
    return null
}

class GtkLazyListTest {

    @Test
    fun lazyColumnVirtualizesLargeDatasetReusesPeersAndDisposesZeroLeaks() {
        if (!requireGtkDisplay()) return

        val clock = LazyTestFrameClock()
        val state = LazyListState()
        val itemsData = List(1_000) { "Row #$it" }
        var session: GtkHostSession? = null
        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                LazyColumn(
                    modifier = Modifier.size(360.dp, 300.dp),
                    state = state,
                    overscan = 2,
                    estimatedItemSize = 40.dp,
                ) {
                    items(itemsData, key = { it }, contentType = { "row" }) { item ->
                        Text(item, modifier = Modifier.size(340.dp, 40.dp))
                    }
                }
            }

            val lazyNode = findFirstNode<GtkLazyListNode>(session.factory.rootNode)
            assertNotNull(lazyNode)
            assertEquals(1, birch_gtk_widget_has_css_class(lazyNode.widget, "birch-lazy-list"))
            assertEquals(1, birch_gtk_widget_has_css_class(lazyNode.widget, "birch-lazy-vertical"))
            assertEquals(1_000, state.layoutInfo.totalItemsCount)
            assertEquals(Orientation.Vertical, state.layoutInfo.orientation)

            val initialSlots = lazyNode.activeSlotsInOrder()
            assertTrue(initialSlots.size in 1..25, "Expected virtualized slot count, was ${initialSlots.size}")
            for (slot in initialSlots) {
                val slotNode = slot.root as GtkLazySlotNode
                assertEquals(lazyNode.contentPane, birch_gtk_widget_get_parent(slotNode.widget))
            }

            // Allocate root -> GtkScrolledWindow -> contentPane -> active slots.
            birch_gtk_widget_allocate_child(session.factory.rootNode.gtkWidget, 0f, 0f, 360f, 300f, 1f, 1f)
            drainGtkLoop()

            memScoped {
                val minH = alloc<IntVar>()
                val natH = alloc<IntVar>()
                birch_gtk_widget_measure(lazyNode.contentPane, 1, 360, minH.ptr, natH.ptr)
                assertTrue(natH.value >= 30_000, "Expected virtual canvas >= 30000px, was ${natH.value}")
            }

            val firstSlot = initialSlots.first().root as GtkLazySlotNode
            val firstText = firstSlot.children.first()
            val evictedSlot = initialSlots.last().root as GtkLazySlotNode
            birch_gtk_object_ref(lazyNode.widget)
            birch_gtk_object_ref(firstSlot.widget)
            birch_gtk_object_ref(firstText.gtkWidget)
            birch_gtk_object_ref(evictedSlot.widget)
            try {
                runTest { state.scrollToItem(500) }
                drainGtkLoop()

                assertEquals(500, state.firstVisibleItemIndex)
                assertTrue(lazyNode.slotManager.reusedSlotsCount > 0, "Expected pooled slot reuse on jump")
                assertTrue(lazyNode.slotManager.activeSlotCount in 1..25)

                // Allocate again after jump to verify active slots at index 500 layout cleanly.
                birch_gtk_widget_allocate_child(session.factory.rootNode.gtkWidget, 0f, 0f, 360f, 300f, 1f, 1f)
                drainGtkLoop()

                session.birchRoot.dispose()
                session = null
                drainGtkLoop()

                assertTrue(lazyNode.isDisposed)
                assertTrue(firstSlot.isDisposed)
                assertTrue(firstText.isGtkDisposed)
                assertTrue(evictedSlot.isDisposed)
                assertNull(birch_gtk_widget_get_parent(lazyNode.widget))
                assertNull(birch_gtk_widget_get_parent(firstSlot.widget))
                assertNull(birch_gtk_widget_get_parent(evictedSlot.widget))
                assertEquals(1u, birch_gtk_object_ref_count(lazyNode.widget))
                assertEquals(1u, birch_gtk_object_ref_count(firstSlot.widget))
                assertEquals(1u, birch_gtk_object_ref_count(firstText.gtkWidget))
                assertEquals(1u, birch_gtk_object_ref_count(evictedSlot.widget))
            } finally {
                birch_gtk_object_unref(evictedSlot.widget)
                birch_gtk_object_unref(firstText.gtkWidget)
                birch_gtk_object_unref(firstSlot.widget)
                birch_gtk_object_unref(lazyNode.widget)
            }
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }

    @Test
    fun lazyRowHorizontalPolicyVirtualizationAndScroll() {
        if (!requireGtkDisplay()) return

        val clock = LazyTestFrameClock()
        val state = LazyListState()
        var session: GtkHostSession? = null
        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                LazyRow(
                    modifier = Modifier.size(320.dp, 120.dp),
                    state = state,
                    arrangement = Arrangement.spacedBy(8.dp),
                    overscan = 2,
                    estimatedItemSize = 80.dp,
                ) {
                    items(200, key = { "h-$it" }, contentType = { "chip" }) { index ->
                        Text("Chip $index", modifier = Modifier.size(80.dp, 60.dp))
                    }
                }
            }

            val lazyNode = findFirstNode<GtkLazyListNode>(session.factory.rootNode)
            assertNotNull(lazyNode)
            birch_gtk_object_ref(lazyNode.widget)
            try {
                assertEquals(1, birch_gtk_widget_has_css_class(lazyNode.widget, "birch-lazy-horizontal"))
                assertEquals(0, birch_gtk_widget_has_css_class(lazyNode.widget, "birch-lazy-vertical"))
                assertEquals(Orientation.Horizontal, state.layoutInfo.orientation)
                assertTrue(lazyNode.slotManager.activeSlotCount in 1..20)

                memScoped {
                    val minW = alloc<IntVar>()
                    val natW = alloc<IntVar>()
                    birch_gtk_widget_measure(lazyNode.contentPane, 0, 120, minW.ptr, natW.ptr)
                    assertTrue(natW.value >= 15_000, "Expected horizontal canvas >= 15000px, was ${natW.value}")
                }

                runTest { state.scrollToItem(80) }
                drainGtkLoop()

                assertEquals(80, state.firstVisibleItemIndex)
                assertTrue(lazyNode.slotManager.reusedSlotsCount > 0)

                session.birchRoot.dispose()
                session = null
                drainGtkLoop()
                assertTrue(lazyNode.isDisposed)
                assertNull(birch_gtk_widget_get_parent(lazyNode.widget))
                assertEquals(1u, birch_gtk_object_ref_count(lazyNode.widget))
            } finally {
                birch_gtk_object_unref(lazyNode.widget)
            }
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }

    @Test
    fun nativeGtkScrollAdjustmentSignalUpdatesLazyWindow() {
        if (!requireGtkDisplay()) return

        val clock = LazyTestFrameClock()
        val state = LazyListState()
        var session: GtkHostSession? = null
        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                LazyColumn(
                    modifier = Modifier.size(360.dp, 300.dp),
                    state = state,
                    overscan = 1,
                    estimatedItemSize = 40.dp,
                ) {
                    items(200, key = { it }) { idx ->
                        Text("Item $idx", modifier = Modifier.size(340.dp, 40.dp))
                    }
                }
            }

            val lazyNode = findFirstNode<GtkLazyListNode>(session.factory.rootNode)
            assertNotNull(lazyNode)
            birch_gtk_object_ref(lazyNode.widget)
            try {
                birch_gtk_widget_allocate_child(session.factory.rootNode.gtkWidget, 0f, 0f, 360f, 300f, 1f, 1f)
                drainGtkLoop()

                birch_gtk_scrolled_window_set_scroll(lazyNode.widget, 1, 1200.0)
                drainGtkLoop()

                val vscroll = birch_gtk_scrolled_window_get_scroll(lazyNode.widget, 1)
                assertTrue(vscroll > 100.0, "Expected native vscroll > 100.0 after allocation, was $vscroll")
                assertTrue(
                    state.firstVisibleItemIndex >= 10,
                    "Expected firstVisibleItemIndex >= 10 after native vscroll=$vscroll, was ${state.firstVisibleItemIndex}",
                )
                assertTrue(lazyNode.slotManager.reusedSlotsCount > 0)

                session.birchRoot.dispose()
                session = null
                drainGtkLoop()
                assertTrue(lazyNode.isDisposed)
                assertNull(birch_gtk_widget_get_parent(lazyNode.widget))
                assertEquals(1u, birch_gtk_object_ref_count(lazyNode.widget))
            } finally {
                birch_gtk_object_unref(lazyNode.widget)
            }
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }

    @Test
    fun rtlMixedPaddingShiftsContainerAndLazySlotPlacement() {
        if (!requireGtkDisplay()) return

        val clock = LazyTestFrameClock()
        val state = LazyListState()
        var session: GtkHostSession? = null
        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                Column(
                    modifier = Modifier.size(200.dp, 60.dp).padding(start = 12.dp).absolutePadding(left = 5.dp),
                    alignment = Alignment.Start,
                ) {
                    Text("child", modifier = Modifier.size(40.dp, 20.dp))
                }
                LazyColumn(
                    modifier = Modifier.size(200.dp, 120.dp).padding(start = 12.dp).absolutePadding(left = 5.dp),
                    state = state,
                    overscan = 1,
                    estimatedItemSize = 30.dp,
                    alignment = Alignment.Start,
                ) {
                    items(3, key = { it }) { idx ->
                        Text("Item $idx", modifier = Modifier.size(40.dp, 30.dp))
                    }
                }
            }

            val column = session.factory.rootNode.childAt(0)
            val child = column.childAt(0)
            val lazyNode = session.factory.rootNode.childAt(1) as GtkLazyListNode
            val slotNode = lazyNode.activeSlotsInOrder().first().root as GtkLazySlotNode

            fun slotX(): Float = memScoped {
                val x = alloc<FloatVar>()
                val y = alloc<FloatVar>()
                val w = alloc<FloatVar>()
                val h = alloc<FloatVar>()
                assertEquals(1, birch_gtk_widget_compute_bounds(slotNode.widget, lazyNode.contentPane, x.ptr, y.ptr, w.ptr, h.ptr))
                x.value
            }

            birch_gtk_widget_set_direction(column.gtkWidget, 1)
            birch_gtk_widget_set_direction(lazyNode.widget, 1)
            birch_gtk_widget_set_direction(session.factory.rootNode.gtkWidget, 1) // LTR
            birch_gtk_widget_allocate_child(session.factory.rootNode.gtkWidget, 0f, 0f, 200f, 200f, 1f, 1f)
            drainGtkLoop()
            assertEquals(17f, session.context.layoutResult.rectOf(child).x, 0.5f, "column child x")
            assertEquals(17f, slotX(), 0.5f, "lazy slot x")

            birch_gtk_widget_set_direction(column.gtkWidget, 2)
            birch_gtk_widget_set_direction(lazyNode.widget, 2)
            birch_gtk_widget_set_direction(session.factory.rootNode.gtkWidget, 2) // RTL
            birch_gtk_widget_allocate_child(session.factory.rootNode.gtkWidget, 0f, 0f, 200f, 200f, 1f, 1f)
            drainGtkLoop()
            assertEquals(5f, session.context.layoutResult.rectOf(child).x, 0.5f, "column child x")
            assertEquals(5f, slotX(), 0.5f, "lazy slot x")
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }

    private fun exerciseLazySlotLayoutCacheAndCollectWeakRefs(): List<WeakReference<BirchNode>> {
        val clock = GtkTestFrameClock()
        val state = LazyListState()
        var item0Suffix by mutableStateOf("v0")
        var session: GtkHostSession? = null
        val weakRefs = mutableListOf<WeakReference<BirchNode>>()

        try {
            session = startWindowSession(
                hostWidget = null,
                display = birch_gtk_display_get_default(),
                defaultStyles = true,
                userCss = null,
                userCssPath = null,
                fixedDeviceTheme = DeviceTheme.Light,
                externalClock = clock,
            ) {
                LazyColumn(
                    modifier = Modifier.size(360.dp, 200.dp),
                    state = state,
                    overscan = 1,
                    estimatedItemSize = 40.dp,
                ) {
                    items(60, key = { it }) { idx ->
                        Row(modifier = Modifier.size(340.dp, 40.dp)) {
                            Column {
                                Text(if (idx == 0) "Item 0:$item0Suffix" else "Item $idx")
                            }
                        }
                    }
                }
            }

            val root = session.factory.rootNode
            val lazyNode = findFirstNode<GtkLazyListNode>(root)
            assertNotNull(lazyNode)
            birch_gtk_object_ref(lazyNode.widget)
            try {
                birch_gtk_widget_allocate_child(root.gtkWidget, 0f, 0f, 360f, 200f, 1f, 1f)
                drainGtkLoop()

                val slot0 = lazyNode.activeSlotsInOrder().first { it.index == 0 }.root as GtkLazySlotNode
                val slot2 = lazyNode.activeSlotsInOrder().first { it.index == 2 }.root as GtkLazySlotNode
                weakRefs += listOf(
                    WeakReference<BirchNode>(root),
                    WeakReference<BirchNode>(lazyNode),
                    WeakReference<BirchNode>(slot0),
                    WeakReference<BirchNode>(slot2),
                )

                assertEquals(1, slot0.layoutPassCount)
                assertEquals(1, slot2.layoutPassCount)

                // Pure scroll allocations while slot 0 & slot 2 remain visible must reuse cached subtree layouts.
                for (scrollPx in listOf(4.0, 8.0, 12.0, 16.0)) {
                    birch_gtk_scrolled_window_set_scroll(lazyNode.widget, 1, scrollPx)
                    birch_gtk_widget_allocate_child(lazyNode.contentPane, 0f, 0f, 360f, 2400f, 1f, 1f)
                    drainGtkLoop()
                }
                assertEquals(1, slot0.layoutPassCount, "Slot 0 must reuse cached subtree layout during pure scroll")
                assertEquals(1, slot2.layoutPassCount, "Slot 2 must reuse cached subtree layout during pure scroll")

                // Mutating a deeply nested Text inside slot 0 must invalidate ONLY slot 0.
                item0Suffix = "v1-updated"
                clock.pump()
                session.context.flushPendingUpdates()
                birch_gtk_widget_allocate_child(lazyNode.contentPane, 0f, 0f, 360f, 2400f, 1f, 1f)
                drainGtkLoop()
                assertEquals(2, slot0.layoutPassCount, "Nested descendant text mutation must invalidate slot 0 cache")
                assertEquals(1, slot2.layoutPassCount, "Untouched sibling slot 2 must keep its cached subtree layout")

                // Flipping RTL must invalidate slot subtree layouts.
                birch_gtk_widget_set_direction(lazyNode.widget, 2)
                birch_gtk_widget_allocate_child(lazyNode.contentPane, 0f, 0f, 360f, 2400f, 1f, 1f)
                drainGtkLoop()
                assertEquals(3, slot0.layoutPassCount, "RTL direction flip must recompute slot 0 subtree layout")
                assertEquals(2, slot2.layoutPassCount, "RTL direction flip must recompute slot 2 subtree layout")

                session.birchRoot.dispose()
                session = null
                drainGtkLoop()
                assertTrue(lazyNode.isDisposed)
                assertTrue(slot0.isDisposed)
                assertTrue(slot2.isDisposed)
                assertNull(birch_gtk_widget_get_parent(lazyNode.widget))
                assertEquals(1u, birch_gtk_object_ref_count(lazyNode.widget))
                return weakRefs
            } finally {
                birch_gtk_object_unref(lazyNode.widget)
            }
        } finally {
            session?.birchRoot?.dispose()
            drainGtkLoop()
        }
    }

    @Test
    fun lazySlotCachesSubtreeLayoutAcrossScrollAllocationsAndInvalidatesOnNestedMutation() {
        if (!requireGtkDisplay()) return
        val refs = exerciseLazySlotLayoutCacheAndCollectWeakRefs()
        awaitCollectedSinglePass(refs, "GTK lazy slot layout cache")
    }
}
