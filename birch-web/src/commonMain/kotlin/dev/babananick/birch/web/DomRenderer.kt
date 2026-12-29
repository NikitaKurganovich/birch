package dev.babananick.birch.web

import dev.babananick.birch.core.BirchBottomSheetNode
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchDialogNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchPopupNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchStackNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.horizontalRank
import dev.babananick.birch.core.ui.verticalRank
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayDefaults
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.resolveVisualTransform
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import kotlin.math.roundToInt

/**
 * DOM renderer shared by js(IR) and wasmJs: kotlinx-browser exposes the same
 * `org.w3c.dom` surface on both targets, so the whole renderer is written once.
 */
internal class DomPeer(val el: HTMLElement) {

    /** Inline properties this peer last wrote; lets syncs clear what the current state no longer declares, and skip no-op writes. */
    private val applied = mutableMapOf<String, String>()
    private var hasDirectionalPadding = false
    private var lastStyle: StyleSpec? = null
    private var lastTextStyle: TextStyle? = null
    private var lastModifier: ResolvedModifier? = null
    private var lastPlacementFlow: Boolean? = null
    private var lastPlacementVertical: Boolean = false
    private var lastArrangement: Arrangement? = null
    private var lastAlignment: Alignment? = null
    private var lastCrossSpacing: Dp = Dp.Unspecified

    internal fun invalidateStyle() {
        lastStyle = null
        lastTextStyle = null
    }

    internal fun invalidateModifier() {
        lastModifier = null
    }

    internal fun set(prop: String, value: String) {
        if (applied[prop] == value) return
        applied[prop] = value
        el.style.setProperty(prop, value)
    }

    internal fun clear(prop: String) {
        if (applied.remove(prop) == null) return
        el.style.removeProperty(prop)
    }

    /** Clears the cache entry for a property removed externally (e.g. by [resetChildPlacement]). */
    internal fun clearApplied(prop: String) {
        applied.remove(prop)
        if (prop == "width" || prop == "height" || prop == "scale" || prop == "flex-grow" || prop == "flex-shrink") {
            lastModifier = null
        }
    }

    fun applyStyle(spec: StyleSpec, textStyleOverride: TextStyle? = null) {
        if (spec === lastStyle && textStyleOverride === lastTextStyle) return
        lastStyle = spec
        lastTextStyle = textStyleOverride
        when (val bg = spec.background) {
            is Paint.Glass -> {
                set("backdrop-filter", "blur(16px) saturate(1.4)")
                set("background", "rgba(255, 255, 255, 0.22)")
            }
            else -> {
                // A node that stopped being glass must lose the blur; one that
                // lost its background must lose the (previously inline) paint.
                clear("backdrop-filter")
                if (bg != null) set("background", cssPaint(bg)) else clear("background")
            }
        }
        spec.cornerRadius?.let { set("border-radius", "${it.value}px") } ?: clear("border-radius")
        val borderWidth = spec.borderWidth?.takeIf { it.value > 0f }
        if (borderWidth != null) {
            set("border", "${borderWidth.value}px solid ${cssColor(spec.borderColor ?: Color.Transparent)}")
        } else {
            clear("border")
        }
        spec.opacity?.let { set("opacity", it.toString()) } ?: clear("opacity")

        val specTextStyle = spec.textStyle
        val effectiveTextStyle = when {
            specTextStyle != null && textStyleOverride != null -> specTextStyle.merge(textStyleOverride)
            textStyleOverride != null -> textStyleOverride
            else -> specTextStyle
        }
        val fg = resolveTextColor(textStyleOverride, spec)
        if (fg != null) set("color", cssColor(fg)) else clear("color")

        if (effectiveTextStyle != null) {
            applyTextStyle(effectiveTextStyle)
        } else {
            clear("font-size"); clear("font-weight"); clear("font-family")
            clear("text-align"); clear("line-height")
        }
    }

    internal fun applyTextStyle(ts: TextStyle) {
        if (ts.fontSize.isSpecified) set("font-size", "${ts.fontSize.value}px") else clear("font-size")
        ts.fontWeight?.let { set("font-weight", cssFontWeight(it).toString()) } ?: clear("font-weight")
        cssFontFamilyForStyle(ts.fontSource, ts.fontFamily)?.let { set("font-family", it) }
            ?: clear("font-family")
        ts.textAlign?.let { set("text-align", it.name.lowercase()) } ?: clear("text-align")
        if (ts.lineHeight.isSpecified) set("line-height", "${ts.lineHeight.value}px") else clear("line-height")
    }

    fun applyModifier(resolved: ResolvedModifier) {
        if (resolved === lastModifier) return
        lastModifier = resolved
        restoreExplicitSize(resolved)

        val safe = resolved.safeArea
        if (resolved.width.isSpecified || resolved.height.isSpecified || resolved.hasAnyPadding || safe.isAny) {
            set("box-sizing", "border-box")
        }

        resolved.scale?.let { set("scale", "${it.scaleX} ${it.scaleY}") } ?: clear("scale")
        if (resolved.growWeight > 0f) {
            // Allow growing flex items to shrink below their content size.
            set("flex-grow", resolved.growWeight.toString())
            set("min-width", "0")
            set("min-height", "0")
            clear("flex-shrink")
        } else {
            clear("flex-grow")
            clear("min-width")
            clear("min-height")
            // Preserve the natural or explicit size of non-growing children.
            set("flex-shrink", "0")
        }

        if (resolved.hasPadding && !resolved.hasAbsolutePadding && !safe.isAny) {
            clearDirectionalPadding()
            clear("padding")
            set("padding-top", "${resolved.padding.top.value}px")
            set("padding-bottom", "${resolved.padding.bottom.value}px")
            set("padding-inline-start", "${resolved.padding.start.value}px")
            set("padding-inline-end", "${resolved.padding.end.value}px")
            return
        }
        clear("padding-top")
        clear("padding-bottom")
        clear("padding-inline-start")
        clear("padding-inline-end")
        if (!safe.isAny && !resolved.hasPadding) {
            clearDirectionalPadding()
            if (resolved.hasAbsolutePadding) {
                set(
                    "padding",
                    "${resolved.resolvedTop}px ${resolved.resolvedRight()}px " +
                        "${resolved.resolvedBottom}px ${resolved.resolvedLeft()}px",
                )
            } else {
                clear("padding")
            }
            return
        }

        // Resolve both directions once. The browser selects the pair when HTML dir changes.
        if (!hasDirectionalPadding) {
            el.setAttribute("data-birch-pad", "")
            hasDirectionalPadding = true
        }
        set("--_birch-ltr-left", sideCss("left", resolved.resolvedLeft(false), safe.start))
        set("--_birch-ltr-right", sideCss("right", resolved.resolvedRight(false), safe.end))
        set("--_birch-rtl-left", sideCss("left", resolved.resolvedLeft(true), safe.end))
        set("--_birch-rtl-right", sideCss("right", resolved.resolvedRight(true), safe.start))
        val top = sideCss("top", resolved.resolvedTop, safe.top)
        val bottom = sideCss("bottom", resolved.resolvedBottom, safe.bottom)
        set("padding", "$top var(--_birch-pad-right) $bottom var(--_birch-pad-left)")
    }

    private fun clearDirectionalPadding() {
        if (!hasDirectionalPadding) return
        el.removeAttribute("data-birch-pad")
        hasDirectionalPadding = false
        clear("--_birch-ltr-left")
        clear("--_birch-ltr-right")
        clear("--_birch-rtl-left")
        clear("--_birch-rtl-right")
    }

    // Absolute positions are relative to the padding box. Swapping horizontal
    // insets leaves its width unchanged, so ResizeObserver alone cannot update x.
    fun directionalLeftInset(resolved: ResolvedModifier): String? {
        val safe = resolved.safeArea
        if (resolved.padding.start == resolved.padding.end && safe.start == safe.end) return null
        val ltr = sideCss("left", resolved.resolvedLeft(false), safe.start)
        val rtl = sideCss("left", resolved.resolvedLeft(true), safe.end)
        return "$ltr + var(--_birch-parent-rtl, 0) * ($rtl - $ltr)"
    }

    private fun sideCss(side: String, pad: Float, safe: Boolean): String = when {
        safe && pad != 0f -> "calc(env(safe-area-inset-$side, 0px) + ${pad}px)"
        safe -> "env(safe-area-inset-$side, 0px)"
        else -> "${pad}px"
    }

    internal fun restoreExplicitSize(resolved: ResolvedModifier) {
        if (resolved.width.isSpecified) set("width", "${resolved.width.value}px") else clear("width")
        if (resolved.height.isSpecified) set("height", "${resolved.height.value}px") else clear("height")
    }

