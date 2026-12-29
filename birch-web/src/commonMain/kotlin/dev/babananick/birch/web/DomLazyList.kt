package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyScrollDriver
import dev.babananick.birch.core.lazy.LazyViewportWindow
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Orientation
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event
import kotlin.math.abs

internal class DomLazySlotNode(
    override val el: HTMLElement,
    private val postApplyQueue: DomPostApplyQueue? = null,
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(), DomWidgetNode {
    override fun onSlotContentChanged() = onContentChanged()

    override fun onChangesApplied() {
        postApplyQueue?.flush(connectedRoot = isElementConnected(el))
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        val childWidget = child as DomWidgetNode
        val childEl = childWidget.el
        resetChildPlacement(childWidget)
        el.insertBefore(childEl, el.children.item(index) as? Node)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(el)) {
            notifyDomSubtreeAttached(child)
        }
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        repeat(count) {
            el.children.item(index)?.let { el.removeChild(it) }
        }
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        val moved = (from until from + count).mapNotNull { el.children.item(it) }
        for (i in count - 1 downTo 0) el.children.item(from + i)?.let { el.removeChild(it) }
        var insertAt = to
        for (node in moved) {
            el.insertBefore(node, el.children.item(insertAt) as? Node)
            insertAt++
        }
        super.onChildrenMoved(from, to, count)
    }
}

