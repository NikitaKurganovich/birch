package dev.babananick.birch.core

import androidx.compose.runtime.ComposeNodeLifecycleCallback
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.resolve

/**
 * Base class of the Birch node tree — the tree the [BirchApplier] mutates and every
 * renderer walks. Platform modules subclass the widget contracts (e.g. [BirchButtonNode])
 * and sync a native peer inside the hooks below.
 *
 * DevTools counters (ROADMAP D1) are plain `Int` fields — always on, no heap
 * allocation per update, incremented on the composition/apply thread by the internal
 * mutators below. They count **property writes and structural edits**, not Compose
 * scoped recompositions (documented in the plan; honest naming). Read them through
 * `dev.babananick.birch.core.devtools` (`BirchNodeStats`).
 */
public abstract class BirchNode : ComposeNodeLifecycleCallback {
    public var parent: BirchNode? = null
        internal set
    internal var applier: BirchApplier? = null
        private set
    internal var isAttached: Boolean = false
        private set
    private var detachedOwner: BirchRootNode? = null

    /** True once [onRemoved] has been delivered for the current departure from the tree. */
    private var removalDelivered: Boolean = false

    internal val _children: ArrayList<BirchNode> = ArrayList()

    // Every node carries structural + paint properties — renderers read them
    // without type dispatch. Widget nodes declare only their extras (text,
    // arrangement, ...).

    private var _resolvedModifier: ResolvedModifier = ResolvedModifier.Empty
    public val resolvedModifier: ResolvedModifier get() = _resolvedModifier

    /** Structural layout instructions; see [dev.babananick.birch.core.ui.Modifier]. */
    public open var modifier: Modifier = Modifier
        set(value) {
            if (field != value) {
                field = value
                _resolvedModifier = value.resolve()
                notifyPropertyChanged()
            }
        }

    /** Paint spec (background, border, radius, opacity, textStyle, ...). */
    public open var style: StyleSpec = StyleSpec()
        set(value) {
            if (field != value) {
                field = value
                notifyPropertyChanged()
            }
        }

    /** Times a property write landed (equality-guarded property write fired). */
    internal var propertyUpdates: Int = 0

    /** Times this node was inserted into a tree. */
    internal var insertions: Int = 0

    /** Times this node was removed from a tree. */
    internal var removals: Int = 0

    /** Times this node was moved within its parent. */
    internal var childMoves: Int = 0

    /** Read-only view of the current children, in tree order. */
    public val children: List<BirchNode> get() = _children

    public val childCount: Int get() = _children.size

    public fun childAt(index: Int): BirchNode = _children[index]

    /** Called once when this node enters the tree (bottom-up: properties and children are already populated). */
    public open fun onInserted() {}

    /** Called once when this node leaves the tree. */
    public open fun onRemoved() {}

    /** Container hook: a child was inserted at [index]. Sync the native peer here. */
    public open fun onChildInserted(index: Int, child: BirchNode) {}

    /** Container hook: [count] children starting at [index] were removed. */
    public open fun onChildrenRemoved(index: Int, count: Int) {}

    /** Container hook: [count] children moved to start at [to] (post-removal index). */
    public open fun onChildrenMoved(from: Int, to: Int, count: Int) {}

    /** Hook fired after any declared property changes (batched per apply pass when attached via [BirchApplier]). */
    public open fun onUpdated() {}

    /** Compose reuse hook when a node is revived from a deactivated slot. */
    public override fun onReuse() {}

    /** Compose lifecycle hook when a node's slot is deactivated into a reuse pool. */
    public override fun onDeactivate() {}


    /**
     * Traverses children that count toward live DevTools tree stats. Containers
     * owning external slot subtrees (e.g. `BirchLazyListNode`) override this.
     */
    internal open fun visitStatsChildren(visit: (BirchNode) -> Unit) {
        _children.forEach(visit)
    }

    /**
     * Hook fired after an already-attached child's property changed (batched in
     * [BirchApplier.onEndChanges]). Containers whose placement depends on child
     * properties (Box anchors/grow) can re-sync here.
     */
    public open fun onChildUpdated(child: BirchNode) {}

