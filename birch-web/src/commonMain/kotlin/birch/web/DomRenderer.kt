package birch.web

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchNode
import birch.core.BirchRowNode
import birch.core.BirchRootNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.AlignElement
import birch.core.ui.FontFamily
import birch.core.ui.FontWeight
import birch.core.ui.GrowElement
import birch.core.ui.Modifier
import birch.core.ui.PaddingElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.TextStyle
import birch.core.ui.elements
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * DOM renderer shared by js(IR) and wasmJs: kotlinx-browser exposes the same
 * `org.w3c.dom` surface on both targets, so the whole renderer is written once.
 */
internal class DomPeer(val el: HTMLElement) {
    fun applyStyle(spec: StyleSpec) {
        when (val bg = spec.background) {
            is Paint.Glass -> {
                el.style.setProperty("backdrop-filter", "blur(16px) saturate(1.4)")
                el.style.setProperty("background", "rgba(255, 255, 255, 0.22)")
            }
            else -> bg?.let { el.style.setProperty("background", cssPaint(it)) }
        }
        spec.foreground?.let { el.style.setProperty("color", cssColor(it)) }
        spec.cornerRadius?.let { el.style.setProperty("border-radius", "${it.value}px") }
        spec.borderWidth?.let {
            el.style.setProperty(
                "border",
                "${it.value}px solid ${cssColor(spec.borderColor ?: Color.Transparent)}",
            )
        }
        spec.opacity?.let { el.style.setProperty("opacity", it.toString()) }
        spec.textStyle?.let { applyTextStyle(it) }
    }

    fun applyTextStyle(ts: TextStyle) {
        if (ts.fontSize.isSpecified) el.style.setProperty("font-size", "${ts.fontSize.value}px")
        ts.fontWeight?.let { el.style.setProperty("font-weight", cssFontWeight(it).toString()) }
        ts.fontFamily?.let { el.style.setProperty("font-family", cssFontFamily(it)) }
        ts.textAlign?.let { el.style.setProperty("text-align", it.name.lowercase()) }
        if (ts.lineHeight.isSpecified) el.style.setProperty("line-height", "${ts.lineHeight.value}px")
        ts.color?.let { el.style.setProperty("color", cssColor(it)) }
    }

    fun applyModifier(modifier: Modifier) {
        var hasScale = false
        var hasGrow = false
        for (element in modifier.elements()) {
            when (element) {
                is PaddingElement -> el.style.setProperty(
                    "padding",
                    "${element.padding.top.value}px ${element.padding.right.value}px " +
                        "${element.padding.bottom.value}px ${element.padding.left.value}px",
                )
                is SizeElement -> {
                    if (element.width.isSpecified) el.style.setProperty("width", "${element.width.value}px")
                    if (element.height.isSpecified) el.style.setProperty("height", "${element.height.value}px")
                }
                // Flex items default to `min-width/height: auto`, which refuses to
                // shrink below their content. A growing child must be able to take
                // exactly its share (and a growing scroll viewport must be able to
                // be shorter than its content), matching the other renderers.
                is GrowElement -> {
                    el.style.setProperty("flex-grow", element.weight.toString())
                    el.style.setProperty("min-width", "0")
                    el.style.setProperty("min-height", "0")
                    hasGrow = true
                }
                // Standalone `scale` (not `transform`) so it composes with the
                // centering translate that Box overlay placement writes into
                // `transform` on the same element.
                is ScaleElement -> {
                    el.style.setProperty("scale", "${element.scaleX} ${element.scaleY}")
                    hasScale = true
                }
            }
        }
        // Clear properties a previous composition may have written.
        if (!hasScale) el.style.removeProperty("scale")
        if (!hasGrow) {
            el.style.removeProperty("flex-grow")
            el.style.removeProperty("min-width")
            el.style.removeProperty("min-height")
        }
    }
}

internal fun cssColor(c: Color): String =
    "rgba(${(c.red * 255).roundToInt()}, ${(c.green * 255).roundToInt()}, ${(c.blue * 255).roundToInt()}, ${c.alpha})"

