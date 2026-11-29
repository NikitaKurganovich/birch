package birch.core.lazy

import androidx.compose.runtime.CompositionContext
import birch.core.BirchNode
import birch.core.BirchStackNode
import birch.core.NodeProp
import birch.core.ui.Dp
import birch.core.ui.Orientation
import birch.core.ui.dp

/**
 * Node contract for lazy virtualized lists ([LazyColumn] and [LazyRow]).
 *
 * Unlike eager containers, [BirchLazyListNode] does not receive item nodes via
 * `BirchApplier` children; instead it manages per-item `ReusableComposition` slots
 * through [slotManager] over [itemProvider].
 */
public abstract class BirchLazyListNode : BirchStackNode() {
    private val orientationProp = NodeProp(this, Orientation.Vertical) { onUpdated() }
    private val overscanProp = NodeProp(this, 2) { onUpdated() }
    private val estimatedItemSizeProp = NodeProp(this, 48.dp) { onUpdated() }

    /** Main-axis layout direction ([Orientation.Vertical] or [Orientation.Horizontal]). */
    public open var orientation: Orientation
        get() = orientationProp.value
        set(value) { orientationProp.value = value }

    /** Number of extra off-screen items on each side of the viewport to keep composed. */
    public open var overscan: Int
        get() = overscanProp.value
        set(value) { overscanProp.value = value.coerceAtLeast(0) }

    /** Initial extent hint in dp used for unmeasured items before any items are measured. */
    public open var estimatedItemSize: Dp
        get() = estimatedItemSizeProp.value
        set(value) { estimatedItemSizeProp.value = value }

    /** Scroll state bound to this lazy list node. */
    public var state: LazyListState? = null
        internal set(value) {
            if (field !== value) {
                val previous = field
                field = value
                if (previous != null) onStateUnbound(previous)
                if (value != null) onStateBound(value)
            }
        }

    /** Current item provider snapshot produced by the parent composition. */
    public var itemProvider: LazyItemProvider = LazyItemProvider.Empty
        internal set

    /** Monotonically increasing parent composition revision for the current [itemProvider]. */
    public var providerVersion: Int = 0
        internal set

    internal var parentCompositionContext: CompositionContext? = null

    /** Slot manager handling subcomposition lifecycle and `contentType`-keyed pooling. */
    public val slotManager: LazySlotManager = LazySlotManager(this)

    /** Binds active slots to match [range] using [slotManager]. */
    public fun bindWindow(range: IntRange) {
        val ctx = parentCompositionContext ?: return
        slotManager.bindWindow(range, itemProvider, providerVersion, ctx)
    }

    /** Native-pull acquisition of a composed slot for item [index]. */
    public fun acquireSlot(index: Int): LazyItemSlot {
        val ctx = parentCompositionContext
            ?: error("BirchLazyListNode has no parent CompositionContext yet")
        return slotManager.acquireSlot(index, itemProvider, providerVersion, ctx)
    }

    /** Releases the slot for [key] into the reuse pool (or disposes it if full). */
    public fun releaseSlot(key: Any) {
        slotManager.releaseSlot(key)
    }

    /** Pre-composes items in [range] before they enter the viewport. */
    public fun prefetchRange(range: IntRange) {
        val ctx = parentCompositionContext ?: return
        slotManager.prefetchRange(range, itemProvider, providerVersion, ctx)
    }

    /** Returns an already active or prefetched slot for [key], or `null` if not yet composed. */
    public fun peekPreparedSlot(key: Any): LazyItemSlot? =
        slotManager.peekActiveOrPrefetched(key)

    /** Active slots in current visual index order. */
    public fun activeSlotsInOrder(): List<LazyItemSlot> =
        slotManager.activeSlotsInOrder()

    /** Hook for renderers to instantiate a custom [BirchLazySlotNode] peer root. */
    public open fun createSlotNode(): BirchLazySlotNode = BirchLazySlotNode()

    /** Hook fired when [slot] becomes active in the current window or native pull. */
    public open fun onSlotAttached(slot: LazyItemSlot) {}

    /** Hook fired when [slot] leaves the active window before deactivation/pooling. */
    public open fun onSlotDetached(slot: LazyItemSlot) {}

    /** Hook fired after [slot]'s composition has been permanently disposed. */
    public open fun onSlotDisposed(slot: LazyItemSlot) {}

    /** Hook fired when [state] is attached to this node. */
    protected open fun onStateBound(state: LazyListState) {}

    /** Hook fired when [previous] is replaced or removed from this node. */
    protected open fun onStateUnbound(previous: LazyListState) {}

    /**
     * Hook invoked via `SideEffect` after all node properties, [itemProvider],
     * [state], and [parentCompositionContext] have been committed.
     */
    public open fun onCommitted() {}

    override fun onDeactivate() {
        slotManager.deactivateAll()
        super.onDeactivate()
    }

    override fun onRelease() {
        val bound = state
        slotManager.disposeAll()
        if (bound != null) {
            onStateUnbound(bound)
        }
        parentCompositionContext = null
        itemProvider = LazyItemProvider.Empty
        super.onRelease()
    }

    override fun onRemoved() {
        val bound = state
        slotManager.disposeAll()
        if (bound != null) {
            onStateUnbound(bound)
        }
        parentCompositionContext = null
        itemProvider = LazyItemProvider.Empty
        super.onRemoved()
    }

    override fun visitStatsChildren(visit: (BirchNode) -> Unit) {
        super.visitStatsChildren(visit)
        for (slot in slotManager.activeSlotsInOrder()) {
            visit(slot.root)
        }
    }
}
