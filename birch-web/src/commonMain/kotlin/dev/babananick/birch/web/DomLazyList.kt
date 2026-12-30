package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.BirchViewportListNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Orientation
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.math.abs

internal class DomLazySlotNode(
    override val el: HTMLElement,
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(), DomWidgetNode {
    private var lastVertical: Boolean? = null
    private var lastOffset = Float.NaN
    private var lastAlignment: String? = null

    fun position(vertical: Boolean, offset: Float, alignment: String) {
        if (alignment != lastAlignment) {
            el.style.setProperty("align-items", alignment)
            lastAlignment = alignment
        }
        if (vertical != lastVertical) {
            el.style.setProperty("flex-direction", if (vertical) "column" else "row")
            el.style.setProperty(if (vertical) "width" else "height", "100%")
            el.style.removeProperty(if (vertical) "height" else "width")
        }
        if (vertical != lastVertical || offset != lastOffset) {
            val translation = if (vertical) "0px, ${offset}px" else "${offset}px, 0px"
            el.style.setProperty("transform", "translate3d($translation, 0px)")
            lastOffset = offset
            lastVertical = vertical
        }
    }

    override fun onSlotContentChanged() = onContentChanged()

    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        removeChildElements(el, index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        moveChildElements(el, from, to, count)
        super.onChildrenMoved(from, to, count)
    }
}

internal class DomLazyListNode(private val peer: DomPeer) : BirchViewportListNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private val canvas: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add("birch-lazy-canvas")
    }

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
            configureViewport(domViewportSize())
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
        return DomLazySlotNode(slotEl) {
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
        configureViewport(domViewportSize())
        ensureDriverBound()
        bindAndRender()
        scheduleMeasure(passes = 2)
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        rafMeasurePending = false
        detachListeners()
        detachDriver()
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

    override fun onScrollApplied(offset: Float) {
        applyDomScrollOffset(offset)
        bindAndRender()
        scheduleMeasure(passes = 2)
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
            (slot.root as DomLazySlotNode).position(isVertical, viewport.offsetOf(slot.index), alignCss)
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
        val resized = currentVpSize > 0f && abs(currentVpSize - viewport.viewportSize) >= 0.5f
        if (resized) configureViewport(currentVpSize)

        val vertical = orientation == Orientation.Vertical
        var active = activeSlotsInOrder()
        var scrollDelta = 0f
        var sizesChanged = false
        if (currentVpSize > 0f) {
            for (slot in active) {
                val rect = (slot.root as DomLazySlotNode).el.getBoundingClientRect()
                val measured = (if (vertical) rect.height else rect.width).toFloat()
                if (measured > 0f && !viewport.hasMeasurement(slot.index, measured)) {
                    scrollDelta += viewport.recordMeasurementAndAnchor(slot.index, measured)
                    sizesChanged = true
                }
            }
        }
        if (abs(scrollDelta) >= 0.5f) applyDomScrollOffset(viewport.scrollOffset)

        val next = viewport.computeActiveRange()
        val rangeChanged = if (next.isEmpty()) active.isNotEmpty()
        else active.firstOrNull()?.index != next.first || active.lastOrNull()?.index != next.last
        if (rangeChanged) {
            bindWindow(next)
            active = activeSlotsInOrder()
        }
        val needsLayout = resized || sizesChanged || rangeChanged
        if (needsLayout) {
            viewport.updateTrackedKeys(active)
            positionSlotsAndCanvas(active)
        }
        publishState()

        remainingMeasurePasses = (remainingMeasurePasses - 1).coerceAtLeast(0)
        if (needsLayout && remainingMeasurePasses > 0) scheduleMeasure(remainingMeasurePasses)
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