    internal fun applyStackPlacementCached(
        vertical: Boolean,
        arrangement: Arrangement,
        alignment: Alignment,
    ) {
        if (lastPlacementFlow == false && lastPlacementVertical == vertical &&
            lastArrangement == arrangement && lastAlignment == alignment
        ) return
        lastPlacementFlow = false
        lastPlacementVertical = vertical
        lastArrangement = arrangement
        lastAlignment = alignment
        applyStackPlacement(vertical, arrangement, alignment)
    }

    internal fun applyFlowPlacementCached(
        vertical: Boolean,
        arrangement: Arrangement,
        alignment: Alignment,
        crossAxisSpacing: Dp,
    ) {
        if (lastPlacementFlow == true && lastPlacementVertical == vertical &&
            lastArrangement == arrangement && lastAlignment == alignment &&
            lastCrossSpacing == crossAxisSpacing
        ) return
        lastPlacementFlow = true
        lastPlacementVertical = vertical
        lastArrangement = arrangement
        lastAlignment = alignment
        lastCrossSpacing = crossAxisSpacing
        applyFlowPlacement(vertical, arrangement, alignment, crossAxisSpacing)
    }
}

internal fun cssColor(c: Color): String =
    "rgba(${(c.red * 255).roundToInt()}, ${(c.green * 255).roundToInt()}, ${(c.blue * 255).roundToInt()}, ${c.alpha})"

internal fun cssPaint(paint: Paint): String = when (paint) {
    is Paint.Solid -> cssColor(paint.color)
    is Paint.Gradient -> when (paint.colors.size) {
        0 -> "transparent"
        1 -> cssColor(paint.colors[0])
        else -> "linear-gradient(${paint.angleDegrees}deg, " + paint.colors.joinToString(", ") { cssColor(it) } + ")"
    }
    is Paint.Glass -> "rgba(255, 255, 255, 0.22)"
}

internal fun cssFontWeight(weight: FontWeight): Int = when (weight) {
    FontWeight.Thin -> 100
    FontWeight.ExtraLight -> 200
    FontWeight.Light -> 300
    FontWeight.Normal -> 400
    FontWeight.Medium -> 500
    FontWeight.SemiBold -> 600
    FontWeight.Bold -> 700
    FontWeight.ExtraBold -> 800
    FontWeight.Black -> 900
}

internal fun cssFontFamily(family: FontFamily): String = when (family) {
    FontFamily.Default -> "system-ui, sans-serif"
    FontFamily.Serif -> "serif"
    FontFamily.Monospace -> "monospace"
}

/** Marker for nodes whose native peer is a DOM element; containers use it to sync children. */
internal interface DomWidgetNode {
    val el: HTMLElement
    val domPeer: DomPeer? get() = null
}

/** Marker for top-layer DOM overlay nodes that need post-attach presentation sync. */
internal interface DomOverlayNode : DomWidgetNode {
    fun syncPresentation()
}

private fun insertChildElement(parent: HTMLElement, index: Int, child: HTMLElement) {
    parent.insertBefore(child, parent.children.item(index) as? org.w3c.dom.Node)
}

private fun removeChildElements(parent: HTMLElement, index: Int, count: Int) {
    repeat(count) {
        parent.children.item(index)?.let { parent.removeChild(it) }
    }
}

private fun moveChildElements(parent: HTMLElement, from: Int, to: Int, count: Int) {
    val moved = (from until from + count).mapNotNull { parent.children.item(it) }
    for (i in count - 1 downTo 0) parent.children.item(from + i)?.let { parent.removeChild(it) }
    var insertAt = to
    for (node in moved) {
        parent.insertBefore(node, parent.children.item(insertAt) as? org.w3c.dom.Node)
        insertAt++
    }
}

internal fun childElements(el: HTMLElement): List<HTMLElement> =
    (0 until el.children.length).mapNotNull { el.children.item(it) as? HTMLElement }

/**
 * Flex placement for Row/Column, written on the container element: direction,
 * justified main-axis arrangement and cross-axis alignment. [Arrangement.spacedBy]
 * maps to the CSS `gap` property; the free-space modes map to `justify-content`.
 */
internal fun DomPeer.applyStackPlacement(
    vertical: Boolean,
    arrangement: Arrangement,
    alignment: Alignment,
) {
    // SpacedBy can carry a cross-axis alignment override; the container's own
    // alignment wins otherwise.
    val effectiveAlignment = arrangement.effectiveAlignment(alignment)
    set("display", "flex")
    set("flex-direction", if (vertical) "column" else "row")
    set(
        "justify-content",
        when (arrangement) {
            is Arrangement.SpacedBy -> "flex-start"
            is Arrangement.Start -> "flex-start"
            is Arrangement.End -> "flex-end"
            is Arrangement.Center -> "center"
            is Arrangement.SpaceBetween -> "space-between"
            is Arrangement.SpaceAround -> "space-around"
            is Arrangement.SpaceEvenly -> "space-evenly"
        },
    )
    set(
        "align-items",
        when (effectiveAlignment) {
            Alignment.Fill -> "stretch"
            Alignment.Start -> "flex-start"
            Alignment.Center -> "center"
            Alignment.End -> "flex-end"
        },
    )
    if (arrangement is Arrangement.SpacedBy) {
        set("gap", "${arrangement.space.value}px")
    } else {
        clear("gap")
    }
}

/**
 * Flow placement: [applyStackPlacement] + `flex-wrap`, with `gap` split into
 * `<crossGap> <mainGap>` (CSS `row-gap` `column-gap`); lines pack at start.
 */
internal fun DomPeer.applyFlowPlacement(
    vertical: Boolean,
    arrangement: Arrangement,
    alignment: Alignment,
    crossAxisSpacing: Dp,
) {
    applyStackPlacement(vertical = vertical, arrangement = arrangement, alignment = alignment)
    val mainGap = ((arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f).let { if (it.isFinite() && it > 0f) it else 0f }
    val lineGap = crossAxisSpacing.value.let { if (it.isFinite() && it > 0f) it else 0f }
    set("flex-wrap", "wrap")
    // Flow packs items at start; only spacing is taken from [arrangement].
    set("justify-content", "flex-start")
    set("align-content", "flex-start")
    // A wrapping flex container can't exceed available space on its wrapping axis.
    set("min-width", "0")
    set("min-height", "0")
    if (vertical) {
        set("max-height", "100%")
    } else {
        set("max-width", "100%")
    }
    // CSS gap: <row-gap> <column-gap>. FlowRow main=column, FlowColumn main=row.
    if (vertical) {
        set("gap", "${mainGap}px ${lineGap}px")
    } else {
        set("gap", "${lineGap}px ${mainGap}px")
    }
}

/**
 * Removes overlay placement a Box may have written on an element earlier, so a
 * child that moves into a Row/Column/Scroll participates in normal flex flow.
 * Box placement is a single-cell grid now (older builds used absolute insets).
 */
private val ResetPlacementProps = listOf("position", "left", "right", "top", "bottom", "transform", "translate", "grid-area", "justify-self", "align-self")

internal fun resetChildPlacement(child: DomWidgetNode) {
    val el = child.el
    el.classList.remove("birch-unplaced")
    for (prop in ResetPlacementProps) {
        el.style.removeProperty(prop)
        child.domPeer?.clearApplied(prop)
    }
    // A custom Layout relies on `position: relative` as the containing block for
    // its absolutely positioned children; always leave the containing block in
    // place so the peer cache stays coherent.
    if (child is DomLayoutNode) {
        child.domPeer.set("position", "relative")
    }
}

/**
 * Tracks pending post-apply DOM work (top-layer overlays, deferred foreign hosts,
 * custom layouts) so [DomRootNode.onChangesApplied] runs in O(pending) instead of
 * walking the entire DOM tree on every Compose apply pass.
 */
internal class DomPostApplyQueue {
    private val pendingOverlays = LinkedHashSet<DomOverlayNode>()
    private val pendingHosts = LinkedHashSet<DomHostNode>()
    private val pendingLayouts = LinkedHashSet<DomLayoutNode>()
    var liveSpecialNodes: Int = 0
        private set

    private val hasPending: Boolean
        get() = pendingOverlays.isNotEmpty() || pendingHosts.isNotEmpty() || pendingLayouts.isNotEmpty()

    fun registerSpecialNode() { liveSpecialNodes++ }
    fun unregisterSpecialNode() { if (liveSpecialNodes > 0) liveSpecialNodes-- }

    fun enqueueOverlay(node: DomOverlayNode) { pendingOverlays.add(node) }
    fun removeOverlay(node: DomOverlayNode) { pendingOverlays.remove(node) }
    fun enqueueHost(node: DomHostNode) { pendingHosts.add(node) }
    fun removeHost(node: DomHostNode) { pendingHosts.remove(node) }
    fun enqueueLayout(node: DomLayoutNode) { pendingLayouts.add(node) }
    fun removeLayout(node: DomLayoutNode) { pendingLayouts.remove(node) }

    fun flush(connectedRoot: Boolean) {
        if (!hasPending) return
        if (pendingOverlays.isNotEmpty()) {
            val overlays = pendingOverlays.toList()
            pendingOverlays.clear()
            for (overlay in overlays) {
                if (connectedRoot || isElementConnected(overlay.el)) {
                    overlay.syncPresentation()
                }
            }
        }
        if (pendingHosts.isNotEmpty()) {
            val hosts = pendingHosts.toList()
            pendingHosts.clear()
            for (host in hosts) {
                host.ensureMountedIfDeferred(allowDisconnected = !connectedRoot)
            }
        }
        if (pendingLayouts.isNotEmpty()) {
            val layouts = pendingLayouts.toList()
            pendingLayouts.clear()
            if (layouts.size > 1) {
                val ordered = layouts.sortedBy { nodeDepth(it) }
                for (layout in ordered) layout.flushRelayoutIfPending()
            } else {
                layouts[0].flushRelayoutIfPending()
            }
        }
    }

    private fun nodeDepth(node: BirchNode): Int {
        var depth = 0
        var cur = node.parent
        while (cur != null) {
            depth++
            cur = cur.parent
        }
        return depth
    }
}

/**
 * Shared child-DOM manipulation + O(1) lazy tracking of direct [DomLayoutNode]
 * children (avoiding O(M)/O(M^2) sibling scans in containers without custom layouts).
 */
private class DomChildrenController(
    private val owner: BirchNode,
    private val containerEl: HTMLElement,
    private val postApplyQueue: DomPostApplyQueue?,
    private val resetOnInsert: Boolean = true,
) {
    private var layoutChildren: MutableList<DomLayoutNode>? = null

    fun notifyLayoutSiblings(changedChild: BirchNode? = null) {
        val layouts = layoutChildren ?: return
        for (i in layouts.indices) {
            val layout = layouts[i]
            if (layout !== changedChild) layout.scheduleRelayout()
        }
    }

    fun onChildInserted(index: Int, child: BirchNode) {
        val widget = child as DomWidgetNode
        if (resetOnInsert) resetChildPlacement(widget)
        insertChildElement(containerEl, index, widget.el)
        if (child is DomLayoutNode) {
            val list = layoutChildren ?: ArrayList<DomLayoutNode>(2).also { layoutChildren = it }
            if (child !in list) list.add(child)
        }
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(containerEl)) {
            notifyDomSubtreeAttached(child)
        }
        notifyLayoutSiblings(changedChild = child)
    }

    fun onChildrenRemoved(index: Int, count: Int) {
        removeChildElements(containerEl, index, count)
        layoutChildren?.let { list ->
            list.retainAll { it.parent === owner }
            if (list.isEmpty()) layoutChildren = null
        }
        notifyLayoutSiblings()
    }

    fun onChildrenMoved(from: Int, to: Int, count: Int) {
        moveChildElements(containerEl, from, to, count)
        notifyLayoutSiblings()
    }
}