    protected fun notifyPropertyChanged() {
        propertyUpdates++
        val activeApplier = applier
        if (activeApplier != null && activeApplier.applyingChanges) {
            if (isAttached) {
                activeApplier.markDirty(this)
            }
            return
        }
        onUpdated()
        parent?.onChildUpdated(this)
    }

    // down() claims an entire existing subtree, including children of movable
    // content. A bottom-up insert can then skip descendants already owned by
    // this applier until the branch actually enters the attached tree.
    internal fun propagateAttachment(activeApplier: BirchApplier?, attached: Boolean) {
        if (activeApplier != null && applier === activeApplier && isAttached == attached && !removalDelivered) return
        if (activeApplier != null) {
            applier = activeApplier
        }
        isAttached = attached
        removalDelivered = false
        for (child in _children) {
            child.propagateAttachment(activeApplier, attached)
        }
    }

    internal fun insertChildAt(index: Int, child: BirchNode) {
        require(child !== this) { "Cannot insert node into itself" }
        require(child.parent == null) { "Node is already attached to a parent" }
        require(index in 0.._children.size) {
            "Insert index $index out of bounds for size ${_children.size}"
        }
        child.parent = this
        child.detachedOwner?.forgetDetached(child)
        child.detachedOwner = null
        child.propagateAttachment(applier, isAttached)
        _children.add(index, child)
        child.insertions++
        child.onInserted()
        onChildInserted(index, child)
    }

    internal fun removeChildrenAt(index: Int, count: Int) {
        removeChildrenAt(index, count, dispose = true)
    }

    /**
     * Detaches [count] children for a Compose applier removal. The container is notified
     * while child peers are still alive so renderers can unparent native widgets, but the
     * removed subtrees are not torn down: Compose may reinsert movable-content nodes in
     * `applyLateChanges`. Nodes that are truly deleted receive
     * [ComposeNodeLifecycleCallback.onRelease] afterwards.
     */
    internal fun detachChildrenForComposition(index: Int, count: Int) {
        removeChildrenAt(index, count, dispose = false)
    }

    private fun removeChildrenAt(index: Int, count: Int, dispose: Boolean) {
        require(count >= 0) { "Remove count must be >= 0, got $count" }
        if (count == 0) return
        require(index >= 0 && index + count <= _children.size) {
            "Remove range [$index, ${index + count}) out of bounds for size ${_children.size}"
        }
        // Detach from _children and null parent first, then notify this container while
        // children are not yet disposed (GTK unparenting requires live child peers, while
        // UIKitBoxNode inspects this.children), and finally dispose removed subtrees bottom-up.
        val removed = _children.subList(index, index + count).toList()
        _children.subList(index, index + count).clear()
        for (child in removed) {
            child.parent = null
            if (!dispose) {
                child.markDetachedFromComposition()
                val owner = applier?.root as? BirchRootNode
                child.detachedOwner = owner
                owner?.retainDetached(child)
            }
        }
        val failures = CleanupFailureCollector()
        failures.attempt { onChildrenRemoved(index, count) }
        if (dispose) {
            for (child in removed) {
                failures.attempt { child.notifySubtreeRemoved() }
            }
        }
        failures.throwIfAny()
    }

    private fun markDetachedFromComposition() {
        isAttached = false
        applier = null
        for (child in _children) {
            child.markDetachedFromComposition()
        }
    }

    internal fun moveChildren(from: Int, to: Int, count: Int) {
        require(count >= 0) { "Move count must be >= 0, got $count" }
        if (count == 0) return
        require(from >= 0 && from + count <= _children.size) {
            "Move source [$from, ${from + count}) out of bounds for size ${_children.size}"
        }
        require(to in 0.._children.size) {
            "Move destination $to out of bounds for size ${_children.size}"
        }
        require(to <= from || to >= from + count) {
            "Move destination $to overlaps source range [$from, ${from + count})"
        }
        if (to == from) return
        // Compose's Applier.move(from, to, count) passes `to` as a pre-removal
        // index (matching AbstractApplier): convert to the post-removal destination.
        val dest = if (from > to) to else to - count
        if (dest == from) return
        val moved = _children.subList(from, from + count).toList()
        _children.subList(from, from + count).clear()
        _children.addAll(dest, moved)
        for (child in moved) child.childMoves++
        onChildrenMoved(from, dest, count)
    }

