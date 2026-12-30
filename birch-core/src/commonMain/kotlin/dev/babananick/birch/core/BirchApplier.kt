package dev.babananick.birch.core

import androidx.compose.runtime.AbstractApplier

/**
 * The single custom applier Birch ships. The Compose Runtime diffs the slot table and
 * calls the [AbstractApplier] mutations; this class translates them into [BirchNode]
 * tree operations, which in turn fire the per-platform peer-sync hooks.
 *
 * Renderers never see Compose internals; the runtime never sees platform types.
 *
 * Kept `open` deliberately: the structural unit test (`ApplierTest`) subclasses it to
 * reach the protected `current` cursor for direct tree building. Application code
 * should compose through [BirchComposition] instead of subclassing this.
 */
public open class BirchApplier(root: BirchRootNode) : AbstractApplier<BirchNode>(root) {

    internal var applyingChanges: Boolean = false
        private set

    private val birchRoot = root
    private val dirtyNodes = LinkedHashSet<BirchNode>()

    init {
        birchRoot.propagateAttachment(this, attached = true)
    }

    override fun onBeginChanges() {
        applyingChanges = true
    }

    override fun down(node: BirchNode) {
        if (applyingChanges && node.applier == null) {
            node.propagateAttachment(this, attached = false)
        }
        super.down(node)
    }

    override fun insertTopDown(index: Int, instance: BirchNode) {
        // Defer attachment until insertBottomUp so properties and children are
        // populated before native peer insertion hooks run.
    }

    override fun insertBottomUp(index: Int, instance: BirchNode) {
        dirtyNodes.remove(instance)
        current.insertChildAt(index, instance)
    }

    internal fun markDirty(node: BirchNode) {
        dirtyNodes.add(node)
    }

    override fun onEndChanges() {
        try {
            var rounds = 0
            while (dirtyNodes.isNotEmpty() && rounds++ < 8) {
                val batch = dirtyNodes.toList()
                dirtyNodes.clear()
                for (node in batch) {
                    if (node.isAttached && node.applier === this) {
                        node.onUpdated()
                        node.parent?.onChildUpdated(node)
                    }
                }
            }
            dirtyNodes.clear()
            birchRoot.onChangesApplied()
        } finally {
            applyingChanges = false
        }
    }

    override fun remove(index: Int, count: Int) {
        if (applyingChanges) {
            current.detachChildrenForComposition(index, count)
        } else {
            current.removeChildrenAt(index, count)
        }
    }

    override fun move(from: Int, to: Int, count: Int) {
        current.moveChildren(from, to, count)
    }

    override fun onClear() {
        if (applyingChanges) {
            birchRoot.detachChildrenForComposition(0, birchRoot.childCount)
        } else {
            birchRoot.clearChildrenAndDetached()
        }
    }
}
