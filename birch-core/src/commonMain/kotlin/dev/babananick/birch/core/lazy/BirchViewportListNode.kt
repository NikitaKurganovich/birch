package dev.babananick.birch.core.lazy

import dev.babananick.birch.core.ui.Arrangement

/**
 * Shared coordination for renderers that own an entire viewport (DOM, GTK, UIKit).
 * Native-pull renderers acquire individual slots directly from [BirchLazyListNode].
 */
public abstract class BirchViewportListNode : BirchLazyListNode() {
    public val viewport: LazyViewportWindow = LazyViewportWindow()
    private var attachedState: LazyListState? = null
    private var driver: LazyScrollDriver? = null

    protected fun configureViewport(mainSize: Float) {
        viewport.configure(
            itemCount = itemProvider.itemCount,
            gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f,
            overscan = overscan,
            estimatedItemSize = estimatedItemSize.value.takeIf { it > 0f } ?: 48f,
            orientation = orientation,
            viewportSize = mainSize,
            provider = itemProvider,
        )
    }

    /** Bind after configuring the viewport. Attaching may synchronously deliver a pending scroll. */
    protected fun ensureDriverBound() {
        val target = state
        if (attachedState === target) return
        detachDriver()
        if (target == null) return
        val next = viewport.createScrollDriver(::onScrollApplied)
        driver = next
        attachedState = target
        target.attachDriver(next)
    }

    protected abstract fun onScrollApplied(offset: Float)

    protected fun detachDriver() {
        driver?.let { attachedState?.detachDriver(it) }
        attachedState = null
        driver = null
    }

    final override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) detachDriver()
    }

    /** Synchronous backends get one corrective pass if measurements change the window. */
    protected inline fun bindMeasuredWindow(measure: (List<LazyItemSlot>) -> Unit): List<LazyItemSlot> {
        val range = viewport.computeActiveRange()
        bindWindow(range)
        var active = activeSlotsInOrder()
        measure(active)
        val corrected = viewport.computeActiveRange()
        if (corrected != range) {
            bindWindow(corrected)
            active = activeSlotsInOrder()
            measure(active)
        }
        viewport.updateTrackedKeys(active)
        return active
    }

    protected fun publishState() {
        val target = state ?: return
        val snapshot = viewport.computeLayoutInfo(itemProvider)
        target.updateLayoutInfo(
            firstVisibleItemIndex = snapshot.firstVisibleIndex,
            firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
            layoutInfo = snapshot.layoutInfo,
            canScrollBackward = snapshot.canScrollBackward,
            canScrollForward = snapshot.canScrollForward,
        )
    }
}
