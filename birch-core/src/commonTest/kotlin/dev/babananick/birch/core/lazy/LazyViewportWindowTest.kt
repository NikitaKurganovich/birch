package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.ReusableComposition
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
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

    private fun track(view: LazyViewportWindow, entries: List<Pair<Int, Any>>) {
        val clock = ManualFrameClock()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        val slotRoot = BirchLazySlotNode()
        val comp = ReusableComposition(BirchApplier(slotRoot), recomposer)
        try {
            view.updateTrackedKeys(
                entries.map { (index, key) -> LazyItemSlot(slotRoot, comp, index, key, null, 1) },
            )
        } finally {
            comp.dispose()
            recomposer.cancel()
            scope.cancel()
        }
    }

    private fun providerOfKeys(keys: List<Any>, calls: IntArray? = null): LazyItemProvider =
        LazyListScopeImpl().apply {
            items(keys.size, key = { idx ->
                calls?.let { it[0]++ }
                keys[idx]
            }) {}
        }.build()

    private fun countingProvider(count: Int, calls: IntArray? = null, prefix: String = "k"): LazyItemProvider =
        LazyListScopeImpl().apply {
            items(count, key = { idx ->
                calls?.let { it[0]++ }
                "$prefix-$idx"
            }) {}
        }.build()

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
            val slot4 = LazyItemSlot(slotRoot, comp, 4, "item-4", null, 1)
            val slot5 = LazyItemSlot(slotRoot, comp, 5, "item-5", null, 1)
            viewport.recordMeasurementAndAnchor(4, 70f)
            viewport.recordMeasurementAndAnchor(5, 120f)
            viewport.updateTrackedKeys(listOf(slot4, slot5))

            // Insert 2 items at front -> "item-4" moves to 6, "item-5" moves to 7.
            // The preserved measurements average 95dp, distinct from both extents and the 50dp estimate.
            val p2 = LazyListScopeImpl().apply {
                items(2, key = { "new-$it" }) {}
                items(10, key = { "item-$it" }) {}
            }.build()
            viewport.configure(12, 0f, 1, 50f, Orientation.Vertical, 200f, p2)
            assertEquals(70f, viewport.sizeOf(6))
            assertEquals(120f, viewport.sizeOf(7))
            assertEquals(95f, viewport.sizeOf(0))
        } finally {
            comp.dispose()
            recomposer.cancel()
            scope.cancel()
        }
    }

    @Test
    fun appendRemapsMeasuredTrackedKeysWithinTrackedWindowBudget() {
        val initialCount = 100_000
        val tracked = 99_980..99_999
        val viewport = LazyViewportWindow()
        viewport.configure(
            initialCount, 0f, 2, 40f, Orientation.Vertical, 640f,
            countingProvider(initialCount),
        )
        track(viewport, tracked.map { it to "k-$it" })
        for (index in tracked) {
            viewport.recordMeasurementAndAnchor(index, if (index == tracked.first) 80f else 40f)
        }

        val calls = intArrayOf(0)
        viewport.configure(
            initialCount + 1, 0f, 2, 40f, Orientation.Vertical, 640f,
            countingProvider(initialCount + 1, calls),
        )
        assertTrue(
            calls[0] <= tracked.count(),
            "Append key calls=${calls[0]} exceeded tracked window ${tracked.count()}",
        )
        assertEquals(80f, viewport.sizeOf(tracked.first))
        for (index in tracked.drop(1)) {
            assertEquals(40f, viewport.sizeOf(index))
        }
        // Preserved average is 42dp, distinct from every recorded extent and the configured 40dp estimate.
        assertEquals(42f, viewport.sizeOf(initialCount))
        assertEquals(42f, viewport.sizeOf(0))
    }

    @Test
    fun shiftedMeasuredKeysResolveInOneEarlyStoppingScan() {
        val oldIndices = listOf(100, 400, 700, 999)
        val extents = mapOf(100 to 31f, 400 to 67f, 700 to 89f, 999 to 43f)
        val viewport = LazyViewportWindow()
        viewport.configure(
            1000, 0f, 2, 48f, Orientation.Vertical, 640f,
            countingProvider(1000, prefix = "k"),
        )
        track(viewport, oldIndices.map { it to "k-$it" })
        for (index in oldIndices) viewport.recordMeasurementAndAnchor(index, extents.getValue(index))

        val calls = intArrayOf(0)
        val newKeys = buildList<Any> {
            add("inserted")
            for (index in 0 until 1000) add("k-$index")
        }
        viewport.configure(
            1001, 0f, 2, 48f, Orientation.Vertical, 640f,
            providerOfKeys(newKeys, calls),
        )
        // 4 old-index checks plus one forward scan through new index 1000, then early stop.
        val budget = oldIndices.size + 1001
        assertTrue(calls[0] <= budget, "Shifted key calls=${calls[0]} exceeded one-scan budget $budget")
        for (index in oldIndices) {
            assertEquals(extents.getValue(index), viewport.sizeOf(index + 1))
        }
        assertEquals(57.5f, viewport.sizeOf(0))
    }

    @Test
    fun missingTrackedKeyIsDroppedWithinOneScanBudget() {
        val oldIndices = listOf(10, 500, 800)
        val extents = mapOf(10 to 35f, 500 to 81f, 800 to 57f)
        val viewport = LazyViewportWindow()
        viewport.configure(
            1000, 0f, 2, 48f, Orientation.Vertical, 640f,
            countingProvider(1000, prefix = "k"),
        )
        track(viewport, oldIndices.map { it to "k-$it" })
        for (index in oldIndices) viewport.recordMeasurementAndAnchor(index, extents.getValue(index))

        val calls = intArrayOf(0)
        val newKeys = (0 until 1000).filter { it != 500 }.map { "k-$it" as Any }
        viewport.configure(
            999, 0f, 2, 48f, Orientation.Vertical, 640f,
            providerOfKeys(newKeys, calls),
        )
        // 3 old-index checks plus at most one full scan of the 999 surviving keys.
        val budget = oldIndices.size + newKeys.size
        assertTrue(calls[0] <= budget, "Missing key calls=${calls[0]} exceeded one-scan budget $budget")
        assertEquals(35f, viewport.sizeOf(10))
        assertEquals(57f, viewport.sizeOf(799))
        // The deleted key is not preserved; preserved average is (35 + 57) / 2 = 46dp.
        assertEquals(46f, viewport.sizeOf(500))
        assertEquals(46f, viewport.sizeOf(0))
    }

    @Test
    fun distinctExtentsFollowSurvivorsThroughInsertionReorderAndDeletion() {
        val estimate = 48f
        val viewport = LazyViewportWindow()
        viewport.configure(
            6, 0f, 2, estimate, Orientation.Vertical, 400f,
            providerOfKeys(listOf("a", "b", "c", "d", "e", "f")),
        )
        viewport.recordMeasurementAndAnchor(1, 70f)
        viewport.recordMeasurementAndAnchor(3, 110f)
        viewport.recordMeasurementAndAnchor(5, 60f)
        track(viewport, listOf(1 to "b", 3 to "d", 5 to "f"))

        // Insert two items at the front: b -> 3, d -> 5, f -> 7.
        viewport.configure(
            8, 0f, 2, estimate, Orientation.Vertical, 400f,
            providerOfKeys(listOf("x", "y", "a", "b", "c", "d", "e", "f")),
        )
        assertEquals(70f, viewport.sizeOf(3))
        assertEquals(110f, viewport.sizeOf(5))
        assertEquals(60f, viewport.sizeOf(7))
        assertEquals(80f, viewport.sizeOf(0)) // average of 70, 110, 60
        track(viewport, listOf(3 to "b", 5 to "d", 7 to "f"))

        // Reorder: b -> 0, d -> 6, f -> 5.
        viewport.configure(
            8, 0f, 2, estimate, Orientation.Vertical, 400f,
            providerOfKeys(listOf("b", "x", "y", "a", "c", "f", "d", "e")),
        )
        assertEquals(70f, viewport.sizeOf(0))
        assertEquals(110f, viewport.sizeOf(6))
        assertEquals(60f, viewport.sizeOf(5))
        assertEquals(80f, viewport.sizeOf(3))
        track(viewport, listOf(0 to "b", 6 to "d", 5 to "f"))

        // Delete d: b stays at 0, f stays at 5; remaining preserved average is (70 + 60) / 2 = 65dp.
        viewport.configure(
            7, 0f, 2, estimate, Orientation.Vertical, 400f,
            providerOfKeys(listOf("b", "x", "y", "a", "c", "f", "e")),
        )
        assertEquals(70f, viewport.sizeOf(0))
        assertEquals(60f, viewport.sizeOf(5))
        assertEquals(65f, viewport.sizeOf(1))
        assertEquals(65f, viewport.sizeOf(6))
    }

    @Test
    fun customProviderRemapResolvesShiftedKeysInOneForwardScan() {
        val oldIndices = listOf(2, 5, 8)
        val newKeys = buildList<Any> {
            add("inserted-0")
            add("inserted-1")
            for (i in 0 until 10) add("k-$i")
        }
        var keyCalls = 0
        var indexOfKeyCalls = 0
        fun provider(keys: List<Any>, count: Boolean): LazyItemProvider = object : LazyItemProvider {
            override val itemCount: Int get() = keys.size
            override fun key(index: Int): Any {
                if (count) keyCalls++
                return keys[index]
            }

            override fun contentType(index: Int): Any? = null

            @Composable
            @BirchComposable
            override fun ItemContent(index: Int) = Unit

            override fun indexOfKey(key: Any): Int {
                indexOfKeyCalls++
                return keys.indexOf(key)
            }
        }

        val viewport = LazyViewportWindow()
        viewport.configure(
            10, 0f, 1, 50f, Orientation.Vertical, 200f,
            provider((0 until 10).map { "k-$it" }, count = false),
        )
        for ((offset, index) in oldIndices.withIndex()) {
            viewport.recordMeasurementAndAnchor(index, 30f + offset * 20f)
        }
        track(viewport, oldIndices.map { it to "k-$it" })

        viewport.configure(
            newKeys.size, 0f, 1, 50f, Orientation.Vertical, 200f,
            provider(newKeys, count = true),
        )
        // The tracked old indices are checked locally; the indexed reverse lookup owns
        // both successful and missing-key answers, so no full provider scan is needed.
        val budget = oldIndices.size * 2
        assertTrue(keyCalls <= budget, "Custom provider key calls=$keyCalls exceeded budget $budget")
        assertEquals(oldIndices.size, indexOfKeyCalls, "legacy indexed providers should resolve each tracked key")
        assertEquals(30f, viewport.sizeOf(4))
        assertEquals(50f, viewport.sizeOf(7))
        assertEquals(70f, viewport.sizeOf(10))
    }

    @Test
    fun missingIndexedKeyDoesNotScanLargeProvider() {
        var keyCalls = 0
        val old = object : LazyItemProvider {
            override val itemCount = 2
            override fun key(index: Int): Any = "old-$index"
            override fun contentType(index: Int): Any? = null
            @Composable @BirchComposable override fun ItemContent(index: Int) = Unit
            override fun indexOfKey(key: Any): Int = if (key == "old-1") 1 else -1
        }
        val next = object : LazyItemProvider {
            override val itemCount = 100_000
            override fun key(index: Int): Any { keyCalls++; return "new-$index" }
            override fun contentType(index: Int): Any? = null
            @Composable @BirchComposable override fun ItemContent(index: Int) = Unit
            override fun indexOfKey(key: Any): Int = -1
        }
        val viewport = LazyViewportWindow()
        viewport.configure(2, 0f, 1, 50f, Orientation.Vertical, 100f, old)
        viewport.recordMeasurementAndAnchor(1, 91f)
        track(viewport, listOf(1 to "old-1"))
        viewport.configure(100_000, 0f, 1, 50f, Orientation.Vertical, 100f, next)
        assertTrue(keyCalls < 10, "missing indexed key triggered $keyCalls provider key calls")
    }

    @Test
    fun customProviderBatchLookupOwnsReverseLookup() {
        val oldIndices = listOf(1, 3, 6)
        val newKeys = listOf("k-3", "x", "k-6", "y", "k-1")
        var builtInKeyLookupCalls = 0
        var batchLookupCalls = 0
        var batchLookupInput: Set<Any> = emptySet()
        fun provider(providerKeys: List<Any>, count: Boolean): LazyItemProvider =
            object : LazyItemProvider, LazyItemKeyLookup {
                override val itemCount: Int get() = providerKeys.size
                override fun key(index: Int): Any {
                    if (count) builtInKeyLookupCalls++
                    return providerKeys[index]
                }

                override fun contentType(index: Int): Any? = null

                @Composable
                @BirchComposable
                override fun ItemContent(index: Int) = Unit

                override fun indexOfKey(key: Any): Int = providerKeys.indexOf(key)

                override fun indexOfKeys(keys: Collection<Any>): Map<Any, Int> {
                    batchLookupCalls++
                    batchLookupInput = keys.toSet()
                    return keys.mapNotNull { key ->
                        val index = providerKeys.indexOf(key)
                        if (index >= 0) key to index else null
                    }.toMap()
                }
            }

        val viewport = LazyViewportWindow()
        viewport.configure(
            10, 0f, 1, 50f, Orientation.Vertical, 200f,
            provider((0 until 10).map { "k-$it" }, count = false),
        )
        for ((offset, index) in oldIndices.withIndex()) {
            viewport.recordMeasurementAndAnchor(index, 40f + offset * 15f)
        }
        track(viewport, oldIndices.map { it to "k-$it" })

        viewport.configure(
            newKeys.size, 0f, 1, 50f, Orientation.Vertical, 200f,
            provider(newKeys, count = true),
        )
        assertEquals(1, batchLookupCalls, "provider-owned batch lookup must be called once")
        assertEquals(setOf<Any>("k-1", "k-3", "k-6"), batchLookupInput)
        // Old indices 1 and 3 are in range of the new dataset and checked inline; index 6
        // is out of range, so it is sent straight to the provider-owned batch lookup.
        assertEquals(2, builtInKeyLookupCalls, "batch lookup must avoid a forward scan through every item key")
        assertEquals(55f, viewport.sizeOf(0))
        assertEquals(70f, viewport.sizeOf(2))
        assertEquals(40f, viewport.sizeOf(4))
    }

    @Test
    fun sparseExtentStoreHandlesOutOfOrderMeasurementsResizesAndExtremeInputs() {
        val store = ItemExtentStore(initialItemCount = 100_000, gap = 2f, defaultEstimate = 50f)

        // Out-of-order sparse measurements far apart in a 100k dataset.
        assertTrue(store.recordMeasurement(99_999, 120f))
        assertTrue(store.recordMeasurement(0, 30f))
        assertTrue(store.recordMeasurement(50_000, 90f))
        // Average = (120 + 30 + 90) / 3 = 80f
        assertEquals(80f, store.estimatedSize)

        // Offset of 0 = 0; offset of 1 = 30 + 2 = 32; offset of 50_000 = 30 + 49_999 * 80 + 50_000 * 2
        assertEquals(0f, store.offsetOf(0))
        assertEquals(32f, store.offsetOf(1))
        val expected50k = 30f + 49_999 * 80f + 50_000 * 2f
        assertEquals(expected50k, store.offsetOf(50_000), 1f)
        assertEquals(50_000, store.indexAtOffset(expected50k))

        // Update an already measured entry in-place without duplicating sparse rows.
        assertTrue(store.recordMeasurement(50_000, 60f))
        assertEquals(70f, store.estimatedSize) // (120 + 30 + 60) / 3
        assertEquals(60f, store.sizeOf(50_000))

        // Boundary and extreme offset queries must never throw.
        assertEquals(0, store.indexAtOffset(-1000f))
        assertEquals(0, store.indexAtOffset(Float.NaN))
        assertEquals(0, store.indexAtOffset(Float.NEGATIVE_INFINITY))
        assertEquals(0, store.indexAtOffset(Float.POSITIVE_INFINITY))
        assertEquals(99_999, store.indexAtOffset(Float.MAX_VALUE))

        // Resizing with preserved entries filters out-of-range indices and seeds valid ones.
        store.resize(10, preservedSizesByIndex = mapOf(0 to 30f, 50_000 to 60f, -1 to 20f))
        assertEquals(10, store.itemCount)
        assertEquals(30f, store.sizeOf(0))
        assertEquals(30f, store.estimatedSize)
        assertEquals(1, store.measuredCount)

        // Resizing without preserved entries clears measurements back to defaultEstimate.
        store.resize(10)
        assertEquals(0, store.measuredCount)
        assertEquals(50f, store.estimatedSize)

        store.resize(0)
        assertEquals(0f, store.totalContentSize())
        assertEquals(0, store.indexAtOffset(100f))
    }
}
