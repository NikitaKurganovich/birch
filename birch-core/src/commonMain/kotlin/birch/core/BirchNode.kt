package birch.core

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import birch.core.ui.Modifier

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
public abstract class BirchNode {
    internal var parent: BirchNode? = null

    internal val _children: SnapshotStateList<BirchNode> = mutableStateListOf()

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

    internal fun insertChildAt(index: Int, child: BirchNode) {
        child.parent = this
        _children.add(index, child)
        child.insertions++
        child.onInserted()
        onChildInserted(index, child)
    }

    internal fun removeChildrenAt(index: Int, count: Int) {
        repeat(count) { _children.removeAt(index).also { it.removals++; it.onRemoved() } }
        onChildrenRemoved(index, count)
    }

    internal fun moveChildren(from: Int, to: Int, count: Int) {
        val moved = _children.subList(from, from + count).toList()
        for (i in count - 1 downTo 0) _children.removeAt(from + i)
        _children.addAll(to, moved)
        for (child in moved) child.childMoves++
        onChildrenMoved(from, to, count)
    }

    internal fun clearChildren() {
        for (child in _children.toList()) {
            child.removals++
            child.onRemoved()
        }
        _children.clear()
    }
}

/** Root of every Birch tree; created by [WidgetFactory.root]. */
public open class BirchRootNode : BirchContainerNode()

/** Base for nodes that hold children (Column, Row, Box, Button, ...). */
public abstract class BirchContainerNode : BirchNode()
