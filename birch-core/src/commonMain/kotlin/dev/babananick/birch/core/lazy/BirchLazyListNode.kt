package dev.babananick.birch.core.lazy

import androidx.compose.runtime.CompositionContext
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.core.LazyCompositionFailureCoordinator
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp

/**
 * Node contract for lazy virtualized lists ([LazyColumn] and [LazyRow]).
 *
 * Unlike eager containers, [BirchLazyListNode] does not receive item nodes via
 * `BirchApplier` children; instead it manages per-item `ReusableComposition` slots
 * through [slotManager] over [itemProvider].
 */
public open class BirchLazyListNode(peer: BirchPeer? = null) : BirchNode(BirchNodeKind.LazyList, peer) {
    /** Main-axis layout direction ([Orientation.Vertical] or [Orientation.Horizontal]). */
    public open var orientation: Orientation = Orientation.Vertical
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAZY)
            }
        }

    /** Number of extra off-screen items on each side of the viewport to keep composed. */
    public open var overscan: Int = 2
        set(value) {
            val clamped = value.coerceAtLeast(0)
            if (field != clamped) {
                field = clamped
                markPropertyDirty(BirchPropFlags.LAZY)
            }
        }

    /** Initial extent hint in dp used for unmeasured items before any items are measured. */
    public open var estimatedItemSize: Dp = 48.dp
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAZY)
            }
        }

    private var boundState: LazyListState? = null
    private var deactivated: Boolean = false

    /** Scroll state bound to this lazy list node. */
    public var state: LazyListState? = null
        internal set(value) {
            if (field !== value) {
                field = value
                if (!deactivated) {
                    syncBoundState(value)
                }
            }
        }

    /** Current item provider snapshot produced by the parent composition. */
    public var itemProvider: LazyItemProvider = LazyItemProvider.Empty
        internal set(value) {
            if (field !== value) {
                field = value
                providerVersion++
            }
        }

    /** Monotonically increasing parent composition revision for the current [itemProvider]. */
    public var providerVersion: Int = 0
        internal set

    internal var parentCompositionContext: CompositionContext? = null

    /**
     * Optional generation-scoped runtime coordinator notified as soon as a lazy item's
     * synchronous `setContent` / `setContentWithReuse` fails. The coordinator immediately
     * unpublishes the engine generation and defers mount/resource teardown until the
     * outermost lazy operation has unwound; it also brackets slot operations so any other
     * terminal runtime failure made reentrantly leaves the operation stale. Kept separate
     * from provider/attach failures so those never retire the owning runtime.
     */
    internal var compositionFailureCoordinator: LazyCompositionFailureCoordinator? = null

    /**
     * Brackets a slot operation with the coordinator captured at entry so begin/end always
     * balance even if node disposal clears [compositionFailureCoordinator] reentrantly.
     * A failed generation makes the in-flight operation stale: successful work must not
     * return a live-looking slot or report success, so the recorded failure is thrown.
     */
    internal inline fun <T> withSlotOperation(block: () -> T): T {
        val coordinator = compositionFailureCoordinator
        coordinator?.beginOperation()
        try {
            val result = block()
            val failure = coordinator?.retiredFailure
            if (failure != null) throw failure
            return result
        } finally {
            coordinator?.endOperation()
        }
    }

    internal fun notifySubcompositionFailure(failure: Throwable) {
        compositionFailureCoordinator?.onCompositionFailure(failure)
    }

    /** Slot manager handling subcomposition lifecycle and `contentType`-keyed pooling. */
    public val slotManager: LazySlotManager = LazySlotManager(this)

    private fun syncBoundState(target: LazyListState?) {
        val prev = boundState
        if (prev === target) return
        boundState = target
        if (prev != null) onStateUnbound(prev)
        if (target != null) onStateBound(target)
    }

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

    internal fun dispatchCommitted() {
        if (!deactivated) {
            syncBoundState(state)
        }
        onCommitted()
    }

    override fun onDeactivate() {
        deactivated = true
        slotManager.deactivateAll()
        syncBoundState(null)
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        super.onReuse()
    }

    private fun disposeLazyNode() {
        deactivated = true
        slotManager.disposeAll()
        val prev = boundState
        boundState = null
        state = null
        if (prev != null) {
            onStateUnbound(prev)
        }
        parentCompositionContext = null
        compositionFailureCoordinator = null
        itemProvider = LazyItemProvider.Empty
    }

    override fun onRelease() {
        disposeLazyNode()
        super.onRelease()
    }

    override fun onRemoved() {
        disposeLazyNode()
        super.onRemoved()
    }

    override fun visitStatsChildren(visit: (BirchNode) -> Unit) {
        super.visitStatsChildren(visit)
        for (slot in slotManager.activeSlotsInOrder()) {
            visit(slot.root)
        }
    }
}
