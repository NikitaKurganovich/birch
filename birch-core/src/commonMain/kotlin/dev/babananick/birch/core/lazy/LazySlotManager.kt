package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.ReusableComposition
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.CleanupFailureCollector
import dev.babananick.birch.core.captureCleanup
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
    // Keys remain protected through composition, host callbacks, and rollback.
    private val protectedKeys = mutableSetOf<Any>()
    // A bind cannot nest. Keep its existing key view while callbacks may release or prefetch.
    private var bindingKeys: Set<Any> = emptySet()
    private var bindingOrAcquiring = false
    private var prefetching = false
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
        host.withSlotOperation {
            withBindingOrAcquisition {
                bindWindowInternal(range, provider, providerVersion, parentContext)
            }
        }
    }

    private fun bindWindowInternal(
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

        bindingKeys = targetKeys.keys
        try {
            // A scroll inside the same window needs no ownership changes. Keys and
            // types may be computed from mutable data, even on the same provider.
            if (prefetchedSlots.isEmpty() && sameActiveOrder(targetKeys)) {
                for ((key, index) in targetKeys) {
                    val slot = activeSlots.getValue(key)
                    updateSlotContent(slot, index, provider.contentType(index), provider, providerVersion)
                }
                return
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
                val failure: Throwable = t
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
                        failure.captureCleanup { disposeSlot(slot) }
                    }
                }
                throw failure
            }
        } finally {
            bindingKeys = emptySet()
        }
    }

    private fun sameActiveOrder(target: Map<Any, Int>): Boolean {
        if (activeSlots.size != target.size) return false
        val keys = activeSlots.keys.iterator()
        return target.keys.all { it == keys.next() }
    }

    /** Native-pull acquisition for [index] (used by Android / SwiftUI backends). */
    public fun acquireSlot(
        index: Int,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ): LazyItemSlot {
        return host.withSlotOperation {
            withBindingOrAcquisition {
                val key = provider.key(index)
                protectedKeys.add(key)
                try {
                    acquireSlotInternal(index, key, provider, providerVersion, parentContext)
                } finally {
                    protectedKeys.remove(key)
                }
            }
        }
    }

    // These operations can replace map entries still owned by the outer operation.
    private inline fun <T> withBindingOrAcquisition(block: () -> T): T {
        check(!bindingOrAcquiring && !prefetching) {
            "Cannot bind or acquire lazy slots during another bind, acquisition, or prefetch"
        }
        bindingOrAcquiring = true
        try {
            return block()
        } finally {
            bindingOrAcquiring = false
        }
    }

    private fun acquireSlotInternal(
        index: Int,
        key: Any,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ): LazyItemSlot {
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
                rollbackFailedAttach(key, prefetched, t)
            }
            return prefetched
        }

        val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
        activeSlots[key] = slot
        try {
            host.onSlotAttached(slot)
        } catch (t: Throwable) {
            rollbackFailedAttach(key, slot, t)
        }
        return slot
    }

    /**
     * The attach may have partially mutated the host, so the slot is unsafe to hand back
     * to a pool/map. Best-effort detach it, then dispose it instead of stranding or reusing
     * it; the original error is rethrown with cleanup failures suppressed.
     */
    private fun rollbackFailedAttach(key: Any, slot: LazyItemSlot, failure: Throwable): Nothing {
        activeSlots.remove(key)
        slot.active = false
        failure.captureCleanup { host.onSlotDetached(slot) }
        failure.captureCleanup { disposeSlot(slot) }
        throw failure
    }

    /** Releases an active or prefetched slot identified by [key] into the pool (or disposes it). */
    public fun releaseSlot(key: Any) {
        host.withSlotOperation {
            if (key in bindingKeys || key in protectedKeys) return@withSlotOperation
            val active = activeSlots.remove(key)
            if (active != null) {
                deactivateAndPoolSlot(active)
                return@withSlotOperation
            }
            val prefetched = prefetchedSlots.remove(key)
            if (prefetched != null) {
                poolOrDisposeDeactivated(prefetched, alreadyDeactivated = false)
            }
        }
    }

    /** Pre-composes items in [range] that are not yet active or prefetched. */
    public fun prefetchRange(
        range: IntRange,
        provider: LazyItemProvider,
        providerVersion: Int,
        parentContext: CompositionContext,
    ) {
        host.withSlotOperation {
            // An in-flight prefetch owns its pending changes to the prefetch map.
            if (prefetching) return@withSlotOperation
            prefetching = true
            try {
                prefetchRangeInternal(range, provider, providerVersion, parentContext)
            } finally {
                prefetching = false
            }
        }
    }

    private fun prefetchRangeInternal(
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

        val stale = prefetchedSlots.keys.filter { it !in wantedKeys && it !in bindingKeys && it !in protectedKeys }
        for (key in stale) {
            val slot = prefetchedSlots.remove(key) ?: continue
            poolOrDisposeDeactivated(slot, alreadyDeactivated = false)
        }

        for ((key, index) in wantedKeys) {
            if (key in activeSlots || key in bindingKeys || !protectedKeys.add(key)) continue
            try {
                val contentType = provider.contentType(index)
                val existing = prefetchedSlots[key]
                if (existing != null) {
                    updateSlotContent(existing, index, contentType, provider, providerVersion)
                } else {
                    val slot = acquireFromPoolOrCreate(index, key, contentType, provider, providerVersion, parentContext)
                    slot.active = false
                    prefetchedSlots[key] = slot
                }
            } finally {
                protectedKeys.remove(key)
            }
        }
    }

    /**
     * Deactivates all currently active and prefetched slots (e.g., when a nested list is
     * deactivated). A failing slot never strands the remaining outgoing slots: every slot
     * is still processed, and the first failure is rethrown with the others suppressed.
     */
    public fun deactivateAll() {
        val failures = CleanupFailureCollector()
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            failures.attempt { deactivateAndPoolSlot(slot) }
        }
        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            failures.attempt { poolOrDisposeDeactivated(slot, alreadyDeactivated = false) }
        }
        failures.throwIfAny()
    }

    /**
     * Permanently disposes all active, prefetched, and pooled slots. A failing slot never
     * strands the remaining ones: every slot is still disposed, and the first failure is
     * rethrown with the others suppressed.
     */
    public fun disposeAll() {
        val failures = CleanupFailureCollector()
        val activeList = activeSlots.values.toList()
        activeSlots.clear()
        for (slot in activeList) {
            slot.active = false
            failures.attempt { host.onSlotDetached(slot) }
            failures.attempt { disposeSlot(slot) }
        }

        val prefetchedList = prefetchedSlots.values.toList()
        prefetchedSlots.clear()
        for (slot in prefetchedList) {
            slot.active = false
            failures.attempt { disposeSlot(slot) }
        }

        val poolLists = recycledPools.values.toList()
        recycledPools.clear()
        for (queue in poolLists) {
            while (queue.isNotEmpty()) {
                val slot = queue.removeFirst()
                failures.attempt { disposeSlot(slot) }
            }
        }
        failures.throwIfAny()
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
            try {
                slot.composition.setContent(slotContent(provider, index))
            } catch (t: Throwable) {
                notifyCompositionFailure(t)
                throw t
            }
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
                notifyCompositionFailure(t)
                t.captureCleanup { disposeSlot(pooled) }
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
            notifyCompositionFailure(t)
            t.captureCleanup { disposeSlot(slot) }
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
            t.captureCleanup { disposeSlot(slot) }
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
                t.captureCleanup { disposeSlot(slot) }
                throw t
            }
        }
        if (host.compositionFailureCoordinator?.retiredFailure != null) {
            disposeSlot(slot)
        } else {
            queue.addLast(slot)
        }
    }

    private fun notifyCompositionFailure(failure: Throwable) {
        failure.captureCleanup { host.notifySubcompositionFailure(failure) }
    }

    /**
     * Permanently disposes [slot]. Every peer cleanup stage (composition disposal,
     * native child clearing, host disposal hook) is attempted even when an earlier
     * stage throws (e.g. a `DisposableEffect` cleanup failing during
     * `composition.dispose()`), so no stage is skipped; the first failure is rethrown
     * with any later stage failures suppressed.
     */
    private fun disposeSlot(slot: LazyItemSlot) {
        val failures = CleanupFailureCollector()
        failures.attempt { slot.composition.dispose() }
        failures.attempt { slot.root.clearChildrenAndDetached() }
        failures.attempt { host.onSlotDisposed(slot) }
        disposedSlotsCount++
        failures.throwIfAny()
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
