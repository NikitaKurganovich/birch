package birch.core

import androidx.compose.runtime.ComposeNodeLifecycleCallback
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import birch.core.style.StyleSpec
import birch.core.ui.AlignElement
import birch.core.ui.Alignment2D
import birch.core.ui.GrowElement
import birch.core.ui.Modifier
import birch.core.ui.elements

/**
 * Base class of the Birch node tree — the tree the [BirchApplier] mutates and every
 * renderer walks. Platform modules subclass the widget contracts (e.g. [BirchButtonNode])
 * and sync a native peer inside the hooks below.
 *
 * Children are stored in a [SnapshotStateList] so "mirror" renderers (Android's Compose
 * UI bridge, a future SwiftUI mirror) observe structural changes for free.
 *
 * DevTools counters (ROADMAP D1) are plain `Int` fields — always on, no heap
 * allocation per update, incremented on the composition/apply thread by the internal
 * mutators below. They count **property writes and structural edits**, not Compose
 * scoped recompositions (documented in the plan; honest naming). Read them through
 * `birch.core.devtools` (`BirchNodeStats`).
 */
public abstract class BirchNode : ComposeNodeLifecycleCallback {
    internal var parent: BirchNode? = null

    internal val _children: SnapshotStateList<BirchNode> = mutableStateListOf()

    // Every node carries structural + paint properties — renderers read them
    // without type dispatch. Widget nodes declare only their extras (text,
    // arrangement, ...). See [NodeProp] in `Nodes.kt` for the storage contract.
    private val modifierProp = NodeProp<Modifier>(this, Modifier) { onUpdated() }
    private val styleProp = NodeProp(this, StyleSpec()) { onUpdated() }

    /** Structural layout instructions; see [birch.core.ui.Modifier]. */
    public open var modifier: Modifier
        get() = modifierProp.value
        set(value) { modifierProp.value = value }

    /** Paint spec (background, border, radius, opacity, textStyle, ...). */
    public open var style: StyleSpec
        get() = styleProp.value
        set(value) { styleProp.value = value }

    /** Times a property write landed (equality-guarded snapshot write fired). */
    internal var propertyUpdates: Int = 0

    /** Times this node was inserted into a tree. */
    internal var insertions: Int = 0

    /** Times this node was removed from a tree. */
    internal var removals: Int = 0

    /** Times this node was moved within its parent. */
    internal var childMoves: Int = 0

    /** Read-only, snapshot-observed view of the current children, in tree order. */
    public val children: List<BirchNode> get() = _children

    public val childCount: Int get() = _children.size

    public fun childAt(index: Int): BirchNode = _children[index]

    /** Called once when this node enters the tree. */
    public open fun onInserted() {}

    /** Called once when this node leaves the tree. */
    public open fun onRemoved() {}

    /** Container hook: a child was inserted at [index]. Sync the native peer here. */
    public open fun onChildInserted(index: Int, child: BirchNode) {}

    /** Container hook: [count] children starting at [index] were removed. */
    public open fun onChildrenRemoved(index: Int, count: Int) {}

    /** Container hook: [count] children moved to start at [to] (post-removal index). */
    public open fun onChildrenMoved(from: Int, to: Int, count: Int) {}

    /** Hook fired after any declared property changes (props are defined as `var`s). */
    public open fun onUpdated() {}

    /** Compose reuse hook when a node is revived from a deactivated slot. */
    public override fun onReuse() {}

    /** Compose lifecycle hook when a node's slot is deactivated into a reuse pool. */
    public override fun onDeactivate() {}

    /** Compose lifecycle hook when a deactivated node is permanently released. */
    public override fun onRelease() {}

    /**
     * Traverses children that count toward live DevTools tree stats. Containers
     * owning external slot subtrees (e.g. `BirchLazyListNode`) override this.
     */
    internal open fun visitStatsChildren(visit: (BirchNode) -> Unit) {
        _children.forEach(visit)
    }

    /**
     * Hook fired after a child's property changed. Containers whose placement
     * depends on child properties (Box anchors/grow) must re-sync here: Compose
     * inserts a node into its parent BEFORE the node's update block runs, so
     * insertion-time hooks observe the child without its properties.
     */
    public open fun onChildUpdated(child: BirchNode) {}

    internal fun insertChildAt(index: Int, child: BirchNode) {
        child.parent = this
        _children.add(index, child)
        child.insertions++
        child.onInserted()
        onChildInserted(index, child)
    }

    internal fun removeChildrenAt(index: Int, count: Int) {
        if (count <= 0) return
        // Fire hooks first (on a copy — hooks may observe the tree), then remove
        // the whole range in one shot instead of count O(n) single removals.
        val removed = _children.subList(index, index + count).toList()
        for (child in removed) {
            child.parent = null
            child.notifySubtreeRemoved()
        }
        _children.subList(index, index + count).clear()
        onChildrenRemoved(index, count)
    }

    internal fun moveChildren(from: Int, to: Int, count: Int) {
        if (from == to || count <= 0) return
        // Compose's Applier.move(from, to, count) passes `to` as a pre-removal
        // index (matching AbstractApplier): convert to the post-removal destination.
        val dest = if (from > to) to else to - count
        val moved = _children.subList(from, from + count).toList()
        _children.subList(from, from + count).clear()
        _children.addAll(dest, moved)
        for (child in moved) child.childMoves++
        onChildrenMoved(from, dest, count)
    }

    internal fun clearChildren() {
        val count = _children.size
        if (count == 0) return
        val removed = _children.toList()
        for (child in removed) {
            child.parent = null
            child.notifySubtreeRemoved()
        }
        _children.clear()
        onChildrenRemoved(0, count)
    }

    private fun notifySubtreeRemoved() {
        val descendants = _children.toList()
        for (descendant in descendants) {
            descendant.parent = null
            descendant.notifySubtreeRemoved()
        }
        _children.clear()
        removals++
        onRemoved()
    }
}

/** Root of every Birch tree; created by [WidgetFactory.root]. */
public open class BirchRootNode : BirchContainerNode()

/** Base for nodes that hold children (Column, Row, Box, Button, ...). */
public abstract class BirchContainerNode : BirchNode()

/** Per-child overlay anchor ([birch.core.widgets.BoxScope.align]); null = use the Box's default. */
public fun BirchNode.alignOf(): Alignment2D? =
    modifier.elements().filterIsInstance<AlignElement>().firstOrNull()?.alignment

/** Main-axis grow weight from [birch.core.ui.GrowElement]; 0 = fixed-size child. */
public fun BirchNode.growWeight(): Float =
    modifier.elements().filterIsInstance<GrowElement>().firstOrNull()?.weight ?: 0f