    internal fun clearChildren() {
        removeChildrenAt(0, _children.size)
    }

    /**
     * Compose notifies nodes bottom-up when their slots leave the composition. A node
     * removed during an apply pass stays intact until this hook fires, so movable content
     * can be reinserted by the late-apply pass without losing children or peers.
     *
     * Compose dispatches [onRelease] once for every node of a permanently removed
     * subtree, after the apply pass has completed. A subtree root detached by
     * [BirchApplier] already has no parent by then; if a runtime path releases a node
     * while it is still attached, it is unparented through the normal container hook
     * ([onChildrenRemoved]) so native peers stay in sync instead of the backing list
     * being mutated silently.
     *
     * Subclasses that override this hook to dispose native peers must call
     * `super.onRelease()` so the subtree below is torn down exactly once.
     */
    public override fun onRelease() {
        // The applier root is owned by its host, not by a Compose slot. A composable
        // may remember a reference to it; forgetting that reference must not dispose it.
        if (this is BirchRootNode && parent == null && applier?.root === this) return
        val currentParent = parent
        detachedOwner?.forgetDetached(this)
        detachedOwner = null
        val failures = CleanupFailureCollector()
        if (currentParent != null) {
            val siblings = currentParent._children
            val index = if (siblings.lastOrNull() === this) {
                siblings.lastIndex
            } else {
                siblings.indexOfFirst { it === this }
            }
            parent = null
            if (index >= 0) {
                siblings.removeAt(index)
                // Bottom-up dispatch means the parent's peer is still alive here.
                failures.attempt { currentParent.onChildrenRemoved(index, 1) }
            }
        }
        failures.attempt { notifySubtreeRemoved() }
        failures.throwIfAny()
    }

    private fun notifySubtreeRemoved() {
        if (removalDelivered) return
        val failures = CleanupFailureCollector()
        while (_children.isNotEmpty()) {
            val descendant = _children.removeAt(_children.lastIndex)
            descendant.parent = null
            failures.attempt { descendant.notifySubtreeRemoved() }
        }
        isAttached = false
        applier = null
        removalDelivered = true
        removals++
        failures.attempt { onRemoved() }
        failures.throwIfAny()
    }
}

/**
 * Root of every Birch tree; created by [WidgetFactory.root].
 *
 * Host-owned applier roots are never emitted by `ReusableComposeNode`, so
 * [ComposeNodeLifecycleCallback.onDeactivate] and [ComposeNodeLifecycleCallback.onRelease]
 * must NOT tear down the root peer (for example if a composable ever stores a root
 * reference in the slot table). Host teardown uses [onRemoved] or explicit `dispose*()`.
 */
public open class BirchRootNode : BirchContainerNode() {
    private val detachedSubtrees = LinkedHashSet<BirchNode>()

    internal fun retainDetached(node: BirchNode) { detachedSubtrees += node }
    internal fun forgetDetached(node: BirchNode) { detachedSubtrees -= node }

    init {
        propagateAttachment(null, attached = true)
    }

    /** Hook fired at the end of an apply pass ([BirchApplier.onEndChanges]). */
    public open fun onChangesApplied() {}

    internal fun drainDetachedSubtrees() {
        val failures = CleanupFailureCollector()
        val snapshot = detachedSubtrees.toList()
        detachedSubtrees.clear()
        for (node in snapshot) failures.attempt { node.onRelease() }
        failures.throwIfAny()
    }

    internal fun clearChildrenAndDetached() {
        val failures = CleanupFailureCollector()
        failures.attempt { clearChildren() }
        failures.attempt { drainDetachedSubtrees() }
        failures.throwIfAny()
    }
}

/** Base for nodes that hold children (Column, Row, Box, Button, ...). */
public abstract class BirchContainerNode : BirchNode()

/** Per-child overlay anchor ([dev.babananick.birch.core.widgets.BoxScope.align]); null = use the Box's default. */
public fun BirchNode.alignOf(): Alignment2D? = resolvedModifier.alignment

/** Main-axis grow weight from [dev.babananick.birch.core.ui.GrowElement]; 0 = fixed-size child. */
public fun BirchNode.growWeight(): Float = resolvedModifier.growWeight