internal fun notifyDomSubtreeAttached(node: BirchNode) {
    when (node) {
        is DomOverlayNode -> node.syncPresentation()
        is DomHostNode -> node.ensureMountedIfDeferred(allowDisconnected = false)
        is DomLayoutNode -> node.scheduleRelayout()
    }
    if (node is BirchLazyListNode) {
        for (slot in node.activeSlotsInOrder()) {
            notifyDomSubtreeAttached(slot.root)
        }
    }
    for (child in node.children) {
        notifyDomSubtreeAttached(child)
    }
}

internal class DomRootNode(
    private val peer: DomPeer,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchRootNode(), DomWidgetNode {
    override val el: HTMLElement = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue, resetOnInsert = false)

    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChangesApplied() { postApplyQueue?.flush(connectedRoot = isElementConnected(el)) }
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}

internal class DomColumnNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchColumnNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue)

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacementCached(vertical = true, arrangement, alignment)
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}

internal class DomRowNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchRowNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue)

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacementCached(vertical = false, arrangement, alignment)
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}

/**
 * Flow row: flex-wrap lets children wrap onto new lines; CSS `gap` takes
 * `<lineGap> <itemGap>`, `align-content` packs lines at start.
 */
internal class DomFlowRowNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchFlowRowNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue)

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyFlowPlacementCached(vertical = false, arrangement, alignment, crossAxisSpacing)
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}


/**
 * Custom-layout container (`dev.babananick.birch.core.widgets.Layout`). DOM children are
 * measured intrinsic (natural flow), the [dev.babananick.birch.core.layout.LayoutPolicy] runs,
 * children are absolutely positioned per its placements inside this element's
 * content box, and own size comes from the policy (clamped by explicit size
 * modifiers; padding adds outside). Scrollable custom layouts are handled by a
 * wrapping scroll node.
 */
