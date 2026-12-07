package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.ReusableComposition
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.ManualFrameClock
import dev.babananick.birch.core.ui.Orientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LazyViewportWindowTest {

    private fun providerOf(count: Int, keyPrefix: String = "k"): LazyItemProvider =
        LazyListScopeImpl().apply {
            items(count, key = { "$keyPrefix-$it" }) {}
        }.build()

    @Test
    fun uniformAndVariableExtentStoreMatchesExactPrefixSumsUpTo100kItems() {
        val store = ItemExtentStore(initialItemCount = 100_000, gap = 4f, defaultEstimate = 40f)
        assertEquals(0f, store.offsetOf(0))
        assertEquals(44f, store.offsetOf(1))
        assertEquals(100_000 * 40f + 99_999 * 4f, store.totalContentSize())

        // Measure first 5 items with variable sizes: average changes dynamically.
        val measured = listOf(20f, 60f, 100f, 40f, 80f) // sum = 300, avg = 60f
        measured.forEachIndexed { idx, sz ->
            assertTrue(store.recordMeasurement(idx, sz))
        }
        assertEquals(60f, store.estimatedSize)
        assertEquals(0f, store.offsetOf(0))
        assertEquals(24f, store.offsetOf(1)) // 20 + 4
        assertEquals(88f, store.offsetOf(2)) // 20 + 60 + 8
        assertEquals(192f, store.offsetOf(3)) // 20 + 60 + 100 + 12

        // Index lookup at boundary offsets
        assertEquals(0, store.indexAtOffset(0f))
        assertEquals(1, store.indexAtOffset(24f))
        assertEquals(2, store.indexAtOffset(88f))
        assertEquals(99_999, store.indexAtOffset(store.totalContentSize() + 500f))
    }

    @Test
    fun scrollAnchoringPinsAnchorItemWhenItemsAboveChangeSize() {
        val provider = providerOf(500)
        val viewport = LazyViewportWindow()
        viewport.configure(
            itemCount = 500,
            gap = 5f,
            overscan = 2,
            estimatedItemSize = 50f,
            orientation = Orientation.Vertical,
            viewportSize = 200f,
            provider = provider,
        )

        // Scroll directly to item 20.
        viewport.scrollToItem(20, 10f)
        assertEquals(20, viewport.anchorIndex)
        val anchorVisualOffsetBefore = viewport.offsetOf(20) - viewport.scrollOffset
        assertEquals(-10f, anchorVisualOffsetBefore, 0.01f)

        // Measure item 18 (above anchor) as 110dp instead of estimated 50dp (+60dp).
        val delta = viewport.recordMeasurementAndAnchor(18, 110f)
        assertTrue(delta > 0f)
        val anchorVisualOffsetAfter = viewport.offsetOf(20) - viewport.scrollOffset
        assertTrue(
            abs(anchorVisualOffsetAfter - anchorVisualOffsetBefore) < 0.5f,
            "Anchor visual offset shifted from $anchorVisualOffsetBefore to $anchorVisualOffsetAfter",
        )
    }

    @Test
    fun activeRangeIncludesOverscanAndClampsAtBounds() {
        val provider = providerOf(20)
        val viewport = LazyViewportWindow()
        viewport.configure(
            itemCount = 20,
            gap = 0f,
            overscan = 2,
            estimatedItemSize = 50f,
            orientation = Orientation.Vertical,
            viewportSize = 150f,
            provider = provider,
        )

        // At top: visible 0..2, overscan +2 -> 0..4
        assertEquals(0..4, viewport.computeActiveRange())

        // Scroll to 300 (item 6..8 visible), overscan 2 -> 4..10
        viewport.setScrollOffset(300f)
        assertEquals(4..10, viewport.computeActiveRange())

        // Scroll to end: maxScroll = 20*50 - 150 = 850 (items 17..19 visible), overscan 2 -> 15..19
        viewport.setScrollOffset(9999f)
        assertEquals(850f, viewport.scrollOffset)
        assertEquals(15..19, viewport.computeActiveRange())
    }

    @Test
    fun emptyDatasetResetsBoundsCleanly() {
        val viewport = LazyViewportWindow()
        viewport.configure(
            itemCount = 0,
            gap = 8f,
            overscan = 2,
            estimatedItemSize = 48f,
            orientation = Orientation.Horizontal,
            viewportSize = 400f,
            provider = LazyItemProvider.Empty,
        )
        assertTrue(viewport.computeActiveRange().isEmpty())
        assertEquals(0f, viewport.totalContentSize())
        assertEquals(0f, viewport.scrollToItem(10))
        val snap = viewport.computeLayoutInfo(LazyItemProvider.Empty)
        assertEquals(0, snap.layoutInfo.totalItemsCount)
        assertTrue(snap.layoutInfo.visibleItemsInfo.isEmpty())
        assertEquals(Orientation.Horizontal, snap.layoutInfo.orientation)
    }

    @Test
    fun datasetResizePreservesKnownMeasurementsForSurvivingKeys() {
        val clock = ManualFrameClock()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        val slotRoot = BirchLazySlotNode()
        val comp = ReusableComposition(BirchApplier(slotRoot), recomposer)
        try {
            val p1 = providerOf(10, keyPrefix = "item")
            val viewport = LazyViewportWindow()
            viewport.configure(10, 0f, 1, 50f, Orientation.Vertical, 200f, p1)
            val slot5 = LazyItemSlot(slotRoot, comp, 5, "item-5", null, 1)
            viewport.recordMeasurementAndAnchor(5, 120f)
            viewport.updateTrackedKeys(listOf(slot5))

            // Insert 2 items at front -> "item-5" moves to index 7
            val p2 = LazyListScopeImpl().apply {
                items(2, key = { "new-$it" }) {}
                items(10, key = { "item-$it" }) {}
            }.build()
            viewport.configure(12, 0f, 1, 50f, Orientation.Vertical, 200f, p2)
            assertEquals(120f, viewport.sizeOf(7))
        } finally {
            comp.dispose()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
