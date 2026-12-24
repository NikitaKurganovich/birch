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

        // Phase 2: attach/reuse/create incoming slots in exact range order. The slot maps
        // are only peeked while composing — ownership transfers at the single commit point
        // below — so a failed bind leaves every previously owned slot owned, and slots this
        // pass attached are unwound in reverse order. No map snapshots are needed.
        val orderedActive = LinkedHashMap<Any, LazyItemSlot>(targetKeys.size)
        val pending = mutableListOf<PendingSlotBind>()
        try {
            for ((key, index) in targetKeys) {
                val contentType = provider.contentType(index)
                val existing = activeSlots[key]
                if (existing != null) {
                    updateSlotContent(existing, index, contentType, provider, providerVersion)
                    existing.active = true
                    orderedActive[key] = existing
                    continue
                }

                val prefetched = prefetchedSlots[key]
                if (prefetched != null) {
                    updateSlotContent(prefetched, index, contentType, provider, providerVersion)
                    prefetched.active = true
                    orderedActive[key] = prefetched
                    val record = PendingSlotBind(key, prefetched, acquired = false)
                    pending += record
                    host.onSlotAttached(prefetched)
                    record.attached = true
                    continue
                }

                val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
                orderedActive[key] = slot
                val record = PendingSlotBind(key, slot, acquired = true)
                pending += record
                host.onSlotAttached(slot)
                record.attached = true
            }

            // Commit point: every slot composition succeeded and no throwing calls follow.
            activeSlots.clear()
            activeSlots.putAll(orderedActive)
            for (record in pending) {
                if (!record.acquired) prefetchedSlots.remove(record.key)
            }
        } catch (t: Throwable) {
            // Roll back the partial Phase-2 work in reverse acquisition order: dispose slots
            // this pass acquired, best-effort detach every slot that reached the host — even
            // one whose onSlotAttached itself threw, which may hold a partial native
            // attachment — and leave previously owned slots owned. A promoted prefetched slot
            // returns to the prefetch pool only when its attach completed and the rollback
            // detach succeeded; a slot whose detach throws may still be natively attached, so
            // it is disposed and never kept in the pool or prefetch. The original error is
            // rethrown with cleanup failures suppressed.
            var failure: Throwable = t
            for (record in pending.asReversed()) {
                val slot = record.slot
                slot.active = false
                var detachFailed = false
                try {
                    host.onSlotDetached(slot)
                } catch (cleanup: Throwable) {
                    detachFailed = true
                    failure.addSuppressed(cleanup)
                }
                if (record.acquired || !record.attached || detachFailed) {
                    if (!record.acquired) prefetchedSlots.remove(record.key)
                    try {
                        disposeSlot(slot)
                    } catch (cleanup: Throwable) {
                        failure.addSuppressed(cleanup)
                    }
                }
            }
            throw failure
        }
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
            updateSlotContent(existing, index, contentType, provider, providerVersion)
            existing.active = true
            return existing
        }

        prefetchedSlots.remove(key)?.let { prefetched ->
            try {
                updateSlotContent(prefetched, index, contentType, provider, providerVersion)
            } catch (t: Throwable) {
                prefetchedSlots[key] = prefetched
                throw t
            }
            prefetched.active = true
            activeSlots[key] = prefetched
            try {
                host.onSlotAttached(prefetched)
            } catch (t: Throwable) {
                // The attach may have partially mutated the host, so the slot is unsafe to
                // hand back to the prefetch pool. Best-effort detach it, then dispose it
                // instead of stranding or reusing it; the original error is rethrown with
                // cleanup failures suppressed.
                activeSlots.remove(key)
                prefetched.active = false
                try {
                    host.onSlotDetached(prefetched)
                } catch (cleanup: Throwable) {
                    t.addSuppressed(cleanup)
                }
                try {
                    disposeSlot(prefetched)
                } catch (cleanup: Throwable) {
                    t.addSuppressed(cleanup)
                }
                throw t
            }
            return prefetched
        }

        val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
        activeSlots[key] = slot
        try {
            host.onSlotAttached(slot)
        } catch (t: Throwable) {
            // The host never completed the attach; best-effort detach it (a partial
            // mutation may remain), then dispose instead of stranding the slot.
            activeSlots.remove(key)
            slot.active = false
            try {
                host.onSlotDetached(slot)
            } catch (cleanup: Throwable) {
                t.addSuppressed(cleanup)
            }
            try {
                disposeSlot(slot)
            } catch (cleanup: Throwable) {
                t.addSuppressed(cleanup)
            }
            throw t
        }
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
                val contentType = provider.contentType(index)
                updateSlotContent(existing, index, contentType, provider, providerVersion)
                existing.active = false
                continue
            }
            val contentType = provider.contentType(index)
            val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
            slot.active = false
            prefetchedSlots[key] = slot
        }
    }

    /**
     * Deactivates all currently active and prefetched slots (e.g., when a nested list is
     * deactivated). A failing slot never strands the remaining outgoing slots: every slot
     * is still processed, and the first failure is rethrown with the others suppressed.
     */
    public fun deactivateAll() {
        var failure: Throwable? = null
        fun attempt(block: () -> Unit) {
            try {
                block()
            } catch (t: Throwable) {
                val first = failure
                if (first == null) failure = t else first.addSuppressed(t)
            }
        }
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            attempt { deactivateAndPoolSlot(slot) }
        }
        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            attempt { poolOrDisposeDeactivated(slot, alreadyDeactivated = false) }
        }
        failure?.let { throw it }
    }

    /**
     * Permanently disposes all active, prefetched, and pooled slots. A failing slot never
     * strands the remaining ones: every slot is still disposed, and the first failure is
     * rethrown with the others suppressed.
     */
    public fun disposeAll() {
        var failure: Throwable? = null
        fun attempt(block: () -> Unit) {
            try {
                block()
            } catch (t: Throwable) {
                val first = failure
                if (first == null) failure = t else first.addSuppressed(t)
            }
        }
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            slot.active = false
            attempt { host.onSlotDetached(slot) }
            attempt { disposeSlot(slot) }
        }

        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            slot.active = false
            attempt { disposeSlot(slot) }
        }

        val poolLists = recycledPools.values.toList()
        recycledPools.clear()
        for (queue in poolLists) {
            while (queue.isNotEmpty()) {
                val slot = queue.removeFirst()
                attempt { disposeSlot(slot) }
            }
        }
        failure?.let { throw it }
    }

    private fun updateSlotContent(
        slot: LazyItemSlot,
        index: Int,
        contentType: Any?,
        provider: LazyItemProvider,
        providerVersion: Int,
    ) {
        slot.root.orientation = host.orientation
        val needsUpdate = slot.boundProviderVersion != providerVersion || slot.index != index
        if (needsUpdate) {
            // Only commit metadata (especially boundProviderVersion) once the new content
            // has actually been installed; a throwing item must stay retryable.
            slot.composition.setContent(slotContent(provider, index))
        }
        slot.index = index
        slot.contentType = contentType
        slot.boundProviderVersion = providerVersion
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
            pooled.root.orientation = host.orientation
            try {
                pooled.composition.setContentWithReuse(slotContent(provider, index))
            } catch (t: Throwable) {
                pooled.active = false
                try {
                    disposeSlot(pooled)
                } catch (cleanup: Throwable) {
                    t.addSuppressed(cleanup)
                }
                throw t
            }
            pooled.index = index
            pooled.key = key
            pooled.contentType = contentType
            pooled.active = true
            pooled.boundProviderVersion = providerVersion
            reusedSlotsCount++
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
        try {
            composition.setContent(slotContent(provider, index))
        } catch (t: Throwable) {
            slot.active = false
            try {
                disposeSlot(slot)
            } catch (cleanup: Throwable) {
                t.addSuppressed(cleanup)
            }
            throw t
        }
        return slot
    }

    /**
     * Detaches [slot] from the host and pools it. A throwing [BirchLazyListNode.onSlotDetached]
     * leaves the host's native attachment state unknown — the slot may still be attached — so
     * it must never re-enter the reuse pool. Dispose it instead, allowing the host to
     * release its peer, and rethrow the original error with any disposal failure suppressed.
     */
    private fun deactivateAndPoolSlot(slot: LazyItemSlot) {
        slot.active = false
        try {
            host.onSlotDetached(slot)
        } catch (t: Throwable) {
            try {
                disposeSlot(slot)
            } catch (cleanup: Throwable) {
                t.addSuppressed(cleanup)
            }
            throw t
        }
        poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
    }

    private fun poolOrDisposeDeactivated(slot: LazyItemSlot, alreadyDeactivated: Boolean) {
        slot.active = false
        val queue = recycledPools.getOrPut(slot.contentType) { ArrayDeque() }
        if (queue.size >= maxPoolSizePerType) {
            disposeSlot(slot)
            return
        }
        if (!alreadyDeactivated) {
            try {
                slot.composition.deactivate()
            } catch (t: Throwable) {
                // A composition that failed to deactivate is not safe to hand out again;
                // dispose it so the slot is not stranded between the maps and the pool.
                try {
                    disposeSlot(slot)
                } catch (cleanup: Throwable) {
                    t.addSuppressed(cleanup)
                }
                throw t
            }
        }
        queue.addLast(slot)
    }

    /**
     * Permanently disposes [slot]. Every peer cleanup stage (composition disposal,
     * native child clearing, host disposal hook) is attempted even when an earlier
     * stage throws (e.g. a `DisposableEffect` cleanup failing during
     * `composition.dispose()`), so no stage is skipped; the first failure is rethrown
     * with any later stage failures suppressed.
     */
    private fun disposeSlot(slot: LazyItemSlot) {
        var failure: Throwable? = null
        fun attempt(block: () -> Unit) {
            try {
                block()
            } catch (t: Throwable) {
                val first = failure
                if (first == null) failure = t else first.addSuppressed(t)
            }
        }
        attempt { slot.composition.dispose() }
        attempt { slot.root.clearChildren() }
        attempt { host.onSlotDisposed(slot) }
        disposedSlotsCount++
        failure?.let { throw it }
    }

    /**
     * A slot attached to [host] during an in-flight [bindWindow]. [attached] records a
     * completed host callback: a promoted prefetched slot returns to the prefetch pool on
     * rollback only when its attach completed and its best-effort rollback detach
     * succeeded. [acquired] marks slots this pass owns outright (fresh or taken from the
     * pool), which must be disposed on rollback instead of returned to a map. A record
     * with [attached] unset is one whose `onSlotAttached` threw — the host may hold a
     * partial attachment, so rollback disposes it instead of returning it to the prefetch
     * pool. Any slot whose rollback detach throws may still be natively attached and is
     * likewise disposed, never kept in the pool or prefetch.
     */
    private class PendingSlotBind(
        val key: Any,
        val slot: LazyItemSlot,
        val acquired: Boolean,
    ) {
        var attached: Boolean = false
    }
}