internal class DomLayoutNode(
    private val peer: DomPeer,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchLayoutNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private var disposed = false
    private var deactivated = false
    private var relayoutPending = false
    private var microtaskScheduled = false
    private var disconnectResizeSelf: (() -> Unit)? = null
    private var disconnectResizeParent: (() -> Unit)? = null
    private var observedParentEl: HTMLElement? = null
    private val siblingDisconnects = mutableMapOf<HTMLElement, () -> Unit>()

    init {
        postApplyQueue?.registerSpecialNode()
    }

    private fun siblingElements(parentNode: BirchNode): List<HTMLElement> =
        parentNode.children.mapNotNull { sibling ->
            if (sibling === this || sibling is DomOverlayNode) return@mapNotNull null
            (sibling as? DomWidgetNode)?.el
        }

    private fun attachResizeObservers() {
        if (disposed || deactivated) return
        if (disconnectResizeSelf == null) {
            disconnectResizeSelf = observeElementResize(el) { scheduleRelayout() }
        }
        val parentEl = (parent as? DomWidgetNode)?.el
        if (parentEl != null && parentEl !== observedParentEl) {
            disconnectResizeParent?.invoke()
            observedParentEl = parentEl
            disconnectResizeParent = observeElementResize(parentEl) { scheduleRelayout() }
        }
        // In a bounded single-line stack, main-axis bounds depend on adjacent
        // siblings' base extents; watch them even when the parent box stays the same.
        val parentNode = parent
        val siblings = if (parentNode != null && siblingsAffectBounds(parentNode)) {
            siblingElements(parentNode)
        } else {
            emptyList()
        }
        val stale = siblingDisconnects.keys.filter { it !in siblings }
        for (siblingEl in stale) siblingDisconnects.remove(siblingEl)?.invoke()
        for (siblingEl in siblings) {
            if (siblingEl !in siblingDisconnects) {
                siblingDisconnects[siblingEl] = observeElementResize(siblingEl) { scheduleRelayout() }
            }
        }
    }

    private fun detachResizeObservers() {
        disconnectResizeSelf?.invoke()
        disconnectResizeSelf = null
        disconnectResizeParent?.invoke()
        disconnectResizeParent = null
        observedParentEl = null
        for (disconnect in siblingDisconnects.values) disconnect()
        siblingDisconnects.clear()
    }

    internal fun scheduleRelayout() {
        if (disposed || deactivated) return
        relayoutPending = true
        postApplyQueue?.enqueueLayout(this)
        if (postApplyQueue != null && isApplyingChanges) return
        if (microtaskScheduled) return
        microtaskScheduled = true
        scheduleMicrotask {
            microtaskScheduled = false
            flushRelayoutIfPending()
        }
    }

    internal fun flushRelayoutIfPending() {
        if (disposed || deactivated || !relayoutPending) return
        relayoutPending = false
        postApplyQueue?.removeLayout(this)
        relayout()
    }

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.set("position", "relative")
        attachResizeObservers()
        scheduleRelayout()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(el)) {
            notifyDomSubtreeAttached(child)
        }
        scheduleRelayout()
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        removeChildElements(el, index, count)
        scheduleRelayout()
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        moveChildElements(el, from, to, count)
        scheduleRelayout()
    }

    override fun onChildUpdated(child: BirchNode) = scheduleRelayout()

    override fun onDeactivate() {
        deactivated = true
        relayoutPending = false
        postApplyQueue?.removeLayout(this)
        detachResizeObservers()
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        attachResizeObservers()
        scheduleRelayout()
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        relayoutPending = false
        postApplyQueue?.removeLayout(this)
        postApplyQueue?.unregisterSpecialNode()
        detachResizeObservers()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }

    private fun relayout() {
        if (disposed || deactivated) return
        attachResizeObservers()

        val children = mutableListOf<BirchNode>()
        for (c in _childrenView()) {
            if (c !is DomOverlayNode) children += c
        }

        // Clear previously computed auto size so intrinsic/browser allocation is
        // not biased by an old policy result. Explicit modifiers stay preferred
        // until parent bounds are resolved below.
        val resolved = resolvedModifier
        val explicitW = resolved.width.value.takeIf { resolved.hasExplicitWidth }
        val explicitH = resolved.height.value.takeIf { resolved.hasExplicitHeight }
        if (explicitW == null) peer.clear("width")
        if (explicitH == null) peer.clear("height")

        // 1. restore natural flow & explicit modifier size to measure intrinsic
        // sizes via offsetWidth/Height (only the 3 placement properties this layout writes).
        for (child in children) {
            val widget = child as DomWidgetNode
            val ce = widget.el
            ce.classList.remove("birch-unplaced")
            val childPeer = widget.domPeer
            if (child is DomLayoutNode) {
                if (childPeer != null) childPeer.set("position", "relative") else ce.style.position = "relative"
            } else {
                ce.style.removeProperty("position")
                childPeer?.clearApplied("position")
            }
            ce.style.removeProperty("left")
            ce.style.removeProperty("top")
            childPeer?.clearApplied("left")
            childPeer?.clearApplied("top")
            childPeer?.restoreExplicitSize(child.resolvedModifier)
                ?: applyChildExplicitSizeFallback(child, ce)
        }

        val pad = getComputedPadding(el)
        val padH = pad.left + pad.right
        val padV = pad.top + pad.bottom

        // 2. resolve bounds before reading child intrinsics, hoisting parentPad once
        // across both axes.
        val parentNode = parent
        val parentEl = (parentNode as? DomWidgetNode)?.el
        var cachedParentPad: ComputedPadding? = null
        fun parentPad(): ComputedPadding =
            cachedParentPad ?: getComputedPadding(parentEl!!).also { cachedParentPad = it }
        val horizontal = resolveAxis(
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = false,
            scrollContentMainAxis = false,
            preferredOuter = explicitW,
            pad = padH,
            parentPadProvider = ::parentPad,
        )
        val vertical = resolveAxis(
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = true,
            scrollContentMainAxis = parentNode is BirchScrollNode,
            preferredOuter = explicitH,
            pad = padV,
            parentPadProvider = ::parentPad,
        )
        horizontal.fixedOuter?.let { peer.set("width", "${it}px"); peer.invalidateModifier() }
        vertical.fixedOuter?.let { peer.set("height", "${it}px"); peer.invalidateModifier() }

        // 3. intrinsic measure (offsetWidth/offsetHeight exclude CSS scale transforms)
        val intrinsic = children.map { child ->
            val ce = (child as DomWidgetNode).el
            dev.babananick.birch.core.layout.LayoutSize(ce.offsetWidth.toFloat(), ce.offsetHeight.toFloat())
        }

        val placements = mutableListOf<DomPlacement>()
        val measurables = children.mapIndexed { i, child ->
            val intrinsicSize = intrinsic[i]
            val ce = (child as DomWidgetNode).el
            dev.babananick.birch.core.layout.BirchMeasurable(
                node = child,
                intrinsicSize = intrinsicSize,
                measureBlock = { constraints ->
                    var measuredW = constraints.constrainWidth(intrinsicSize.width)
                    var measuredH = intrinsicSize.height
                    if (constraints.hasBoundedWidth && constraints.maxWidth < intrinsicSize.width &&
                        child !is BirchLayoutNode
                    ) {
                        // Allow wrapped content (e.g. text) to report its wrapped height under bounded width.
                        val childPeer = (child as DomWidgetNode).domPeer
                        if (childPeer != null) {
                            childPeer.set("width", "${measuredW}px")
                        } else {
                            ce.style.width = "${measuredW}px"
                        }
                        measuredH = ce.offsetHeight.toFloat()
                        if (childPeer != null) {
                            childPeer.restoreExplicitSize(child.resolvedModifier)
                        } else {
                            ce.style.removeProperty("width")
                            applyChildExplicitSizeFallback(child, ce)
                        }
                    }
                    val w = measuredW
                    val h = constraints.constrainHeight(measuredH)
                    dev.babananick.birch.core.layout.BirchPlaceable(
                        width = w,
                        height = h,
                        placeBlock = { px, py, pw, ph ->
                            placements += DomPlacement(child, px, py, pw, ph)
                        },
                    )
                },
            )
        }

        val constraints = dev.babananick.birch.core.layout.LayoutConstraints(
            maxWidth = horizontal.maxContent,
            maxHeight = vertical.maxContent,
        )
        val result = layoutPolicy.measure(measurables, constraints)
        // Placement scope reports the policy's own result; the renderer clamps
        // the layout box to the resolved bounds via constraints above.
        val scope = dev.babananick.birch.core.layout.BirchPlacementScope()
        scope.width = result.width
        scope.height = result.height
        result.placement.invoke(scope)

        val resultWidth = finiteConstraintSize(constraints.constrainWidth(result.width))
        val resultHeight = finiteConstraintSize(constraints.constrainHeight(result.height))

        // 4. own size: effective explicit preferred size, else policy result + padding.
        // Publish the clamped policy size as the flex base; the browser still applies
        // flex-grow/shrink on top of it for growing children.
        val widthOuter = horizontal.fixedOuter ?: (resultWidth + padH)
        val heightOuter = vertical.fixedOuter ?: (resultHeight + padV)
        peer.set("width", "${widthOuter}px")
        peer.set("height", "${heightOuter}px")
        peer.invalidateModifier()

        // 5. absolutely place placed children; hide unplaced children without touching DomPeer.applied["display"]
        val leftInset = peer.directionalLeftInset(resolved)
        val placedSet = HashSet<BirchNode>(placements.size)
        for (placement in placements) {
            placedSet.add(placement.child)
            val ce = (placement.child as DomWidgetNode).el
            ce.classList.remove("birch-unplaced")
            val cpPre = (placement.child as DomWidgetNode).domPeer
            if (cpPre != null) cpPre.set("position", "absolute") else ce.style.position = "absolute"
            ce.style.left = if (leftInset == null) "${pad.left + placement.x}px"
                else "calc(${placement.x}px + $leftInset)"
            ce.style.top = "${pad.top + placement.y}px"
            val cp = cpPre
            if (cp != null) {
                cp.set("width", "${placement.width}px")
                cp.set("height", "${placement.height}px")
                cp.invalidateModifier()
            } else {
                ce.style.width = "${placement.width}px"
                ce.style.height = "${placement.height}px"
            }
        }
        for (child in children) {
            if (child !in placedSet) {
                (child as DomWidgetNode).el.classList.add("birch-unplaced")
            }
        }
    }

    private fun _childrenView(): List<BirchNode> = children

    private fun finiteConstraintSize(value: Float): Float =
        if (value.isFinite() && value > 0f) value else 0f

    private data class AxisResolution(
        val maxContent: Float,
        /** Effective explicit outer size (already capped by parent) for final CSS. */
        val fixedOuter: Float?,
    )

    private fun resolveAxis(
        parentNode: BirchNode?,
        parentEl: HTMLElement?,
        vertical: Boolean,
        scrollContentMainAxis: Boolean,
        preferredOuter: Float?,
        pad: Float,
        parentPadProvider: () -> ComputedPadding,
    ): AxisResolution {
        if (scrollContentMainAxis) {
            // A vertical scroll's content main axis is not bounded by the viewport.
            return if (preferredOuter != null) {
                AxisResolution((preferredOuter - pad).coerceAtLeast(0f), preferredOuter)
            } else {
                AxisResolution(Float.POSITIVE_INFINITY, null)
            }
        }
        val available = axisAvailableOuter(parentNode, parentEl, vertical, parentPadProvider)
        if (preferredOuter != null) {
            val effective = available?.let { minOf(preferredOuter, it) } ?: preferredOuter
            return AxisResolution((effective - pad).coerceAtLeast(0f), effective)
        }
        val maxContent = available?.let { (it - pad).coerceAtLeast(0f) } ?: Float.POSITIVE_INFINITY
        return AxisResolution(maxContent, null)
    }

    /**
     * Outer extent available to this layout on [vertical], or null when the
     * parent does not bound that axis. In a single-line stack, main-axis children
     * (growing or not) subtract sibling base extents and gaps; Flow uses the
     * whole-parent cap and growing children still get the browser flex allocation.
     */
    private fun axisAvailableOuter(
        parentNode: BirchNode?,
        parentEl: HTMLElement?,
        vertical: Boolean,
        parentPadProvider: () -> ComputedPadding,
    ): Float? {
        if (parentNode == null || parentEl == null) return null
        if (parentNode is BirchScrollNode && vertical) return null
        if (!isAxisBounded(parentNode, vertical)) return null

        val parentPad = parentPadProvider()
        val contentExtent = (if (vertical) {
            parentEl.clientHeight.toFloat() - parentPad.top - parentPad.bottom
        } else {
            parentEl.clientWidth.toFloat() - parentPad.left - parentPad.right
        }).coerceAtLeast(0f)

        if (parentNode is BirchBoxNode) return contentExtent
        val mainVertical = stackMainVertical(parentNode) ?: return null
        if (vertical != mainVertical) return contentExtent
        if (parentNode is BirchFlowRowNode || parentNode is BirchFlowColumnNode) return contentExtent

        val siblings = inFlowSiblings(parentNode)
        val siblingExtent = measureSiblingBaseExtent(siblings, vertical)
        val gap = ((parentNode as? BirchStackNode)?.arrangement as? Arrangement.SpacedBy)
            ?.space?.value?.takeIf { it.isFinite() && it > 0f } ?: 0f
        return (contentExtent - siblingExtent - gap * siblings.size).coerceAtLeast(0f)
    }

    /** Whether sibling base extents can change this layout's bounded main-axis extent. */
    private fun siblingsAffectBounds(parentNode: BirchNode): Boolean {
        if (parentNode is BirchFlowRowNode || parentNode is BirchFlowColumnNode) return false
        if (parentNode is BirchScrollNode) return false
        if (parentNode !is DomRootNode && parentNode !is BirchColumnNode && parentNode !is BirchRowNode) {
            return false
        }
        val mainVertical = stackMainVertical(parentNode) ?: return false
        return isAxisBounded(parentNode, mainVertical)
    }

    private fun inFlowSiblings(parentNode: BirchNode): List<HTMLElement> {
        val result = ArrayList<HTMLElement>()
        for (sibling in parentNode.children) {
            if (sibling === this || sibling is DomOverlayNode) continue
            val siblingEl = (sibling as? DomWidgetNode)?.el ?: continue
            val cs = kotlinx.browser.window.getComputedStyle(siblingEl)
            if (cs.display == "none") continue
            if (cs.position == "absolute" || cs.position == "fixed") continue
            result += siblingEl
        }
        return result
    }

    /** Sum sibling base extents, temporarily neutralizing flex-grow/shrink only when needed. */
    private fun measureSiblingBaseExtent(siblings: List<HTMLElement>, vertical: Boolean): Float {
        if (siblings.isEmpty()) return 0f
        var needsFlexOverride = false
        for (el in siblings) {
            val st = el.style
            val g = st.getPropertyValue("flex-grow")
            val s = st.getPropertyValue("flex-shrink")
            if ((g.isNotEmpty() && g != "0") || s != "0") {
                needsFlexOverride = true
                break
            }
        }
        if (!needsFlexOverride) {
            var total = 0f
            for (el in siblings) {
                val extent = if (vertical) el.offsetHeight.toFloat() else el.offsetWidth.toFloat()
                if (extent.isFinite() && extent > 0f) total += extent
            }
            return total
        }
        data class Saved(val el: HTMLElement, val grow: String, val growPrio: String, val shrink: String, val shrinkPrio: String)
        val saved = siblings.map { el ->
            val st = el.style
            Saved(
                el, st.getPropertyValue("flex-grow"), st.getPropertyPriority("flex-grow"),
                st.getPropertyValue("flex-shrink"), st.getPropertyPriority("flex-shrink"),
            )
        }
        try {
            for (s in saved) {
                s.el.style.setProperty("flex-grow", "0")
                s.el.style.setProperty("flex-shrink", "0")
            }
            var total = 0f
            for (el in siblings) {
                val extent = if (vertical) el.offsetHeight.toFloat() else el.offsetWidth.toFloat()
                if (extent.isFinite() && extent > 0f) total += extent
            }
            return total
        } finally {
            for (s in saved) {
                restoreInlineProperty(s.el, "flex-grow", s.grow, s.growPrio)
                restoreInlineProperty(s.el, "flex-shrink", s.shrink, s.shrinkPrio)
            }
        }
    }

    private fun restoreInlineProperty(el: HTMLElement, name: String, value: String, priority: String) {
        if (value.isEmpty()) el.style.removeProperty(name) else el.style.setProperty(name, value, priority)
    }

    /** Main-axis direction for stack-like containers; null for Box/leaf/unknown. */
    private fun stackMainVertical(node: BirchNode): Boolean? = when (node) {
        is DomRootNode -> true
        is BirchFlowRowNode -> false
        is BirchFlowColumnNode -> true
        is BirchColumnNode -> true
        is BirchRowNode -> false
        is BirchScrollNode -> true
        else -> null
    }

    /**
     * Whether [node]'s own extent on [vertical] is bounded by layout (explicit
     * preferred size, grow on a bounded stack main axis, or cross-axis stretch
     * from a Fill-aligned stack/root). Content-driven auto stack axes stay
     * unbounded; embedded/fill roots need an explicit ancestor height.
     */
    private fun isAxisBounded(node: BirchNode, vertical: Boolean): Boolean {
        val el = (node as? DomWidgetNode)?.el ?: return false
        if (node is DomRootNode) return rootAxisIsDefinite(el, vertical)
        val resolved = node.resolvedModifier
        val explicit = if (vertical) resolved.hasExplicitHeight else resolved.hasExplicitWidth
        if (explicit) return true
        val parent = node.parent ?: return false
        if (parent !is DomWidgetNode) return false
        if (parent is BirchBoxNode) return isAxisBounded(parent, vertical)
        val parentMainVertical = stackMainVertical(parent) ?: return false
        if (vertical == parentMainVertical) {
            return resolved.growWeight > 0f && isAxisBounded(parent, vertical)
        }
        if (parent is BirchFlowRowNode || parent is BirchFlowColumnNode) return false
        val stretchedByParent = when (parent) {
            is DomRootNode -> true
            is BirchStackNode -> parent.effectiveAlignment == Alignment.Fill
            else -> false
        }
        return stretchedByParent && isAxisBounded(parent, vertical)
    }

    private fun rootAxisIsDefinite(el: HTMLElement, vertical: Boolean): Boolean {
        if (!vertical) return true
        val inlineHeight = el.style.getPropertyValue("height").trim()
        if (inlineHeight.isNotEmpty()) return !isIntrinsicCssSize(inlineHeight)
        val classes = el.classList
        if (classes.contains("birch-sizing-intrinsic")) return false
        if (classes.contains("birch-sizing-viewport")) return true
        if (classes.contains("birch-embedded") || classes.contains("birch-sizing-fill")) {
            var ancestor = el.parentElement as? HTMLElement
            while (ancestor != null) {
                val h = ancestor.style?.getPropertyValue("height")?.trim().orEmpty()
                if (h.isNotEmpty()) return !isIntrinsicCssSize(h)
                val tag = ancestor.tagName.lowercase()
                if (tag == "body" || tag == "html") break
                ancestor = ancestor.parentElement as? HTMLElement
            }
            return false
        }
        return hasBirchWebBaseStyles()
    }

    private fun isIntrinsicCssSize(value: String): Boolean = when (value.trim().lowercase()) {
        "auto", "fit-content", "min-content", "max-content", "initial", "unset", "revert" -> true
        else -> false
    }

    private fun applyChildExplicitSizeFallback(child: BirchNode, ce: HTMLElement) {
        ce.style.removeProperty("width")
        ce.style.removeProperty("height")
        val resolved = child.resolvedModifier
        if (resolved.hasExplicitWidth) ce.style.width = "${resolved.width.value}px"
        if (resolved.hasExplicitHeight) ce.style.height = "${resolved.height.value}px"
    }
}

