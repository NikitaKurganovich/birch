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
import dev.babananick.birch.core.BirchTextFieldNode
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
import dev.babananick.birch.core.widgets.hasTextFieldTapToFocus
import dev.babananick.birch.core.widgets.requestTextFieldFocusOnTap
import dev.babananick.birch.core.widgets.resolveVisualTransform
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import kotlin.math.roundToInt

/**
 * DOM renderer shared by js(IR) and wasmJs: kotlinx-browser exposes the same
 * `org.w3c.dom` surface on both targets, so the whole renderer is written once.
 */
internal class DomPeer(el: HTMLElement) {
    var el: HTMLElement = el
        private set

    /** Retains the inline style and its cache when a field changes native element kind. */
    fun replaceElement(replacement: HTMLElement) {
        replacement.className = el.className
        replacement.style.cssText = el.style.cssText
        if (hasDirectionalPadding) replacement.setAttribute("data-birch-pad", "")
        el.parentNode?.replaceChild(replacement, el)
        el = replacement
    }

    /** Inline properties this peer last wrote; lets syncs clear what the current state no longer declares, and skip no-op writes. */
    private val applied = mutableMapOf<String, String>()
    private var hasDirectionalPadding = false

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
    }

    fun applyStyle(spec: StyleSpec, textStyleOverride: TextStyle? = null) {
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
            clear("text-align"); clear("line-height"); clear("letter-spacing")
        }
    }

    internal fun applyTextStyle(ts: TextStyle) {
        if (ts.fontSize.isSpecified) set("font-size", "${ts.fontSize.value}px") else clear("font-size")
        ts.fontWeight?.let { set("font-weight", cssFontWeight(it).toString()) } ?: clear("font-weight")
        cssFontFamilyForStyle(ts.fontSource, ts.fontFamily)?.let { set("font-family", it) }
            ?: clear("font-family")
        ts.textAlign?.let { set("text-align", it.name.lowercase()) } ?: clear("text-align")
        if (ts.lineHeight.isSpecified) set("line-height", "${ts.lineHeight.value}px") else clear("line-height")
        if (ts.letterSpacing.isSpecified) set("letter-spacing", "${ts.letterSpacing.value}px") else clear("letter-spacing")
    }

    fun applyModifier(resolved: ResolvedModifier) {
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
        val peer = child.domPeer
        if (peer != null) peer.set("position", "relative") else el.style.position = "relative"
    }
}

/** Adjacent layout children depend on siblings' extents, not only parent/self size. */
internal fun notifyLayoutSiblingsChanged(parent: BirchNode) {
    for (child in parent.children) {
        if (child is DomLayoutNode) child.scheduleRelayout()
    }
}

