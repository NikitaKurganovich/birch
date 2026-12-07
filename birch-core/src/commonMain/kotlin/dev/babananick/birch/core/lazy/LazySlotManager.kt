package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.ReusableComposition
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.ui.Orientation

/** Root container of a single composed lazy item slot. */
public open class BirchLazySlotNode : BirchRootNode() {
    /** Main-axis orientation inherited from the owning [BirchLazyListNode]. */
    public var orientation: Orientation = Orientation.Vertical

    /** Called whenever child structure or properties inside this slot change. */
    protected open fun onSlotContentChanged() {}

    override fun onChildInserted(index: Int, child: BirchNode) {
        onSlotContentChanged()
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        onSlotContentChanged()
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        onSlotContentChanged()
    }

    override fun onChildUpdated(child: BirchNode) {
        onSlotContentChanged()
    }
}

/** Represents a composed (or pooled/deactivated) item slot inside a [BirchLazyListNode]. */
public class LazyItemSlot internal constructor(
    public val root: BirchLazySlotNode,
    internal val composition: ReusableComposition,
    index: Int,
    key: Any,
    contentType: Any?,
    boundProviderVersion: Int,
) {
    public var index: Int = index
        internal set
    public var key: Any = key
        internal set
    public var contentType: Any? = contentType
        internal set
    public var active: Boolean = true
        internal set
    internal var boundProviderVersion: Int = boundProviderVersion
}

/**
 * Manages subcompositions and bounded `contentType`-keyed recycling pools for
 * [BirchLazyListNode]. Supports both window-based binding (Web/GTK4/UIKit) and
 * native-pull slot acquisition (Android/SwiftUI).
 */