private data class DomPlacement(
    val child: BirchNode,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

/** Flow column: flex-wrap lets children wrap onto new columns. */
internal class DomFlowColumnNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchFlowColumnNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue)

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyFlowPlacementCached(vertical = true, arrangement, alignment, crossAxisSpacing)
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}

internal class DomScrollNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchScrollNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue)

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacementCached(vertical = true, arrangement, alignment)
        // The viewport scrolls when content outgrows the node's own height.
        peer.set("overflow-y", "auto")
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = childrenCtrl.notifyLayoutSiblings(changedChild = child)
    override fun onChildInserted(index: Int, child: BirchNode) = childrenCtrl.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}

internal class DomBoxNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchBoxNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val childrenCtrl = DomChildrenController(this, el, postApplyQueue, resetOnInsert = false)
    private var lastSyncedAlignment: Alignment2D? = null

    private fun syncChildPlacement(child: BirchNode) {
        if (child is DomOverlayNode) return
        val widget = child as DomWidgetNode
        val cp = widget.domPeer
        val childAnchor: Alignment2D = child.resolvedModifier.alignment ?: alignment
        val fills = child.resolvedModifier.growWeight > 0f
        val justifySelf = if (fills) "stretch" else when (childAnchor.horizontalRank) {
            0 -> "start"
            1 -> "center"
            else -> "end"
        }
        val alignSelf = if (fills) "stretch" else when (childAnchor.verticalRank) {
            0 -> "start"
            1 -> "center"
            else -> "end"
        }
        if (cp != null) {
            cp.set("grid-area", "1 / 1")
            cp.set("justify-self", justifySelf)
            cp.set("align-self", alignSelf)
        } else {
            val ce = widget.el
            ce.style.setProperty("grid-area", "1 / 1")
            ce.style.setProperty("justify-self", justifySelf)
            ce.style.setProperty("align-self", alignSelf)
        }
    }

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.set("display", "grid")
        peer.set("grid-template-columns", "minmax(0, 1fr)")
        peer.set("grid-template-rows", "minmax(0, 1fr)")
        if (lastSyncedAlignment != alignment) {
            lastSyncedAlignment = alignment
            for (child in children) {
                syncChildPlacement(child)
            }
        }
        childrenCtrl.notifyLayoutSiblings()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onChildUpdated(child: BirchNode) {
        syncChildPlacement(child)
        childrenCtrl.notifyLayoutSiblings(changedChild = child)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        childrenCtrl.onChildInserted(index, child)
        syncChildPlacement(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = childrenCtrl.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = childrenCtrl.onChildrenMoved(from, to, count)
}


@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
internal class DomImageNode(private val peer: DomPeer) : BirchImageNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val img = peer.el as HTMLImageElement
    private var disposed = false
    private var deactivated = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main)
    private var generation = 0
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false
    private var activeBlobUrl: String? = null

    init {
        img.style.setProperty("display", "block")
    }

    private fun sync() {
        if (disposed || deactivated) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.set("object-fit", objectFit(contentScale))
        // Avoid emitting broken-image icons for in-flight / undecodable sources.
        peer.set("max-width", "100%")
        val desc = contentDescription
        if (desc.isNullOrEmpty()) {
            img.setAttribute("alt", "")
            img.setAttribute("aria-hidden", "true")
        } else {
            img.setAttribute("alt", desc)
            img.removeAttribute("aria-hidden")
        }
        applySource(force = false)
    }

    private fun objectFit(scale: ContentScale): String = when (scale) {
        ContentScale.Fit -> "contain"
        ContentScale.Crop -> "cover"
        ContentScale.FillBounds -> "fill"
        ContentScale.Inside -> "scale-down"
        ContentScale.None -> "none"
    }

    private fun releaseActiveBlob() {
        val old = activeBlobUrl ?: return
        releaseBlobObjectUrl(old)
        activeBlobUrl = null
    }

    private fun applySource(force: Boolean) {
        val src = source
        val engine = if (src is ImageSource.Remote) networkEngine else null
        if (!force && src == lastAppliedSource && engine == lastAppliedEngine) {
            return
        }
        lastAppliedSource = src
        lastAppliedEngine = engine
        sourceLoaded = false
        pendingReloadOnReuse = false
        val myGen = ++generation
        val keepBlob = src is ImageSource.PlatformHandle && isBlobHandle(src.handle)
        if (activeBlobUrl != null && !keepBlob) {
            releaseActiveBlob()
        }
        when (src) {
            is ImageSource.LocalFile -> {
                if (img.getAttribute("src") != src.path) img.setAttribute("src", src.path)
                sourceLoaded = true
            }
            is ImageSource.Bytes -> {
                val url = "data:;base64," + kotlin.io.encoding.Base64.Default.encode(src.bytes)
                if (img.getAttribute("src") != url) img.setAttribute("src", url)
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                if (engine == null) {
                    // No custom engine: native <img src> remote loading.
                    if (img.getAttribute("src") != src.url) img.setAttribute("src", src.url)
                    sourceLoaded = true
                } else {
                    scope.launch {
                        try {
                            val bytes = engine.fetch(src.url, src.headers)
                            if (disposed || deactivated || myGen != generation) return@launch
                            val url = "data:;base64," + kotlin.io.encoding.Base64.Default.encode(bytes)
                            img.setAttribute("src", url)
                            sourceLoaded = true
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            if (!disposed && !deactivated && myGen == generation) img.removeAttribute("src")
                        }
                    }
                }
            }
            is ImageSource.PlatformHandle -> {
                val handle = src.handle
                val url: String? = when {
                    handle is String -> {
                        releaseActiveBlob()
                        handle.takeIf { it.isNotBlank() }
                    }
                    isBlobHandle(handle) -> {
                        releaseActiveBlob()
                        val newUrl = acquireBlobObjectUrl(handle)
                        activeBlobUrl = newUrl
                        newUrl
                    }
                    else -> {
                        releaseActiveBlob()
                        platformImageSourceUrl(handle)
                    }
                }
                if (url == null) {
                    img.removeAttribute("src")
                } else {
                    if (img.getAttribute("src") != url) img.setAttribute("src", url)
                    sourceLoaded = true
                }
            }
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
        releaseActiveBlob()
        img.removeAttribute("src")
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        if (pendingReloadOnReuse || img.getAttribute("src") == null) {
            applySource(force = true)
        }
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        generation++
        scope.cancel()
        releaseActiveBlob()
        img.removeAttribute("src")
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class DomTextNode(private val peer: DomPeer) : BirchTextNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style, textStyleOverride = textStyle)
        peer.applyModifier(resolvedModifier)
        if (el.textContent != text) el.textContent = text
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
}