internal fun notifyDomSubtreeAttached(node: BirchNode) {
    when (node) {
        is DomOverlayNode -> node.syncPresentation()
        is DomHostNode -> node.ensureMountedIfDeferred(allowDisconnected = false)
        is DomTextFieldNode -> node.syncFocusRequest()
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

private fun flushDomSubtreePostApply(node: BirchNode, connectedRoot: Boolean) {
    when (node) {
        is DomOverlayNode -> if (connectedRoot || isElementConnected(node.el)) node.syncPresentation()
        is DomHostNode -> node.ensureMountedIfDeferred(allowDisconnected = !connectedRoot)
        is DomTextFieldNode -> node.syncFocusRequest()
        is DomLayoutNode -> node.flushRelayoutIfPending()
    }
    if (node is BirchLazyListNode) {
        for (slot in node.activeSlotsInOrder()) {
            flushDomSubtreePostApply(slot.root, connectedRoot)
        }
    }
    for (child in node.children) {
        flushDomSubtreePostApply(child, connectedRoot)
    }
}

internal class DomRootNode(private val peer: DomPeer) : BirchRootNode(), DomWidgetNode {
    override val el: HTMLElement = peer.el
    override val domPeer: DomPeer get() = peer

    override fun onChildInserted(index: Int, child: BirchNode) {
        insertChildElement(el, index, (child as DomWidgetNode).el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChangesApplied() {
        flushDomSubtreePostApply(this, connectedRoot = isElementConnected(el))
    }

    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}

internal class DomColumnNode(private val peer: DomPeer) : BirchColumnNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private var tapListenerAttached = false
    private var deactivated = false
    private var disposed = false
    private val fieldTapListener: (Event) -> Unit = { event ->
        val target = eventTargetNode(event) as? Element
        val control = target?.closest(
            "button, input, textarea, select, option, a[href], label, [contenteditable], [role=button], [role=checkbox]",
        )
        if (!event.defaultPrevented && (control == null || !el.contains(control))) {
            if (modifier.requestTextFieldFocusOnTap()) event.stopPropagation()
        }
    }

    private fun syncTapListener(attach: Boolean) {
        if (attach == tapListenerAttached) return
        tapListenerAttached = attach
        if (attach) el.addEventListener("click", fieldTapListener)
        else el.removeEventListener("click", fieldTapListener)
    }

    override fun onDeactivate() {
        deactivated = true
        syncTapListener(false)
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        syncTapListener(!disposed && modifier.hasTextFieldTapToFocus)
        super.onReuse()
    }

    override fun onRemoved() {
        disposed = true
        syncTapListener(false)
        super.onRemoved()
    }

    override fun onRelease() {
        disposed = true
        syncTapListener(false)
        super.onRelease()
    }

    private fun sync() {
        syncTapListener(!disposed && !deactivated && modifier.hasTextFieldTapToFocus)
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacement(vertical = true, arrangement, alignment)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)

    override fun onChildInserted(index: Int, child: BirchNode) {
        // A child previously under a Box may carry stale grid/overlay placement.
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}

internal class DomRowNode(private val peer: DomPeer) : BirchRowNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacement(vertical = false, arrangement, alignment)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)
    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}

/**
 * Flow row: flex-wrap lets children wrap onto new lines; CSS `gap` takes
 * `<lineGap> <itemGap>`, `align-content` packs lines at start.
 */
internal class DomFlowRowNode(private val peer: DomPeer) : BirchFlowRowNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyFlowPlacement(vertical = false, arrangement, alignment, crossAxisSpacing)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)
    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}


/**
 * Custom-layout container (`dev.babananick.birch.core.widgets.Layout`). DOM children are
 * measured intrinsic (natural flow), the [dev.babananick.birch.core.layout.LayoutPolicy] runs,
 * children are absolutely positioned per its placements inside this element's
 * content box, and own size comes from the policy (clamped by explicit size
 * modifiers; padding adds outside). Scrollable custom layouts are handled by a
 * wrapping scroll node.
 */
internal class DomLayoutNode(private val peer: DomPeer) : BirchLayoutNode(), DomWidgetNode {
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
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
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
        // sizes via offsetWidth/Height
        for (child in children) {
            val ce = (child as DomWidgetNode).el
            ce.classList.remove("birch-unplaced")
            resetChildPlacement(child as DomWidgetNode)
            child.domPeer?.restoreExplicitSize(child.resolvedModifier)
                ?: applyChildExplicitSizeFallback(child, ce)
        }

        val pad = getComputedPadding(el)
        val padH = pad.left + pad.right
        val padV = pad.top + pad.bottom

        // 2. resolve bounds before reading child intrinsics, and apply an explicit
        // preferred size (capped by known parent bounds) first so wrapped children
        // are measured under the effective width/height rather than stale geometry.
        val parentNode = parent
        val parentEl = (parentNode as? DomWidgetNode)?.el
        val horizontal = resolveAxis(
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = false,
            scrollContentMainAxis = false,
            preferredOuter = explicitW,
            pad = padH,
        )
        val vertical = resolveAxis(
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = true,
            scrollContentMainAxis = parentNode is BirchScrollNode,
            preferredOuter = explicitH,
            pad = padV,
        )
        horizontal.fixedOuter?.let { peer.set("width", "${it}px") }
        vertical.fixedOuter?.let { peer.set("height", "${it}px") }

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
    ): AxisResolution {
        if (scrollContentMainAxis) {
            // A vertical scroll's content main axis is not bounded by the viewport.
            return if (preferredOuter != null) {
                AxisResolution((preferredOuter - pad).coerceAtLeast(0f), preferredOuter)
            } else {
                AxisResolution(Float.POSITIVE_INFINITY, null)
            }
        }
        val available = axisAvailableOuter(parentNode, parentEl, vertical)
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
    ): Float? {
        if (parentNode == null || parentEl == null) return null
        if (parentNode is BirchScrollNode && vertical) return null
        if (!isAxisBounded(parentNode, vertical)) return null

        val parentPad = getComputedPadding(parentEl)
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

    /** Sum sibling base extents with CSS flex-grow/shrink temporarily disabled. */
    private fun measureSiblingBaseExtent(siblings: List<HTMLElement>, vertical: Boolean): Float {
        if (siblings.isEmpty()) return 0f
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
internal class DomFlowColumnNode(private val peer: DomPeer) : BirchFlowColumnNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyFlowPlacement(vertical = true, arrangement, alignment, crossAxisSpacing)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)
    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}