internal class DomLazyListNode(
    private val peer: DomPeer,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchLazyListNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private val canvas: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add("birch-lazy-canvas")
    }

    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    private var disposed = false
    private var deactivated = false
    private var listenersAttached = false
    private var applyingProgrammaticScroll = false
    private var rafMeasurePending = false
    private var remainingMeasurePasses = 0

    private val scrollListener: (Event) -> Unit = {
        if (!disposed && !deactivated && !applyingProgrammaticScroll) {
            val raw = if (orientation == Orientation.Vertical) el.scrollTop else el.scrollLeft
            viewport.setScrollOffset(raw.toFloat())
            bindAndRender()
            scheduleMeasure(passes = 2)
        }
    }

    private val resizeListener: (Event) -> Unit = {
        if (!disposed && !deactivated) {
            configureViewport()
            bindAndRender()
            scheduleMeasure(passes = 2)
        }
    }

    init {
        el.appendChild(canvas)
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        el.addEventListener("scroll", scrollListener)
        window.addEventListener("resize", resizeListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        el.removeEventListener("scroll", scrollListener)
        window.removeEventListener("resize", resizeListener)
    }

    override fun createSlotNode(): BirchLazySlotNode {
        val slotEl = (document.createElement("div") as HTMLElement).apply {
            classList.add("birch-lazy-item")
        }
        return DomLazySlotNode(slotEl, postApplyQueue) {
            if (!disposed) {
                scheduleMeasure(passes = 1)
            }
        }
    }

    override fun onSlotAttached(slot: LazyItemSlot) {
        val slotEl = (slot.root as DomLazySlotNode).el
        if (slotEl.parentNode !== canvas) {
            canvas.appendChild(slotEl)
        }
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        val slotEl = (slot.root as DomLazySlotNode).el
        if (slotEl.parentNode === canvas) {
            canvas.removeChild(slotEl)
        }
    }

    override fun onInserted() {
        syncContainerStyles()
    }

    override fun onUpdated() {
        syncContainerStyles()
    }

    override fun onCommitted() {
        if (disposed) return
        syncContainerStyles()
        configureViewport()
        ensureDriverBound()
        bindAndRender()
        scheduleMeasure(passes = 2)
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        rafMeasurePending = false
        detachListeners()
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
    }

    override fun onDeactivate() {
        deactivated = true
        rafMeasurePending = false
        detachListeners()
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        attachListeners()
        super.onReuse()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    private fun syncContainerStyles() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        if (orientation == Orientation.Vertical) {
            peer.set("overflow-y", "auto")
            peer.set("overflow-x", "hidden")
        } else {
            peer.set("overflow-x", "auto")
            peer.set("overflow-y", "hidden")
        }
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = viewport.createScrollDriver { appliedOffset ->
                applyDomScrollOffset(appliedOffset)
                bindAndRender()
                scheduleMeasure(passes = 2)
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    private fun configureViewport() {
        val gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
        val estimate = if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) {
            estimatedItemSize.value
        } else {
            48f
        }
        viewport.configure(
            itemCount = itemProvider.itemCount,
            gap = gap,
            overscan = overscan,
            estimatedItemSize = estimate,
            orientation = orientation,
            viewportSize = domViewportSize(),
            provider = itemProvider,
        )
    }

    private fun bindAndRender() {
        val range = viewport.computeActiveRange()
        bindWindow(range)
        val active = activeSlotsInOrder()
        viewport.updateTrackedKeys(active)
        positionSlotsAndCanvas(active)
        publishState()
    }

    private fun positionSlotsAndCanvas(active: List<LazyItemSlot>) {
        val isVertical = orientation == Orientation.Vertical
        val effAlign = effectiveAlignment
        val alignCss = when (effAlign) {
            Alignment.Fill -> "stretch"
            Alignment.Start -> "flex-start"
            Alignment.Center -> "center"
            Alignment.End -> "flex-end"
        }

        val total = viewport.totalContentSize()
        if (isVertical) {
            canvas.style.setProperty("width", "100%")
            canvas.style.setProperty("height", "${total}px")
        } else {
            canvas.style.setProperty("height", "100%")
            canvas.style.setProperty("width", "${total}px")
        }

        for (slot in active) {
            val slotEl = (slot.root as DomLazySlotNode).el
            val offset = viewport.offsetOf(slot.index)
            slotEl.style.setProperty("align-items", alignCss)
            if (isVertical) {
                slotEl.style.setProperty("flex-direction", "column")
                slotEl.style.setProperty("width", "100%")
                slotEl.style.removeProperty("height")
                slotEl.style.setProperty("transform", "translate3d(0px, ${offset}px, 0px)")
            } else {
                slotEl.style.setProperty("flex-direction", "row")
                slotEl.style.setProperty("height", "100%")
                slotEl.style.removeProperty("width")
                slotEl.style.setProperty("transform", "translate3d(${offset}px, 0px, 0px)")
            }
        }
    }

    private fun scheduleMeasure(passes: Int) {
        if (passes > remainingMeasurePasses) remainingMeasurePasses = passes
        if (rafMeasurePending || disposed || deactivated) return
        rafMeasurePending = true
        window.requestAnimationFrame {
            rafMeasurePending = false
            if (!disposed && !deactivated) {
                measureAndAnchorPass()
            }
        }
    }

    private fun measureAndAnchorPass() {
        val currentVpSize = domViewportSize()
        if (currentVpSize > 0f && abs(currentVpSize - viewport.viewportSize) >= 0.5f) {
            configureViewport()
        }

        val isVertical = orientation == Orientation.Vertical
        val canMeasureDom = currentVpSize > 0f
        var scrollDelta = 0f
        var anyMeasured = false

        if (canMeasureDom) {
            for (slot in activeSlotsInOrder()) {
                val slotEl = (slot.root as DomLazySlotNode).el
                val rect = slotEl.getBoundingClientRect()
                val measured = (if (isVertical) rect.height else rect.width).toFloat()
                if (measured > 0f) {
                    val delta = viewport.recordMeasurementAndAnchor(slot.index, measured)
                    if (delta != 0f) scrollDelta += delta
                    anyMeasured = true
                }
            }
        }

        if (abs(scrollDelta) >= 0.5f) {
            applyDomScrollOffset(viewport.scrollOffset)
        }

        val nextRange = viewport.computeActiveRange()
        val active = activeSlotsInOrder()
        val currentFirst = active.firstOrNull()?.index ?: -1
        val currentLast = active.lastOrNull()?.index ?: -1
        val rangeChanged = if (nextRange.isEmpty()) {
            active.isNotEmpty()
        } else {
            currentFirst != nextRange.first || currentLast != nextRange.last
        }

        if (rangeChanged) {
            bindWindow(nextRange)
        }
        val updatedActive = activeSlotsInOrder()
        viewport.updateTrackedKeys(updatedActive)
        positionSlotsAndCanvas(updatedActive)
        publishState()

        remainingMeasurePasses = (remainingMeasurePasses - 1).coerceAtLeast(0)
        if ((rangeChanged || anyMeasured) && remainingMeasurePasses > 0) {
            scheduleMeasure(remainingMeasurePasses)
        }
    }

    private fun applyDomScrollOffset(offset: Float) {
        applyingProgrammaticScroll = true
        try {
            if (orientation == Orientation.Vertical) {
                el.scrollTop = offset.toDouble()
            } else {
                el.scrollLeft = offset.toDouble()
            }
        } finally {
            applyingProgrammaticScroll = false
        }
    }

    private fun publishState() {
        val targetState = state ?: return
        val snapshot = viewport.computeLayoutInfo(itemProvider)
        targetState.updateLayoutInfo(
            firstVisibleItemIndex = snapshot.firstVisibleIndex,
            firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
            layoutInfo = snapshot.layoutInfo,
            canScrollBackward = snapshot.canScrollBackward,
            canScrollForward = snapshot.canScrollForward,
        )
    }

    private fun domViewportSize(): Float {
        val raw = (if (orientation == Orientation.Vertical) el.clientHeight else el.clientWidth).toFloat()
        if (raw <= 0f) return 0f
        // clientWidth/Height include padding. Read the applied edges so CSS safe-area
        // insets and host styles use the same geometry as the scroll container.
        val computed = getComputedPadding(el)
        val pad = if (orientation == Orientation.Vertical) {
            computed.top + computed.bottom
        } else {
            computed.left + computed.right
        }
        return (raw - pad).coerceAtLeast(0f)
    }
}