internal class DomButtonNode(
    private val peer: DomPeer,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchButtonNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private var disposed = false
    private var listenersAttached = false
    private var lastEnabled: Boolean? = null
    private val clickListener: (org.w3c.dom.events.Event) -> Unit = {
        if (!disposed && enabled) onClick()
    }

    init {
        el.setAttribute("type", "button")
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        el.addEventListener("click", clickListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        el.removeEventListener("click", clickListener)
    }

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        if (lastEnabled != enabled) {
            lastEnabled = enabled
            if (enabled) el.removeAttribute("disabled") else el.setAttribute("disabled", "disabled")
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        insertChildElement(el, index, (child as DomWidgetNode).el)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(el)) {
            notifyDomSubtreeAttached(child)
        }
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)

    override fun onDeactivate() {
        detachListeners()
        super.onDeactivate()
    }

    override fun onReuse() {
        attachListeners()
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        detachListeners()
        onClick = {}
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class DomSpacerNode(private val peer: DomPeer) : BirchSpacerNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
}

private class DomToggleInputController(
    private val peer: DomPeer,
    inputType: String,
    private val writeSwitchAccentVar: Boolean = false,
    private val isChecked: () -> Boolean,
    private val isEnabled: () -> Boolean,
    private val onActivate: (Boolean) -> Unit,
) {
    private val input = peer.el as HTMLInputElement
    private var disposed = false
    private var listenersAttached = false

    private val clickListener: (Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && isEnabled()) onActivate(!isChecked())
    }

    private val changeListener: (Event) -> Unit = {
        if (!disposed && input.checked != isChecked()) {
            val next = input.checked
            input.checked = isChecked()
            if (isEnabled()) onActivate(next)
        }
    }

    init {
        input.type = inputType
        if (writeSwitchAccentVar) {
            input.setAttribute("switch", "")
            input.setAttribute("role", "switch")
            if (supportsNativeHtmlSwitch()) {
                input.classList.add("birch-switch-native")
            }
        }
        attachListeners()
    }

    fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        input.addEventListener("click", clickListener)
        input.addEventListener("change", changeListener)
    }

    fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        input.removeEventListener("click", clickListener)
        input.removeEventListener("change", changeListener)
    }

    fun sync(style: StyleSpec, resolved: ResolvedModifier) {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolved)
        val fg = style.foreground
        if (fg != null) {
            val css = cssColor(fg)
            peer.set("accent-color", css)
            if (writeSwitchAccentVar) peer.set("--_birch-switch-accent", css)
        } else {
            peer.clear("accent-color")
            if (writeSwitchAccentVar) peer.clear("--_birch-switch-accent")
        }
        input.checked = isChecked()
        input.disabled = !isEnabled()
    }

    fun dispose(onDispose: () -> Unit) {
        if (disposed) return
        disposed = true
        detachListeners()
        onDispose()
    }
}

internal class DomSwitchNode(private val peer: DomPeer) : BirchSwitchNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val ctrl = DomToggleInputController(
        peer = peer,
        inputType = "checkbox",
        writeSwitchAccentVar = true,
        isChecked = { checked },
        isEnabled = { enabled },
        onActivate = { next -> onCheckedChange?.invoke(next) },
    )

    override fun onInserted() = ctrl.sync(style, resolvedModifier)
    override fun onUpdated() = ctrl.sync(style, resolvedModifier)
    override fun onDeactivate() { ctrl.detachListeners(); super.onDeactivate() }
    override fun onReuse() { ctrl.attachListeners(); super.onReuse() }
    override fun onRelease() { ctrl.dispose { onCheckedChange = null }; super.onRelease() }
    override fun onRemoved() { ctrl.dispose { onCheckedChange = null }; super.onRemoved() }
}