public class LazySlotManager(
    private val host: BirchLazyListNode,
    private val maxPoolSizePerType: Int = 8,
) {
    private val activeSlots = LinkedHashMap<Any, LazyItemSlot>()
    private val prefetchedSlots = LinkedHashMap<Any, LazyItemSlot>()
    private val recycledPools = mutableMapOf<Any?, ArrayDeque<LazyItemSlot>>()

    public var createdSlotsCount: Int = 0
        private set

    public var reusedSlotsCount: Int = 0
        private set

    public var disposedSlotsCount: Int = 0
        private set

    public val activeSlotCount: Int
        get() = activeSlots.size

    public val prefetchedSlotCount: Int
        get() = prefetchedSlots.size

    public val pooledSlotCount: Int
        get() = recycledPools.values.sumOf { it.size }

    public fun activeSlotsInOrder(): List<LazyItemSlot> = activeSlots.values.toList()

    public fun peekActiveOrPrefetched(key: Any): LazyItemSlot? =
        activeSlots[key] ?: prefetchedSlots[key]

    /**
     * Single composable wrapper factory so every `setContent` / `setContentWithReuse`
     * call shares the exact same Compose compiler group key and preserves reuse/state.
     */
    private fun slotContent(
        provider: LazyItemProvider,
        index: Int,
    ): @Composable @BirchComposable () -> Unit = {
        provider.ItemContent(index)
    }

    /**
     * Synchronizes active slots to exactly match [range]:
     * 1. Outgoing slots are detached and deactivated into the per-`contentType` pool first.
     * 2. Incoming slots reuse pooled compositions (`setContentWithReuse`), promote prefetched
     *    slots, update active slots (`setContent`), or allocate fresh `ReusableComposition`s.
     */
    public fun bindWindow(
        range: IntRange,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ) {
        val targetKeys = LinkedHashMap<Any, Int>()
        if (!range.isEmpty()) {
            for (index in range) {
                val key = provider.key(index)
                if (targetKeys.put(key, index) != null) {
                    throw IllegalArgumentException(
                        "Key \"$key\" was already used. If you are using LazyColumn/LazyRow please make sure you provide a unique key for each item.",
                    )
                }
            }
        }

        // Phase 1: deactivate outgoing active slots FIRST so they can be reused by incoming items.
        val outgoing = activeSlots.keys.filter { it !in targetKeys }
        for (key in outgoing) {
            val slot = activeSlots.remove(key) ?: continue
            deactivateAndPoolSlot(slot)
        }

        // Also drop stale prefetched slots outside targetKeys to free pool capacity.
        val stalePrefetched = prefetchedSlots.keys.filter { it !in targetKeys }
        for (key in stalePrefetched) {
            val slot = prefetchedSlots.remove(key) ?: continue
            poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
        }

        // Phase 2: attach/reuse/create incoming slots in exact range order.
        val orderedActive = LinkedHashMap<Any, LazyItemSlot>(targetKeys.size)
        for ((key, index) in targetKeys) {
            val contentType = provider.contentType(index)
            val existing = activeSlots.remove(key)
            if (existing != null) {
                val needsUpdate = existing.boundProviderVersion != providerVersion || existing.index != index
                existing.index = index
                existing.contentType = contentType
                existing.active = true
                existing.root.orientation = host.orientation
                if (needsUpdate) {
                    existing.boundProviderVersion = providerVersion
                    existing.composition.setContent(slotContent(provider, index))
                }
                orderedActive[key] = existing
                continue
            }

            val prefetched = prefetchedSlots.remove(key)
            if (prefetched != null) {
                val needsUpdate = prefetched.boundProviderVersion != providerVersion || prefetched.index != index
                prefetched.index = index
                prefetched.contentType = contentType
                prefetched.active = true
                prefetched.root.orientation = host.orientation
                if (needsUpdate) {
                    prefetched.boundProviderVersion = providerVersion
                    prefetched.composition.setContent(slotContent(provider, index))
                }
                orderedActive[key] = prefetched
                host.onSlotAttached(prefetched)
                continue
            }

            val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
            orderedActive[key] = slot
            host.onSlotAttached(slot)
        }

        activeSlots.clear()
        activeSlots.putAll(orderedActive)
    }

    /** Native-pull acquisition for [index] (used by Android / SwiftUI backends). */
    public fun acquireSlot(
        index: Int,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ): LazyItemSlot {
        val key = provider.key(index)
        val contentType = provider.contentType(index)

        activeSlots[key]?.let { existing ->
            val needsUpdate = existing.boundProviderVersion != providerVersion || existing.index != index
            existing.index = index
            existing.contentType = contentType
            existing.active = true
            existing.root.orientation = host.orientation
            if (needsUpdate) {
                existing.boundProviderVersion = providerVersion
                existing.composition.setContent(slotContent(provider, index))
            }
            return existing
        }

        prefetchedSlots.remove(key)?.let { prefetched ->
            val needsUpdate = prefetched.boundProviderVersion != providerVersion || prefetched.index != index
            prefetched.index = index
            prefetched.contentType = contentType
            prefetched.active = true
            prefetched.root.orientation = host.orientation
            if (needsUpdate) {
                prefetched.boundProviderVersion = providerVersion
                prefetched.composition.setContent(slotContent(provider, index))
            }
            activeSlots[key] = prefetched
            host.onSlotAttached(prefetched)
            return prefetched
        }

        val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
        activeSlots[key] = slot
        host.onSlotAttached(slot)
        return slot
    }

    /** Releases an active or prefetched slot identified by [key] into the pool (or disposes it). */
    public fun releaseSlot(key: Any) {
        val active = activeSlots.remove(key)
        if (active != null) {
            deactivateAndPoolSlot(active)
            return
        }
        val prefetched = prefetchedSlots.remove(key)
        if (prefetched != null) {
            poolOrDisposeDeactivated(prefetched, alreadyDeactivated = false)
        }
    }

    /** Pre-composes items in [range] that are not yet active or prefetched. */
    public fun prefetchRange(
        range: IntRange,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ) {
        val wantedKeys = LinkedHashMap<Any, Int>()
        if (!range.isEmpty() && provider.itemCount > 0) {
            val lo = range.first.coerceAtLeast(0)
            val hi = range.last.coerceAtMost(provider.itemCount - 1)
            for (index in lo..hi) {
                val key = provider.key(index)
                wantedKeys[key] = index
            }
        }

        val stale = prefetchedSlots.keys.filter { it !in wantedKeys }
        for (key in stale) {
            val slot = prefetchedSlots.remove(key) ?: continue
            poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
        }

        for ((key, index) in wantedKeys) {
            if (key in activeSlots) continue
            val existing = prefetchedSlots[key]
            if (existing != null) {
                if (existing.boundProviderVersion != providerVersion || existing.index != index) {
                    existing.index = index
                    existing.contentType = provider.contentType(index)
                    existing.boundProviderVersion = providerVersion
                    existing.composition.setContent(slotContent(provider, index))
                }
                continue
            }
            val contentType = provider.contentType(index)
            val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
            slot.active = false
            prefetchedSlots[key] = slot
        }
    }

    /** Deactivates all currently active and prefetched slots (e.g., when a nested list is deactivated). */
    public fun deactivateAll() {
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            deactivateAndPoolSlot(slot)
        }
        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
        }
    }

    /** Permanently disposes all active, prefetched, and pooled slots. */
    public fun disposeAll() {
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            slot.active = false
            host.onSlotDetached(slot)
            disposeSlot(slot)
        }

        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            slot.active = false
            disposeSlot(slot)
        }

        val poolLists = recycledPools.values.toList()
        recycledPools.clear()
        for (queue in poolLists) {
            while (queue.isNotEmpty()) {
                disposeSlot(queue.removeFirst())
            }
        }
    }

    private fun acquireFromPoolOrCreate(
        index: Int,
        key: Any,
        contentType: Any?,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ): LazyItemSlot {
        val pool = recycledPools[contentType]
        val pooled = pool?.removeFirstOrNull()
        if (pool != null && pool.isEmpty()) {
            recycledPools.remove(contentType)
        }
        if (pooled != null) {
            pooled.index = index
            pooled.key = key
            pooled.contentType = contentType
            pooled.active = true
            pooled.root.orientation = host.orientation
            pooled.boundProviderVersion = providerVersion
            reusedSlotsCount++
            pooled.composition.setContentWithReuse(slotContent(provider, index))
            return pooled
        }

        val slotRoot = host.createSlotNode().apply {
            orientation = host.orientation
        }
        val composition = ReusableComposition(BirchApplier(slotRoot), parentContext)
        val slot = LazyItemSlot(
            root = slotRoot,
            composition = composition,
            index = index,
            key = key,
            contentType = contentType,
            boundProviderVersion = providerVersion,
        )
        createdSlotsCount++
        composition.setContent(slotContent(provider, index))
        return slot
    }

    private fun deactivateAndPoolSlot(slot: LazyItemSlot) {
        slot.active = false
        host.onSlotDetached(slot)
        poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
    }

    private fun poolOrDisposeDeactivated(slot: LazyItemSlot, alreadyDeactivated: Boolean) {
        slot.active = false
        val queue = recycledPools.getOrPut(slot.contentType) { ArrayDeque() }
        if (queue.size < maxPoolSizePerType) {
            if (!alreadyDeactivated) {
                slot.composition.deactivate()
            }
            queue.addLast(slot)
        } else {
            disposeSlot(slot)
        }
    }

    private fun disposeSlot(slot: LazyItemSlot) {
        slot.composition.dispose()
        slot.root.clearChildren()
        host.onSlotDisposed(slot)
        disposedSlotsCount++
    }
}