internal fun cssPaint(paint: Paint): String = when (paint) {
    is Paint.Solid -> cssColor(paint.color)
    is Paint.Gradient ->
        "linear-gradient(${paint.angleDegrees}deg, " + paint.colors.joinToString(", ") { cssColor(it) } + ")"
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

internal fun modifierOf(node: BirchNode): Modifier = when (node) {
    is BirchBoxNode -> node.modifier
    is BirchColumnNode -> node.modifier
    is BirchScrollNode -> node.modifier
    is BirchRowNode -> node.modifier
    is BirchTextNode -> node.modifier
    is BirchButtonNode -> node.modifier
    is BirchSpacerNode -> node.modifier
    else -> Modifier
}

/** Per-child overlay anchor ([birch.core.widgets.BoxScope.align]); null = use the Box's default. */
internal fun alignOf(node: BirchNode): Alignment2D? =
    modifierOf(node).elements().filterIsInstance<AlignElement>().firstOrNull()?.alignment

internal fun growOf(node: BirchNode): Float =
    modifierOf(node).elements().filterIsInstance<GrowElement>().firstOrNull()?.weight ?: 0f

/**
 * Flex placement for Row/Column, written on the container element: direction,
 * justified main-axis arrangement and cross-axis alignment. [Arrangement.spacedBy]
 * maps to the CSS `gap` property; the free-space modes map to `justify-content`.
 */
internal fun applyStackPlacement(
    el: HTMLElement,
    vertical: Boolean,
    arrangement: Arrangement,
    alignment: Alignment,
) {
    // SpacedBy can carry a cross-axis alignment override; the container's own
    // alignment wins otherwise.
    val effectiveAlignment = (arrangement as? Arrangement.SpacedBy)?.alignment ?: alignment
    el.style.setProperty("display", "flex")
    el.style.setProperty("flex-direction", if (vertical) "column" else "row")
    el.style.setProperty(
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
    el.style.setProperty(
        "align-items",
        when (effectiveAlignment) {
            Alignment.Fill -> "stretch"
            Alignment.Start -> "flex-start"
            Alignment.Center -> "center"
            Alignment.End -> "flex-end"
        },
    )
    if (arrangement is Arrangement.SpacedBy) {
        el.style.setProperty("gap", "${arrangement.space.value}px")
    } else {
        el.style.removeProperty("gap")
    }
}

/**
 * Removes overlay placement a Box may have written on an element earlier, so a
 * child that moves into a Row/Column/Scroll participates in normal flex flow.
 * Box placement is a single-cell grid now (older builds used absolute insets).
 */
internal fun resetChildPlacement(el: HTMLElement) {
    el.style.removeProperty("position")
    el.style.removeProperty("left")
    el.style.removeProperty("right")
    el.style.removeProperty("top")
    el.style.removeProperty("bottom")
    el.style.removeProperty("transform")
    el.style.removeProperty("translate")
    el.style.removeProperty("grid-area")
    el.style.removeProperty("justify-self")
    el.style.removeProperty("align-self")
}

/** 0 = pack at start, 1 = center, 2 = pack at end (per side of [Alignment2D]). */
private fun Alignment2D.horizontalRank(): Int = when (this) {
    Alignment2D.TopStart, Alignment2D.CenterStart, Alignment2D.BottomStart -> 0
    Alignment2D.TopCenter, Alignment2D.Center, Alignment2D.BottomCenter -> 1
    Alignment2D.TopEnd, Alignment2D.CenterEnd, Alignment2D.BottomEnd -> 2
}

private fun Alignment2D.verticalRank(): Int = when (this) {
    Alignment2D.TopStart, Alignment2D.TopCenter, Alignment2D.TopEnd -> 0
    Alignment2D.CenterStart, Alignment2D.Center, Alignment2D.CenterEnd -> 1
    Alignment2D.BottomStart, Alignment2D.BottomCenter, Alignment2D.BottomEnd -> 2
}

internal class DomRootNode(peer: DomPeer) : BirchRootNode(), DomWidgetNode {
    override val el: HTMLElement = peer.el

    override fun onChildInserted(index: Int, child: BirchNode) =
        insertChildElement(el, index, (child as DomWidgetNode).el)

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomColumnNode(private val peer: DomPeer) : BirchColumnNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        applyStackPlacement(el, vertical = true, arrangement, alignment)
        for (childEl in childElements(el)) resetChildPlacement(childEl)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        // A child previously under a Box may carry stale absolute placement.
        resetChildPlacement((child as DomWidgetNode).el)
        insertChildElement(el, index, (child as DomWidgetNode).el)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomRowNode(private val peer: DomPeer) : BirchRowNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        applyStackPlacement(el, vertical = false, arrangement, alignment)
        for (childEl in childElements(el)) resetChildPlacement(childEl)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        resetChildPlacement((child as DomWidgetNode).el)
        insertChildElement(el, index, (child as DomWidgetNode).el)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomScrollNode(private val peer: DomPeer) : BirchScrollNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        applyStackPlacement(el, vertical = true, arrangement, alignment)
        // The viewport scrolls when content outgrows the node's own height.
        el.style.setProperty("overflow-y", "auto")
        for (childEl in childElements(el)) resetChildPlacement(childEl)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        // A child previously under a Box may carry stale absolute placement.
        resetChildPlacement((child as DomWidgetNode).el)
        insertChildElement(el, index, (child as DomWidgetNode).el)
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomBoxNode(private val peer: DomPeer) : BirchBoxNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        // Overlay semantics as a single-cell grid: every child is placed in the
        // same cell, so children overlap while still contributing to the Box's
        // intrinsic size. Absolutely positioned children would collapse an
        // auto-sized Box to 0x0 (Box-wrapped transitions then let the following
        // content overlap them). Per-child AlignElement / Box alignment maps to
        // justify-self / align-self; grow children stretch to fill the cell.
        // Placement is rewritten on every sync so a child that later moves into a
        // Row/Column is cleaned up by that container's `resetChildPlacement`.
        el.style.setProperty("display", "grid")
        el.style.setProperty("grid-template-columns", "minmax(0, 1fr)")
        el.style.setProperty("grid-template-rows", "minmax(0, 1fr)")
        val anchor = alignment
        for (child in children) {
            val ce = (child as DomWidgetNode).el
            ce.style.setProperty("grid-area", "1 / 1")
            // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
            val childAnchor = alignOf(child) ?: anchor
            val fills = growOf(child) > 0f
            ce.style.setProperty(
                "justify-self",
                if (fills) "stretch" else when (childAnchor.horizontalRank()) {
                    0 -> "start"
                    1 -> "center"
                    else -> "end"
                },
            )
            ce.style.setProperty(
                "align-self",
                if (fills) "stretch" else when (childAnchor.verticalRank()) {
                    0 -> "start"
                    1 -> "center"
                    else -> "end"
                },
            )
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        insertChildElement(el, index, (child as DomWidgetNode).el)
        sync()   // rewrites anchor placement for every child, including the new one
    }

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomTextNode(private val peer: DomPeer) : BirchTextNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        peer.applyTextStyle(textStyle)
        el.textContent = text
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
}

internal class DomButtonNode(private val peer: DomPeer) : BirchButtonNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    init {
        el.setAttribute("type", "button")
        el.addEventListener("click", { if (enabled) onClick() })
    }

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
        if (enabled) el.removeAttribute("disabled") else el.setAttribute("disabled", "disabled")
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) =
        insertChildElement(el, index, (child as DomWidgetNode).el)

    override fun onChildrenRemoved(index: Int, count: Int) = removeChildElements(el, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = moveChildElements(el, from, to, count)
}

internal class DomSpacerNode(private val peer: DomPeer) : BirchSpacerNode(), DomWidgetNode {
    override val el: HTMLElement get() = peer.el

    private fun sync() {
        peer.applyStyle(style)
        peer.applyModifier(modifier)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
}

internal class DomWidgetFactory : WidgetFactory {
    internal lateinit var host: HTMLElement

    override fun root(): BirchRootNode {
        host.classList.add("birch-root")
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
    override fun text(): BirchTextNode = DomTextNode(peer("div", "birch-text"))
    override fun button(): BirchButtonNode = DomButtonNode(peer("button", "birch-button"))
    override fun spacer(): BirchSpacerNode = DomSpacerNode(peer("div", "birch-spacer"))
}