internal class DomCheckboxNode(private val peer: DomPeer) : BirchCheckboxNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val ctrl = DomToggleInputController(
        peer = peer,
        inputType = "checkbox",
        isChecked = { checked },
        isEnabled = { enabled },
        onActivate = { next -> onCheckedChange?.invoke(next) },
    )

    override fun onInserted() = ctrl.sync(style, resolvedModifier)
    override fun onUpdated() = ctrl.sync(style, resolvedModifier)
    override fun onDeactivate() { ctrl.detachListeners(); super.onDeactivate() }
    override fun onReuse() { ctrl.attachListeners(); super.onReuse() }
    override fun onRelease() { ctrl.dispose { onCheckedChange = null }; super.onRelease() }
    override fun onRemoved() { ctrl.dispose { onCheckedChange = null }; super.onRemoved() }
}

internal class DomRadioButtonNode(private val peer: DomPeer) : BirchRadioButtonNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val ctrl = DomToggleInputController(
        peer = peer,
        inputType = "radio",
        isChecked = { selected },
        isEnabled = { enabled },
        onActivate = { _ -> onClick?.invoke() },
    )

    override fun onInserted() = ctrl.sync(style, resolvedModifier)
    override fun onUpdated() = ctrl.sync(style, resolvedModifier)
    override fun onDeactivate() { ctrl.detachListeners(); super.onDeactivate() }
    override fun onReuse() { ctrl.attachListeners(); super.onReuse() }
    override fun onRelease() { ctrl.dispose { onClick = null }; super.onRelease() }
    override fun onRemoved() { ctrl.dispose { onClick = null }; super.onRemoved() }
}

private fun DomPeer.applyOverlayAlignment(alignment: Alignment2D, offsetX: Float = 0f, offsetY: Float = 0f) {
    set("grid-area", "1 / 1")
    set(
        "justify-self",
        when (alignment.horizontalRank) {
            0 -> "start"
            1 -> "center"
            else -> "end"
        },
    )
    set(
        "align-self",
        when (alignment.verticalRank) {
            0 -> "start"
            1 -> "center"
            else -> "end"
        },
    )
    if (offsetX != 0f || offsetY != 0f) {
        set("translate", "${offsetX}px ${offsetY}px")
    } else {
        clear("translate")
    }
}

private fun DomPeer.applyOverlayVisual(
    style: StyleSpec,
    alpha: Float,
    scale: Float,
    slideYFraction: Float,
) {
    val baseOpacity = style.opacity ?: 1f
    val effectiveOpacity = (baseOpacity * alpha).coerceIn(0f, 1f)
    if (effectiveOpacity != baseOpacity) invalidateStyle()
    set("opacity", effectiveOpacity.toString())
    if (scale != 1f || slideYFraction != 0f) {
        val translatePart = if (slideYFraction != 0f) "translateY(${slideYFraction * 100f}%) " else ""
        val scalePart = if (scale != 1f) "scale($scale)" else ""
        set("transform", (translatePart + scalePart).trim())
    } else {
        clear("transform")
    }
}

private fun resolveScrimCss(scrimColor: Color?, deviceTheme: DeviceTheme, alphaMultiplier: Float): String {
    val base = scrimColor ?: OverlayDefaults.scrimColor(deviceTheme)
    val effective = base.copy(alpha = (base.alpha * alphaMultiplier).coerceIn(0f, 1f))
    return cssColor(effective)
}

/** Shared DOM surface + child management + `<dialog>` presentation helper for [DomDialogNode] and [DomBottomSheetNode]. */
private class DomDialogSupport(
    private val owner: DomOverlayNode,
    private val peer: DomPeer,
    surfaceClass: String,
    private val postApplyQueue: DomPostApplyQueue?,
    private val isPresented: () -> Boolean,
    private val animationProgress: () -> Float,
    private val isModal: () -> Boolean,
    private val dismissOnEscape: () -> Boolean,
    private val dismissOnOutsideClick: () -> Boolean,
    private val onDismiss: (OverlayDismissReason) -> Unit,
    private val clearDismiss: () -> Unit,
) {
    val surfaceEl: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add(surfaceClass)
    }
    val surfacePeer = DomPeer(surfaceEl)
    var disposed = false
        private set
    var deactivated = false
        private set
    private var listenersAttached = false

    private val cancelListener: (Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && !deactivated && dismissOnEscape()) {
            onDismiss(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val backdropClickListener: (Event) -> Unit = { event ->
        if (!disposed && !deactivated && dismissOnOutsideClick() && eventTargetNode(event) === peer.el) {
            onDismiss(OverlayDismissReason.OutsideClick)
        }
    }

    init {
        postApplyQueue?.registerSpecialNode()
        peer.el.appendChild(surfaceEl)
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        peer.el.addEventListener("cancel", cancelListener)
        peer.el.addEventListener("click", backdropClickListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        peer.el.removeEventListener("cancel", cancelListener)
        peer.el.removeEventListener("click", backdropClickListener)
    }

    fun syncPresentation() {
        if (disposed || deactivated) return
        val shouldBeOpen = isPresented() || animationProgress() > 0f
        if (shouldBeOpen) {
            if (!isElementConnected(peer.el)) {
                postApplyQueue?.enqueueOverlay(owner)
                return
            }
            if (!isDialogOpen(peer.el)) {
                val opened = if (isModal()) showModalDialog(peer.el) else showNonModalDialog(peer.el)
                if (!opened) {
                    peer.el.setAttribute("open", "")
                    peer.set("z-index", "2147483647")
                } else {
                    peer.clear("z-index")
                }
            }
        } else if (isDialogOpen(peer.el)) {
            closeDialog(peer.el)
        }
    }

    fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(surfaceEl, index, child.el)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(surfaceEl)) {
            notifyDomSubtreeAttached(child)
        }
    }

    fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(surfaceEl, index, count)
    fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(surfaceEl, from, to, count)

    fun onDeactivate() {
        deactivated = true
        postApplyQueue?.removeOverlay(owner)
        detachListeners()
        closeDialog(peer.el)
    }

    fun onReuse() {
        deactivated = false
        attachListeners()
        syncPresentation()
    }

    fun disposePeer() {
        if (disposed) return
        disposed = true
        postApplyQueue?.removeOverlay(owner)
        postApplyQueue?.unregisterSpecialNode()
        detachListeners()
        closeDialog(peer.el)
        clearDismiss()
    }
}

internal class DomDialogNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchDialogNode(), DomWidgetNode, DomOverlayNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val support = DomDialogSupport(
        owner = this,
        peer = peer,
        surfaceClass = "birch-dialog-surface",
        postApplyQueue = postApplyQueue,
        isPresented = { presented },
        animationProgress = { animationProgress },
        isModal = { modal },
        dismissOnEscape = { dismissOnEscape },
        dismissOnOutsideClick = { dismissOnOutsideClick },
        onDismiss = { onDismissRequest?.invoke(it) },
        clearDismiss = { onDismissRequest = null },
    )
    internal val surfaceEl: HTMLElement get() = support.surfaceEl

    override fun syncPresentation() = support.syncPresentation()

    private fun sync() {
        if (support.disposed || support.deactivated) return
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultInitialScale = 0.92f,
        )
        support.surfacePeer.applyStyle(style)
        support.surfacePeer.applyModifier(resolvedModifier)
        support.surfacePeer.applyOverlayAlignment(alignment)
        support.surfacePeer.applyOverlayVisual(style, visual.alpha, visual.scale, visual.slideYFraction)
        if (modal) {
            peer.set("--_birch-scrim", resolveScrimCss(scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
            peer.clear("pointer-events")
        } else {
            peer.set("--_birch-scrim", "transparent")
            peer.set("pointer-events", "none")
            support.surfacePeer.set("pointer-events", "auto")
        }
        support.syncPresentation()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) = support.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = support.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = support.onChildrenMoved(from, to, count)
    override fun onDeactivate() { support.onDeactivate(); super.onDeactivate() }
    override fun onReuse() { support.onReuse(); super.onReuse() }
    override fun onRelease() { support.disposePeer(); super.onRelease() }
    override fun onRemoved() { support.disposePeer(); super.onRemoved() }
}