internal class DomScrollNode(private val peer: DomPeer) : BirchScrollNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        peer.applyStackPlacement(vertical = true, arrangement, alignment)
        // The viewport scrolls when content outgrows the node's own height.
        peer.set("overflow-y", "auto")
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = notifyLayoutSiblingsChanged(this)
    override fun onChildInserted(index: Int, child: BirchNode) {
        // A child previously under a Box may carry stale grid/overlay placement.
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(el, index, child.el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
}

internal class DomBoxNode(private val peer: DomPeer) : BirchBoxNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private fun syncChildPlacement(child: BirchNode) {
        if (child is DomOverlayNode) return
        val ce = (child as DomWidgetNode).el
        ce.style.setProperty("grid-area", "1 / 1")
        // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
        val childAnchor: Alignment2D = child.resolvedModifier.alignment ?: alignment
        val fills = child.resolvedModifier.growWeight > 0f
        ce.style.setProperty(
            "justify-self",
            if (fills) "stretch" else when (childAnchor.horizontalRank) {
                0 -> "start"
                1 -> "center"
                else -> "end"
            },
        )
        ce.style.setProperty(
            "align-self",
            if (fills) "stretch" else when (childAnchor.verticalRank) {
                0 -> "start"
                1 -> "center"
                else -> "end"
            },
        )
    }

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        // Overlay semantics as a single-cell grid: every child is placed in the
        // same cell, so children overlap while still contributing to the Box's
        // intrinsic size. Absolutely positioned children would collapse an
        // auto-sized Box to 0x0 (Box-wrapped transitions then let the following
        // content overlap them). Per-child AlignElement / Box alignment maps to
        // justify-self / align-self; grow children stretch to fill the cell.
        peer.set("display", "grid")
        peer.set("grid-template-columns", "minmax(0, 1fr)")
        peer.set("grid-template-rows", "minmax(0, 1fr)")
        for (child in children) {
            syncChildPlacement(child)
        }
        notifyLayoutSiblingsChanged(this)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    // Child placement (anchor vs grow-stretch) depends on the child's modifier,
    // which is written AFTER the child is inserted — re-sync that child on updates.
    override fun onChildUpdated(child: BirchNode) {
        syncChildPlacement(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        insertChildElement(el, index, (child as DomWidgetNode).el)
        syncChildPlacement(child)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
        notifyLayoutSiblingsChanged(this)
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        removeChildElements(el, index, count).also { notifyLayoutSiblingsChanged(this) }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        moveChildElements(el, from, to, count).also { notifyLayoutSiblingsChanged(this) }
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

internal class DomButtonNode(private val peer: DomPeer) : BirchButtonNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer

    private var disposed = false
    private var listenersAttached = false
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
        if (enabled) el.removeAttribute("disabled") else el.setAttribute("disabled", "disabled")
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        insertChildElement(el, index, (child as DomWidgetNode).el)
        if (isElementConnected(el)) notifyDomSubtreeAttached(child)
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

internal class DomSwitchNode(private val peer: DomPeer) : BirchSwitchNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val input = peer.el as HTMLInputElement
    private var disposed = false
    private var listenersAttached = false

    private val clickListener: (org.w3c.dom.events.Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && enabled) onCheckedChange?.invoke(!checked)
    }

    private val changeListener: (org.w3c.dom.events.Event) -> Unit = {
        if (!disposed && input.checked != checked) {
            val next = input.checked
            input.checked = checked
            if (enabled) onCheckedChange?.invoke(next)
        }
    }

    init {
        input.type = "checkbox"
        input.setAttribute("switch", "")
        input.setAttribute("role", "switch")
        if (supportsNativeHtmlSwitch()) {
            input.classList.add("birch-switch-native")
        }
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        input.addEventListener("click", clickListener)
        input.addEventListener("change", changeListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        input.removeEventListener("click", clickListener)
        input.removeEventListener("change", changeListener)
    }

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        val fg = style.foreground
        if (fg != null) {
            val css = cssColor(fg)
            peer.set("accent-color", css)
            peer.set("--_birch-switch-accent", css)
        } else {
            peer.clear("accent-color")
            peer.clear("--_birch-switch-accent")
        }
        input.checked = checked
        input.disabled = !enabled
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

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
        onCheckedChange = null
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

internal class DomCheckboxNode(private val peer: DomPeer) : BirchCheckboxNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val input = peer.el as HTMLInputElement
    private var disposed = false
    private var listenersAttached = false

    private val clickListener: (org.w3c.dom.events.Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && enabled) onCheckedChange?.invoke(!checked)
    }

    private val changeListener: (org.w3c.dom.events.Event) -> Unit = {
        if (!disposed && input.checked != checked) {
            val next = input.checked
            input.checked = checked
            if (enabled) onCheckedChange?.invoke(next)
        }
    }

    init {
        input.type = "checkbox"
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        input.addEventListener("click", clickListener)
        input.addEventListener("change", changeListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        input.removeEventListener("click", clickListener)
        input.removeEventListener("change", changeListener)
    }

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        val fg = style.foreground
        if (fg != null) {
            peer.set("accent-color", cssColor(fg))
        } else {
            peer.clear("accent-color")
        }
        input.checked = checked
        input.disabled = !enabled
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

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
        onCheckedChange = null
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

internal class DomRadioButtonNode(private val peer: DomPeer) : BirchRadioButtonNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    private val input = peer.el as HTMLInputElement
    private var disposed = false
    private var listenersAttached = false

    private val clickListener: (org.w3c.dom.events.Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && enabled) onClick?.invoke()
    }

    private val changeListener: (org.w3c.dom.events.Event) -> Unit = {
        if (!disposed && input.checked != selected) {
            input.checked = selected
            if (enabled) onClick?.invoke()
        }
    }

    init {
        input.type = "radio"
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        input.addEventListener("click", clickListener)
        input.addEventListener("change", changeListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        input.removeEventListener("click", clickListener)
        input.removeEventListener("change", changeListener)
    }

    private fun sync() {
        if (disposed) return
        peer.applyStyle(style)
        peer.applyModifier(resolvedModifier)
        val fg = style.foreground
        if (fg != null) {
            peer.set("accent-color", cssColor(fg))
        } else {
            peer.clear("accent-color")
        }
        input.checked = selected
        input.disabled = !enabled
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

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
        onClick = null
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
    set("opacity", (baseOpacity * alpha).coerceIn(0f, 1f).toString())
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

internal class DomDialogNode(private val peer: DomPeer) : BirchDialogNode(), DomWidgetNode, DomOverlayNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    internal val surfaceEl: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add("birch-dialog-surface")
    }
    private val surfacePeer = DomPeer(surfaceEl)
    private var disposed = false
    private var deactivated = false
    private var listenersAttached = false

    private val cancelListener: (Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && !deactivated && dismissOnEscape) {
            onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val backdropClickListener: (Event) -> Unit = { event ->
        if (!disposed && !deactivated && dismissOnOutsideClick && eventTargetNode(event) === el) {
            onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    init {
        el.appendChild(surfaceEl)
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        el.addEventListener("cancel", cancelListener)
        el.addEventListener("click", backdropClickListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        el.removeEventListener("cancel", cancelListener)
        el.removeEventListener("click", backdropClickListener)
    }

    override fun syncPresentation() {
        if (disposed || deactivated) return
        val shouldBeOpen = presented || animationProgress > 0f
        if (shouldBeOpen) {
            if (!isElementConnected(el)) return
            if (!isDialogOpen(el)) {
                val opened = if (modal) showModalDialog(el) else showNonModalDialog(el)
                if (!opened) {
                    el.setAttribute("open", "")
                    peer.set("z-index", "2147483647")
                } else {
                    peer.clear("z-index")
                }
            }
        } else if (isDialogOpen(el)) {
            closeDialog(el)
        }
    }

    private fun sync() {
        if (disposed || deactivated) return
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultInitialScale = 0.92f,
        )
        surfacePeer.applyStyle(style)
        surfacePeer.applyModifier(resolvedModifier)
        surfacePeer.applyOverlayAlignment(alignment)
        surfacePeer.applyOverlayVisual(style, visual.alpha, visual.scale, visual.slideYFraction)
        if (modal) {
            peer.set("--_birch-scrim", resolveScrimCss(scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
            peer.clear("pointer-events")
        } else {
            peer.set("--_birch-scrim", "transparent")
            peer.set("pointer-events", "none")
            surfacePeer.set("pointer-events", "auto")
        }
        syncPresentation()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(surfaceEl, index, child.el)
        if (isElementConnected(surfaceEl)) notifyDomSubtreeAttached(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(surfaceEl, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(surfaceEl, from, to, count)

    override fun onDeactivate() {
        deactivated = true
        detachListeners()
        closeDialog(el)
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        attachListeners()
        syncPresentation()
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        detachListeners()
        closeDialog(el)
        onDismissRequest = null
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

internal class DomBottomSheetNode(private val peer: DomPeer) : BirchBottomSheetNode(), DomWidgetNode, DomOverlayNode {
    override val el: HTMLElement get() = peer.el
    override val domPeer: DomPeer get() = peer
    internal val surfaceEl: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add("birch-bottom-sheet-surface")
    }
    private val surfacePeer = DomPeer(surfaceEl)
    private var disposed = false
    private var deactivated = false
    private var listenersAttached = false

    private val cancelListener: (Event) -> Unit = { event ->
        event.preventDefault()
        if (!disposed && !deactivated && dismissOnEscape) {
            onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val backdropClickListener: (Event) -> Unit = { event ->
        if (!disposed && !deactivated && dismissOnOutsideClick && eventTargetNode(event) === el) {
            onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    init {
        el.appendChild(surfaceEl)
        attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed) return
        listenersAttached = true
        el.addEventListener("cancel", cancelListener)
        el.addEventListener("click", backdropClickListener)
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        el.removeEventListener("cancel", cancelListener)
        el.removeEventListener("click", backdropClickListener)
    }

    override fun syncPresentation() {
        if (disposed || deactivated) return
        val shouldBeOpen = presented || animationProgress > 0f
        if (shouldBeOpen) {
            if (!isElementConnected(el)) return
            if (!isDialogOpen(el)) {
                val opened = showModalDialog(el)
                if (!opened) {
                    el.setAttribute("open", "")
                    peer.set("z-index", "2147483647")
                } else {
                    peer.clear("z-index")
                }
            }
        } else if (isDialogOpen(el)) {
            closeDialog(el)
        }
    }

    private fun sync() {
        if (disposed || deactivated) return
        val visual = animation.resolveVisualTransform(
            progress = animationProgress,
            defaultSlideYFraction = 1f,
        )
        surfacePeer.applyStyle(style)
        surfacePeer.applyModifier(resolvedModifier)
        when (detent) {
            BottomSheetDetent.FitContent -> Unit
            BottomSheetDetent.Half -> surfacePeer.set("height", "50vh")
            BottomSheetDetent.Expanded -> surfacePeer.set("height", "90vh")
        }
        surfacePeer.set("grid-area", "1 / 1")
        surfacePeer.set("justify-self", "center")
        surfacePeer.set("align-self", "end")
        surfacePeer.applyOverlayVisual(style, visual.alpha, visual.scale, visual.slideYFraction)
        peer.set("--_birch-scrim", resolveScrimCss(scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
        syncPresentation()
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement(child as DomWidgetNode)
        insertChildElement(surfaceEl, index, child.el)
        if (isElementConnected(surfaceEl)) notifyDomSubtreeAttached(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(surfaceEl, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(surfaceEl, from, to, count)

    override fun onDeactivate() {
        deactivated = true
        detachListeners()
        closeDialog(el)
        super.onDeactivate()
    }

    override fun onReuse() {
        deactivated = false
        attachListeners()
        syncPresentation()
        super.onReuse()
    }

    private fun disposePeer() {
        if (disposed) return
        disposed = true
        detachListeners()
        closeDialog(el)
        onDismissRequest = null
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

internal class DomPopupNode(private val peer: DomPeer) : BirchPopupNode(), DomWidgetNode, DomOverlayNode {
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
            if (!isElementConnected(el)) return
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
        if (isElementConnected(surfaceEl)) notifyDomSubtreeAttached(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(surfaceEl, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(surfaceEl, from, to, count)

    override fun onDeactivate() {
        deactivated = true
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
        detachDocumentListeners()
        hidePopoverTopLayer(el)
        onDismissRequest = null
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

internal class DomWidgetFactory(
    private val embedded: Boolean = false,
    private val sizingClass: String? = null,
    private val slotRegistry: WebSlotRegistry? = null,
    private val useShadowSlotProjection: Boolean = false,
) : WidgetFactory {
    internal lateinit var host: HTMLElement

    override fun root(): BirchRootNode {
        ensureDirectionalPaddingStyles(host)
        host.classList.add("birch-root")
        if (embedded) {
            host.classList.add("birch-embedded")
        }
        if (sizingClass != null) {
            host.classList.add(sizingClass)
        }
        return DomRootNode(DomPeer(host))
    }

    private fun peer(tag: String, vararg classes: String): DomPeer {
        val el = document.createElement(tag) as HTMLElement
        el.classList.add(*classes)
        return DomPeer(el)
    }

    override fun box(): BirchBoxNode = DomBoxNode(peer("div", "birch-box"))
    override fun column(): BirchColumnNode = DomColumnNode(peer("div", "birch-column"))
    override fun row(): BirchRowNode = DomRowNode(peer("div", "birch-row"))
    override fun scrollColumn(): BirchScrollNode = DomScrollNode(peer("div", "birch-scroll", "birch-column"))
    override fun layout(): BirchLayoutNode = DomLayoutNode(peer("div", "birch-layout"))
    override fun flowRow(): BirchFlowRowNode = DomFlowRowNode(peer("div", "birch-flow-row", "birch-row"))
    override fun flowColumn(): BirchFlowColumnNode = DomFlowColumnNode(peer("div", "birch-flow-column", "birch-column"))
    override fun lazyList(): BirchLazyListNode = DomLazyListNode(peer("div", "birch-lazy-list"))
    override fun textField(): BirchTextFieldNode = DomTextFieldNode(peer("textarea", "birch-textfield-basic"))
    override fun text(): BirchTextNode = DomTextNode(peer("div", "birch-text"))
    override fun image(): BirchImageNode = DomImageNode(peer("img", "birch-image"))
    override fun button(): BirchButtonNode = DomButtonNode(peer("button", "birch-button"))
    override fun switch(): BirchSwitchNode = DomSwitchNode(peer("input", "birch-switch"))
    override fun checkbox(): BirchCheckboxNode = DomCheckboxNode(peer("input", "birch-checkbox"))
    override fun radioButton(): BirchRadioButtonNode = DomRadioButtonNode(peer("input", "birch-radio"))
    override fun spacer(): BirchSpacerNode = DomSpacerNode(peer("div", "birch-spacer"))
    override fun dialog(): BirchDialogNode = DomDialogNode(peer("dialog", "birch-dialog"))
    override fun bottomSheet(): BirchBottomSheetNode = DomBottomSheetNode(peer("dialog", "birch-bottom-sheet"))
    override fun popup(): BirchPopupNode = DomPopupNode(peer("div", "birch-popup"))
    override fun host(): BirchHostNode = DomHostNode(
        peer = peer("div", "birch-host"),
        slotRegistry = slotRegistry,
        useShadowSlotProjection = useShadowSlotProjection,
    )
}

/**
 * Creates a [WidgetFactory] bound to an embedded DOM [hostElement] (marked
 * with `.birch-root.birch-embedded`), suitable for linked subcompositions.
 */
public fun createEmbeddedDomWidgetFactory(hostElement: HTMLElement): WidgetFactory =
    DomWidgetFactory(embedded = true).apply { host = hostElement }
