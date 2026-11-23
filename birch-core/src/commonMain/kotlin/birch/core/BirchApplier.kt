package birch.core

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

    override fun insertTopDown(index: Int, instance: BirchNode) {
        current.insertChildAt(index, instance)
    }

    override fun insertBottomUp(index: Int, instance: BirchNode) {
        // Native peers are synced top-down via insertChildAt; nothing to do bottom-up.
    }

    override fun remove(index: Int, count: Int) {
        current.removeChildrenAt(index, count)
    }

    override fun move(from: Int, to: Int, count: Int) {
        current.moveChildren(from, to, count)
    }

    override fun onClear() {
        root.clearChildren()
    }
}