internal class DomBottomSheetNode(
    private val peer: DomPeer,
    postApplyQueue: DomPostApplyQueue? = null,
) : BirchBottomSheetNode(), DomWidgetNode, DomOverlayNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val support = DomDialogSupport(
        owner = this,
        peer = peer,
        surfaceClass = "birch-bottom-sheet-surface",
        postApplyQueue = postApplyQueue,
        isPresented = { presented },
        animationProgress = { animationProgress },
        isModal = { true },
        dismissOnEscape = { dismissOnEscape },
        dismissOnOutsideClick = { dismissOnOutsideClick },
        onDismiss = { onDismissRequest?.invoke(it) },
        clearDismiss = { onDismissRequest = null },
    )
    internal val surfaceEl: HTMLElement get() = support.surfaceEl

    override fun syncPresentation() = support.syncPresentation()

    private fun sync() {
        if (support.disposed || support.deactivated) return
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultSlideYFraction = 1f,
        )
        support.surfacePeer.applyStyle(style)
        support.surfacePeer.applyModifier(resolvedModifier)
        when (detent) {
            BottomSheetDetent.FitContent -> Unit
            BottomSheetDetent.Half -> { support.surfacePeer.set("height", "50vh"); support.surfacePeer.invalidateModifier() }
            BottomSheetDetent.Expanded -> { support.surfacePeer.set("height", "90vh"); support.surfacePeer.invalidateModifier() }
        }
        support.surfacePeer.set("grid-area", "1 / 1")
        support.surfacePeer.set("justify-self", "center")
        support.surfacePeer.set("align-self", "end")
        support.surfacePeer.applyOverlayVisual(style, visual.alpha, visual.scale, visual.slideYFraction)
        peer.set("--_birch-scrim", resolveScrimCss(scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
        support.syncPresentation()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) = support.onChildInserted(index, child)
    override fun onChildrenRemoved(index: Int, count: Int) = support.onChildrenRemoved(index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = support.onChildrenMoved(from, to, count)
    override fun onDeactivate() { support.onDeactivate(); super.onDeactivate() }
    override fun onReuse() { support.onReuse(); super.onReuse() }
    override fun onRelease() { support.disposePeer(); super.onRelease() }
    override fun onRemoved() { support.disposePeer(); super.onRemoved() }
}

internal class DomPopupNode(
    private val peer: DomPeer,
    private val postApplyQueue: DomPostApplyQueue? = null,
) : BirchPopupNode(), DomWidgetNode, DomOverlayNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    internal val surfaceEl: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add("birch-popup-surface")
    }
    private val surfacePeer = DomPeer(surfaceEl)
    private var disposed = false
    private var deactivated = false
    private var docListenersAttached = false

    private val keyDownListener: (Event) -> Unit = { event ->
        if (!disposed && !deactivated && presented && dismissOnEscape && isEscapeKeyEvent(event)) {
            onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val outsidePointerListener: (Event) -> Unit = { event ->
        if (!disposed && !deactivated && presented && dismissOnOutsideClick && !eventPathContains(event, surfaceEl)) {
            onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    init {
        postApplyQueue?.registerSpecialNode()
        el.setAttribute("popover", "manual")
        el.appendChild(surfaceEl)
    }

    private fun attachDocumentListeners() {
        if (docListenersAttached || disposed || deactivated) return
        docListenersAttached = true
        document.addEventListener("keydown", keyDownListener)
        document.addEventListener("pointerdown", outsidePointerListener)
    }

    private fun detachDocumentListeners() {
        if (!docListenersAttached) return
        docListenersAttached = false
        document.removeEventListener("keydown", keyDownListener)
        document.removeEventListener("pointerdown", outsidePointerListener)
    }

    override fun syncPresentation() {
        if (disposed || deactivated) return
        val shouldBeOpen = presented || animationProgress > 0f
        if (shouldBeOpen) {
            if (!isElementConnected(el)) {
                postApplyQueue?.enqueueOverlay(this)
                return
            }
            val topLayerOk = showPopoverTopLayer(el)
            el.setAttribute("data-birch-open", "true")
            if (!topLayerOk) {
                peer.set("z-index", "2147483647")
            } else {
                peer.clear("z-index")
            }
            attachDocumentListeners()
        } else {
            hidePopoverTopLayer(el)
            detachDocumentListeners()
        }
    }

    private fun sync() {
        if (disposed || deactivated) return
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultInitialScale = 0.95f,
        )
        surfacePeer.applyStyle(style)
        surfacePeer.applyModifier(resolvedModifier)
        val ox = if (offsetX.isSpecified && offsetX.value.isFinite()) offsetX.value else 0f
        val oy = if (offsetY.isSpecified && offsetY.value.isFinite()) offsetY.value else 0f
        surfacePeer.applyOverlayAlignment(alignment, ox, oy)
        surfacePeer.applyOverlayVisual(style, visual.alpha, visual.scale, visual.slideYFraction)
        val sc = scrimColor
        if (sc != null) {
            peer.set("background", cssColor(sc.copy(alpha = (sc.alpha * visual.alpha).coerceIn(0f, 1f))))
            peer.set("pointer-events", "auto")
        } else {
            peer.clear("background")
            peer.set("pointer-events", "none")
        }
        syncPresentation()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(surfaceEl, index, child.el)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(surfaceEl)) {
            notifyDomSubtreeAttached(child)
        }
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(surfaceEl, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(surfaceEl, from, to, count)

    override fun onDeactivate() {
        deactivated = true
        postApplyQueue?.removeOverlay(this)
        detachDocumentListeners()
        hidePopoverTopLayer(el)
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        syncPresentation()
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        postApplyQueue?.removeOverlay(this)
        postApplyQueue?.unregisterSpecialNode()
        detachDocumentListeners()
        hidePopoverTopLayer(el)
        onDismissRequest = null
    }

    override fun onRelease() { disposePeer(); super.onRelease() }
    override fun onRemoved() { disposePeer(); super.onRemoved() }
}

internal class DomWidgetFactory(
    private val embedded: Boolean = false,
    private val sizingClass: String? = null,
    private val slotRegistry: WebSlotRegistry? = null,
    private val useShadowSlotProjection: Boolean = false,
) : WidgetFactory {
    internal lateinit var host: HTMLElement
    private val postApplyQueue = DomPostApplyQueue()

    override fun root(): BirchRootNode {
        ensureDirectionalPaddingStyles(host)
        host.classList.add("birch-root")
        if (embedded) {
            host.classList.add("birch-embedded")
        }
        if (sizingClass != null) {
            host.classList.add(sizingClass)
        }
        return DomRootNode(DomPeer(host), postApplyQueue)
    }

    private fun peer(tag: String, vararg classes: String): DomPeer {
        val el = document.createElement(tag) as HTMLElement
        el.classList.add(*classes)
        return DomPeer(el)
    }

    override fun box(): BirchBoxNode = DomBoxNode(peer("div", "birch-box"), postApplyQueue)
    override fun column(): BirchColumnNode = DomColumnNode(peer("div", "birch-column"), postApplyQueue)
    override fun row(): BirchRowNode = DomRowNode(peer("div", "birch-row"), postApplyQueue)
    override fun scrollColumn(): BirchScrollNode = DomScrollNode(peer("div", "birch-scroll", "birch-column"), postApplyQueue)
    override fun layout(): BirchLayoutNode = DomLayoutNode(peer("div", "birch-layout"), postApplyQueue)
    override fun flowRow(): BirchFlowRowNode = DomFlowRowNode(peer("div", "birch-flow-row", "birch-row"), postApplyQueue)
    override fun flowColumn(): BirchFlowColumnNode = DomFlowColumnNode(peer("div", "birch-flow-column", "birch-column"), postApplyQueue)
    override fun lazyList(): BirchLazyListNode = DomLazyListNode(peer("div", "birch-lazy-list"), postApplyQueue)
    override fun text(): BirchTextNode = DomTextNode(peer("div", "birch-text"))
    override fun image(): BirchImageNode = DomImageNode(peer("img", "birch-image"))
    override fun button(): BirchButtonNode = DomButtonNode(peer("button", "birch-button"), postApplyQueue)
    override fun switch(): BirchSwitchNode = DomSwitchNode(peer("input", "birch-switch"))
    override fun checkbox(): BirchCheckboxNode = DomCheckboxNode(peer("input", "birch-checkbox"))
    override fun radioButton(): BirchRadioButtonNode = DomRadioButtonNode(peer("input", "birch-radio"))
    override fun spacer(): BirchSpacerNode = DomSpacerNode(peer("div", "birch-spacer"))
    override fun dialog(): BirchDialogNode = DomDialogNode(peer("dialog", "birch-dialog"), postApplyQueue)
    override fun bottomSheet(): BirchBottomSheetNode = DomBottomSheetNode(peer("dialog", "birch-bottom-sheet"), postApplyQueue)
    override fun popup(): BirchPopupNode = DomPopupNode(peer("div", "birch-popup"), postApplyQueue)
    override fun host(): BirchHostNode = DomHostNode(
        peer = peer("div", "birch-host"),
        slotRegistry = slotRegistry,
        useShadowSlotProjection = useShadowSlotProjection,
        postApplyQueue = postApplyQueue,
    )
}

/**
 * Creates a [WidgetFactory] bound to an embedded DOM [hostElement] (marked
 * with `.birch-root.birch-embedded`), suitable for linked subcompositions.
 */
public fun createEmbeddedDomWidgetFactory(hostElement: HTMLElement): WidgetFactory =
    DomWidgetFactory(embedded = true).apply { host = hostElement }
