package dev.babananick.birch.core.lazy

import dev.babananick.birch.core.ui.Orientation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private fun Float.safeFiniteNonNegative(): Float =
    if (isFinite() && this > 0f) this else 0f

private fun Float.safeEstimate(): Float =
    if (isFinite() && this >= 1f) this else 1f

private fun Double.safeFiniteFloat(): Float =
    if (isFinite()) coerceIn(0.0, Float.MAX_VALUE.toDouble()).toFloat() else Float.MAX_VALUE

/**
 * Sparse sorted-array extent store supporting O(log M) prefix offsets, O(log M)
 * offset-to-index lookup, O(M) memory (where M is the number of measured items,
 * not total itemCount), and dynamic running-average estimation for unmeasured items.
 */
internal class ItemExtentStore(
    initialItemCount: Int = 0,
    gap: Float = 0f,
    defaultEstimate: Float = 48f,
) {
    var itemCount: Int = initialItemCount.coerceAtLeast(0)
        private set
    var gap: Float = gap.safeFiniteNonNegative()
        set(value) { field = value.safeFiniteNonNegative() }
    var defaultEstimate: Float = defaultEstimate.safeEstimate()
        set(value) { field = value.safeEstimate() }

    // Sorted measured item indices [0 until measuredCount] and their sizes, plus
    // lazily refreshed prefix sums [0..measuredCount].
    private var measuredIndices = IntArray(0)
    private var measuredSizes = FloatArray(0)
    private var prefixSums = DoubleArray(1)
    private var dirtyPrefixFrom: Int = 0

    var measuredCount: Int = 0
        private set
    private var measuredSum: Double = 0.0

    val estimatedSize: Float
        get() = if (measuredCount > 0) {
            (measuredSum / measuredCount).safeFiniteFloat().coerceAtLeast(1f)
        } else {
            defaultEstimate
        }

    fun sizeOf(index: Int): Float {
        if (index !in 0 until itemCount) return estimatedSize
        val pos = binarySearchIndex(index)
        return if (pos >= 0) measuredSizes[pos] else estimatedSize
    }

    fun isMeasured(index: Int): Boolean =
        index in 0 until itemCount && binarySearchIndex(index) >= 0

    /** Start offset in dp of item [index] along the main axis. Runs in O(log M). */
    fun offsetOf(index: Int): Float {
        if (itemCount == 0 || index <= 0) return 0f
        val clamped = index.coerceAtMost(itemCount)
        val mCount = if (measuredCount == 0) 0 else lowerBound(clamped)
        val mSum = if (mCount == 0) 0.0 else prefixSum(mCount)
        val unmeasured = clamped - mCount
        val totalGaps = min(clamped, (itemCount - 1).coerceAtLeast(0))
        return (mSum + unmeasured.toDouble() * estimatedSize.toDouble() + totalGaps.toDouble() * gap.toDouble())
            .safeFiniteFloat()
    }

    /** Total scrollable content extent in dp. Runs in O(1). */
    fun totalContentSize(): Float {
        if (itemCount == 0) return 0f
        val unmeasured = itemCount - measuredCount
        return (measuredSum + unmeasured.toDouble() * estimatedSize.toDouble() + (itemCount - 1).toDouble() * gap.toDouble())
            .safeFiniteFloat()
    }

    /**
     * Finds the largest item index whose start offset is <= [offset] (or 0 if
     * [offset] <= 0, or `itemCount - 1` if past the end). Runs in O(log M).
     */
    fun indexAtOffset(offset: Float): Int {
        if (itemCount <= 1 || !offset.isFinite() || offset <= 0f) return 0
        if (offsetOf(itemCount - 1) <= offset) return itemCount - 1

        if (measuredCount == 0) {
            return uniformIndexInRange(offset, 0, itemCount - 1)
        }

        // Find largest measured slot k with offsetOf(measuredIndices[k]) <= offset.
        var lo = 0
        var hi = measuredCount - 1
        var bestK = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (offsetOf(measuredIndices[mid]) <= offset) {
                bestK = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        if (bestK < 0) {
            val end = (measuredIndices[0] - 1).coerceAtLeast(0)
            return uniformIndexInRange(offset, 0, end)
        }

        val rangeStart = measuredIndices[bestK]
        val rangeEnd = if (bestK + 1 < measuredCount) measuredIndices[bestK + 1] - 1 else itemCount - 1
        if (rangeStart >= rangeEnd || offsetOf(rangeStart + 1) > offset) {
            return rangeStart
        }
        return uniformIndexInRange(offset, rangeStart + 1, rangeEnd)
    }

    /**
     * Locates the largest index in `[start, end]` with `offsetOf(idx) <= offset`,
     * given that every item in `[start, end)` is unmeasured (uniform stride).
     */
    private fun uniformIndexInRange(offset: Float, start: Int, end: Int): Int {
        if (start >= end) return start
        if (offsetOf(end) <= offset) return end
        val baseOffset = offsetOf(start).toDouble()
        val stride = estimatedSize.toDouble() + gap.toDouble()
        val maxStep = (end - start).toLong()
        val step = if (stride > 0.0) {
            val raw = (offset.toDouble() - baseOffset) / stride
            when {
                !raw.isFinite() || raw <= 0.0 -> 0L
                raw >= maxStep.toDouble() -> maxStep
                else -> raw.toLong()
            }
        } else {
            0L
        }
        var cand = start + step.toInt()
        var steps = 0
        while (cand < end && offsetOf(cand + 1) <= offset && steps < 4) {
            cand++
            steps++
        }
        if (cand < end && offsetOf(cand + 1) <= offset) {
            var lo = cand
            var hi = end
            while (lo < hi) {
                val mid = (lo + hi + 1) ushr 1
                if (offsetOf(mid) <= offset) lo = mid else hi = mid - 1
            }
            return lo
        }
        steps = 0
        while (cand > start && offsetOf(cand) > offset && steps < 4) {
            cand--
            steps++
        }
        if (cand > start && offsetOf(cand) > offset) {
            var lo = start
            var hi = cand - 1
            while (lo < hi) {
                val mid = (lo + hi + 1) ushr 1
                if (offsetOf(mid) <= offset) lo = mid else hi = mid - 1
            }
            return lo
        }
        return cand
    }

    /** Records an observed extent for item [index]. Returns true if changed. */
    fun recordMeasurement(index: Int, size: Float): Boolean {
        if (index !in 0 until itemCount || !size.isFinite() || size < 0f) return false
        val pos = binarySearchIndex(index)
        if (pos >= 0) {
            val old = measuredSizes[pos]
            if (abs(old - size) < 0.5f) return false
            measuredSizes[pos] = size
            measuredSum += size.toDouble() - old.toDouble()
            if (pos < dirtyPrefixFrom) dirtyPrefixFrom = pos
            return true
        }

        val insertPos = -pos - 1
        ensureCapacity(measuredCount + 1)
        if (insertPos < measuredCount) {
            measuredIndices.copyInto(measuredIndices, insertPos + 1, insertPos, measuredCount)
            measuredSizes.copyInto(measuredSizes, insertPos + 1, insertPos, measuredCount)
        }
        measuredIndices[insertPos] = index
        measuredSizes[insertPos] = size
        measuredCount++
        measuredSum += size.toDouble()
        if (insertPos < dirtyPrefixFrom) dirtyPrefixFrom = insertPos
        return true
    }

    /** Rebuilds the store for [newItemCount] in O(M), optionally seeding [preservedSizesByIndex]. */
    fun resize(newItemCount: Int, preservedSizesByIndex: Map<Int, Float>? = null) {
        val n = newItemCount.coerceAtLeast(0)
        itemCount = n
        measuredCount = 0
        measuredSum = 0.0
        dirtyPrefixFrom = 0
        if (preservedSizesByIndex.isNullOrEmpty() || n == 0) return

        val valid = ArrayList<Pair<Int, Float>>(preservedSizesByIndex.size)
        for ((idx, sz) in preservedSizesByIndex) {
            if (idx in 0 until n && sz.isFinite() && sz >= 0f) {
                valid += idx to sz
            }
        }
        if (valid.isEmpty()) return
        valid.sortBy { it.first }
        ensureCapacity(valid.size)
        var sum = 0.0
        for (i in valid.indices) {
            val (idx, sz) = valid[i]
            measuredIndices[i] = idx
            measuredSizes[i] = sz
            sum += sz.toDouble()
            prefixSums[i + 1] = sum
        }
        measuredCount = valid.size
        measuredSum = sum
        dirtyPrefixFrom = valid.size
    }

    private fun ensureCapacity(required: Int) {
        if (required <= measuredIndices.size) return
        val nextCap = max(16, max(required, measuredIndices.size * 2))
        measuredIndices = measuredIndices.copyOf(nextCap)
        measuredSizes = measuredSizes.copyOf(nextCap)
        prefixSums = prefixSums.copyOf(nextCap + 1)
    }

    private fun binarySearchIndex(target: Int): Int {
        var lo = 0
        var hi = measuredCount - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val value = measuredIndices[mid]
            when {
                value < target -> lo = mid + 1
                value > target -> hi = mid - 1
                else -> return mid
            }
        }
        return -(lo + 1)
    }

    /** Number of measured entries with index strictly less than [target]. */
    private fun lowerBound(target: Int): Int {
        var lo = 0
        var hi = measuredCount
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (measuredIndices[mid] < target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun prefixSum(count: Int): Double {
        if (dirtyPrefixFrom < count) {
            var acc = prefixSums[dirtyPrefixFrom]
            for (i in dirtyPrefixFrom until count) {
                acc += measuredSizes[i].toDouble()
                prefixSums[i + 1] = acc
            }
            dirtyPrefixFrom = count
        }
        return prefixSums[count]
    }
}

/** Computed viewport snapshot returned by [LazyViewportWindow.computeLayoutInfo]. */
public data class ViewportSnapshot(
    public val firstVisibleIndex: Int,
    public val firstVisibleScrollOffset: Float,
    public val layoutInfo: LazyListLayoutInfo,
    public val canScrollBackward: Boolean,
    public val canScrollForward: Boolean,
    public val totalContentSize: Float,
)

/**
 * Pure-Kotlin viewport virtualization engine shared by viewport-driven renderers
 * (Web, GTK4, UIKit). Maintains scroll offset, active+overscan window bounds,
 * dynamic Fenwick-tree item extents, and scroll anchoring.
 */
public class LazyViewportWindow(
    public val fallbackViewportSize: Float = 600f,
) {
    private val extentStore = ItemExtentStore()
    private var lastTrackedKeys: MutableMap<Int, Any> = mutableMapOf()

    public var scrollOffset: Float = 0f
        private set

    public var viewportSize: Float = 0f
        private set

    public var orientation: Orientation = Orientation.Vertical
        private set

    public var overscan: Int = 2
        private set

    public var gap: Float = 0f
        private set

    public var itemCount: Int = 0
        private set

    public var anchorIndex: Int = 0
        private set

    public val effectiveViewportSize: Float
        get() = if (viewportSize > 0f) viewportSize else fallbackViewportSize

    public fun totalContentSize(): Float = extentStore.totalContentSize()

    public fun maxScrollOffset(): Float = (totalContentSize() - effectiveViewportSize).coerceAtLeast(0f)

    public fun offsetOf(index: Int): Float = extentStore.offsetOf(index)

    public fun sizeOf(index: Int): Float = extentStore.sizeOf(index)

    public fun configure(
        itemCount: Int,
        gap: Float,
        overscan: Int,
        estimatedItemSize: Float,
        orientation: Orientation,
        viewportSize: Float,
        provider: LazyItemProvider,
    ) {
        val nextCount = itemCount.coerceAtLeast(0)
        val nextGap = gap.safeFiniteNonNegative()
        val nextOverscan = overscan.coerceAtLeast(0)
        val nextEstimate = estimatedItemSize.safeEstimate()
        val nextViewport = viewportSize.safeFiniteNonNegative()

        val canRemap = nextCount > 0 && this.itemCount > 0
        val needResize = nextCount != this.itemCount || hasTrackedKeyMismatch(nextCount, provider)
        if (needResize) {
            val preserved = if (canRemap) HashMap<Int, Float>() else null
            val unresolved = if (canRemap) mutableListOf<Pair<Any, Float>>() else null
            if (preserved != null && unresolved != null) {
                for ((oldIdx, oldKey) in lastTrackedKeys) {
                    if (!extentStore.isMeasured(oldIdx)) continue
                    val size = extentStore.sizeOf(oldIdx)
                    val atSameIndex = oldIdx in 0 until nextCount && provider.key(oldIdx) == oldKey
                    if (atSameIndex) {
                        preserved[oldIdx] = size
                    } else {
                        unresolved += oldKey to size
                    }
                }
                if (unresolved.isNotEmpty()) {
                    val resolved = resolveTrackedKeys(provider, unresolved.map { it.first }, nextCount)
                    for ((key, size) in unresolved) {
                        val newIdx = resolved[key] ?: continue
                        if (newIdx in 0 until nextCount) {
                            preserved[newIdx] = size
                        }
                    }
                }
            }
            extentStore.gap = nextGap
            extentStore.defaultEstimate = nextEstimate
            extentStore.resize(nextCount, preserved)
            lastTrackedKeys.clear()
        } else {
            extentStore.gap = nextGap
            extentStore.defaultEstimate = nextEstimate
        }

        this.itemCount = nextCount
        this.gap = nextGap
        this.overscan = nextOverscan
        this.orientation = orientation
        this.viewportSize = nextViewport

        setScrollOffset(scrollOffset)
    }

    private fun hasTrackedKeyMismatch(nextCount: Int, provider: LazyItemProvider): Boolean {
        for ((idx, oldKey) in lastTrackedKeys) {
            if (idx !in 0 until nextCount || provider.key(idx) != oldKey) {
                return true
            }
        }
        return false
    }

    private fun resolveTrackedKeys(
        provider: LazyItemProvider,
        keys: Collection<Any>,
        itemCount: Int,
    ): Map<Any, Int> {
        if (keys.isEmpty() || itemCount <= 0) return emptyMap()
        if (provider is LazyItemKeyLookup) {
            val owned = provider.indexOfKeys(keys)
            val validated = HashMap<Any, Int>(owned.size)
            for ((key, index) in owned) {
                if (index in 0 until itemCount) validated[key] = index
            }
            return validated
        }
        // Providers without batch lookup resolve each key through indexOfKey.
        // An absent key needs no additional scan.
        val indexed = HashMap<Any, Int>()
        for (key in keys) {
            val index = provider.indexOfKey(key)
            if (index in 0 until itemCount) indexed[key] = index
        }
        return indexed
    }

    /** Clamps [offset] to valid scroll bounds and refreshes [anchorIndex]. */
    public fun setScrollOffset(offset: Float): Float {
        val safeOffset = offset.safeFiniteNonNegative()
        val clamped = safeOffset.coerceIn(0f, maxScrollOffset())
        scrollOffset = clamped
        anchorIndex = if (itemCount > 0) extentStore.indexAtOffset(clamped) else 0
        return clamped
    }

    /**
     * Records a measured main-axis size for item [index] and applies scroll
     * anchoring so [anchorIndex] stays visually pinned in place.
     *
     * @return applied scroll delta in dp (positive if scrollOffset increased).
     */
    public fun recordMeasurementAndAnchor(index: Int, measuredSize: Float): Float {
        if (index !in 0 until itemCount || !measuredSize.isFinite() || measuredSize < 0f) return 0f
        val oldAnchorOffset = extentStore.offsetOf(anchorIndex)
        if (!extentStore.recordMeasurement(index, measuredSize)) return 0f
        val newAnchorOffset = extentStore.offsetOf(anchorIndex)
        val delta = newAnchorOffset - oldAnchorOffset
        val prevScroll = scrollOffset
        val nextScroll = if (abs(delta) >= 0.5f) {
            (prevScroll + delta).safeFiniteNonNegative().coerceIn(0f, maxScrollOffset())
        } else {
            prevScroll.coerceIn(0f, maxScrollOffset())
        }
        scrollOffset = nextScroll
        return nextScroll - prevScroll
    }

    /** Computes the inclusive item index range to compose (visible window + overscan). */
    public fun computeActiveRange(): IntRange {
        if (itemCount <= 0) return IntRange.EMPTY
        val vp = effectiveViewportSize
        val start = extentStore.indexAtOffset(scrollOffset)
        val endOffset = (scrollOffset + vp - 0.001f).let { if (it.isFinite()) max(scrollOffset, it) else Float.MAX_VALUE }
        val end = extentStore.indexAtOffset(endOffset)
        val lo = (start.toLong() - overscan.toLong()).coerceAtLeast(0L).toInt()
        val hi = (end.toLong() + overscan.toLong()).coerceAtMost((itemCount - 1).toLong()).toInt()
        return lo..hi
    }

    /** Records keys for the active slots so future dataset changes can detect shifts. */
    public fun updateTrackedKeys(slots: Collection<LazyItemSlot>) {
        lastTrackedKeys.clear()
        for (slot in slots) {
            lastTrackedKeys[slot.index] = slot.key
        }
    }

    /** Computes the target scroll offset required to place [index] at [itemScrollOffset]. */
    public fun targetScrollOffsetFor(index: Int, itemScrollOffset: Float = 0f): Float {
        if (itemCount <= 0) return 0f
        val clampedIndex = index.coerceIn(0, itemCount - 1)
        val safeItemOffset = itemScrollOffset.safeFiniteNonNegative()
        val raw = extentStore.offsetOf(clampedIndex).toDouble() + safeItemOffset.toDouble()
        val target = raw.safeFiniteFloat()
        return target.coerceIn(0f, maxScrollOffset())
    }

    /** Jumps scroll offset so item [index] sits at [itemScrollOffset] past the viewport start. */
    public fun scrollToItem(index: Int, itemScrollOffset: Float = 0f): Float {
        if (itemCount <= 0) {
            scrollOffset = 0f
            anchorIndex = 0
            return 0f
        }
        val clampedIndex = index.coerceIn(0, itemCount - 1)
        val target = targetScrollOffsetFor(clampedIndex, itemScrollOffset)
        scrollOffset = target
        anchorIndex = extentStore.indexAtOffset(target)
        return target
    }

    /** Builds a [ViewportSnapshot] describing visible items and scroll boundaries. */
    public fun computeLayoutInfo(provider: LazyItemProvider): ViewportSnapshot {
        val count = min(itemCount, provider.itemCount)
        if (count <= 0) {
            return ViewportSnapshot(
                firstVisibleIndex = 0,
                firstVisibleScrollOffset = 0f,
                layoutInfo = LazyListLayoutInfo(
                    visibleItemsInfo = emptyList(),
                    viewportStartOffset = 0f,
                    viewportEndOffset = effectiveViewportSize,
                    totalItemsCount = 0,
                    viewportSize = effectiveViewportSize,
                    orientation = orientation,
                ),
                canScrollBackward = false,
                canScrollForward = false,
                totalContentSize = 0f,
            )
        }
        val vp = effectiveViewportSize
        val scroll = scrollOffset
        val startCandidate = extentStore.indexAtOffset(scroll)
        val endCandidate = extentStore.indexAtOffset((scroll + vp - 0.001f).coerceAtLeast(scroll))

        val visible = ArrayList<LazyListItemInfo>((endCandidate - startCandidate + 1).coerceAtLeast(1))
        for (idx in startCandidate..endCandidate) {
            val itemStart = extentStore.offsetOf(idx)
            val itemSize = extentStore.sizeOf(idx)
            if (itemStart + itemSize > scroll && itemStart < scroll + vp) {
                visible += LazyListItemInfo(
                    index = idx,
                    key = provider.key(idx),
                    offset = itemStart - scroll,
                    size = itemSize,
                    contentType = provider.contentType(idx),
                )
            }
        }
        val firstVisible = visible.firstOrNull()
        val firstIndex = firstVisible?.index ?: startCandidate
        val firstOffset = firstVisible?.let { max(0f, -it.offset) } ?: 0f
        val maxScroll = maxScrollOffset()

        return ViewportSnapshot(
            firstVisibleIndex = firstIndex,
            firstVisibleScrollOffset = firstOffset,
            layoutInfo = LazyListLayoutInfo(
                visibleItemsInfo = visible,
                viewportStartOffset = 0f,
                viewportEndOffset = vp,
                totalItemsCount = count,
                viewportSize = vp,
                orientation = orientation,
            ),
            canScrollBackward = scroll > 0.5f,
            canScrollForward = scroll < maxScroll - 0.5f,
            totalContentSize = totalContentSize(),
        )
    }

    /** Creates a [LazyScrollDriver] backed by this [LazyViewportWindow]. */
    public fun createScrollDriver(onScrollApplied: (Float) -> Unit): LazyScrollDriver =
        object : LazyScrollDriver {
            override val currentScrollOffset: Float
                get() = scrollOffset

            override fun scrollToItem(index: Int, scrollOffset: Float) {
                val applied = this@LazyViewportWindow.scrollToItem(index, scrollOffset)
                onScrollApplied(applied)
            }

            override fun targetScrollOffsetFor(index: Int, scrollOffset: Float): Float =
                this@LazyViewportWindow.targetScrollOffsetFor(index, scrollOffset)

            override fun scrollToAbsoluteOffset(offset: Float) {
                val applied = this@LazyViewportWindow.setScrollOffset(offset)
                onScrollApplied(applied)
            }

            override fun maxScrollOffset(): Float = this@LazyViewportWindow.maxScrollOffset()
        }
}
