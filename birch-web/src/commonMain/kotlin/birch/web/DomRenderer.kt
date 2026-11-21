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
import birch.core.alignOf
import birch.core.growWeight
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.FontFamily
import birch.core.ui.FontWeight
import birch.core.ui.GrowElement
import birch.core.ui.Modifier
import birch.core.ui.PaddingElement
import birch.core.ui.SafeAreaElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.TextStyle
import birch.core.ui.elements
import birch.core.ui.horizontalRank
import birch.core.ui.verticalRank
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * DOM renderer shared by js(IR) and wasmJs: kotlinx-browser exposes the same
 * `org.w3c.dom` surface on both targets, so the whole renderer is written once.
 */
internal class DomPeer(val el: HTMLElement) {

    /** Inline properties this peer last wrote; lets syncs clear what the current state no longer declares, and skip no-op writes. */
    private val applied = mutableMapOf<String, String>()

    internal fun set(prop: String, value: String) {
        if (applied[prop] == value) return
        applied[prop] = value
        el.style.setProperty(prop, value)
    }

    internal fun clear(prop: String) {
        if (applied.remove(prop) == null) return
        el.style.removeProperty(prop)
    }

    fun applyStyle(spec: StyleSpec) {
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
        spec.foreground?.let { set("color", cssColor(it)) } ?: clear("color")
        spec.cornerRadius?.let { set("border-radius", "${it.value}px") } ?: clear("border-radius")
        val borderWidth = spec.borderWidth?.takeIf { it.value > 0f }
        if (borderWidth != null) {
            set("border", "${borderWidth.value}px solid ${cssColor(spec.borderColor ?: Color.Transparent)}")
        } else {
            clear("border")
        }
        spec.opacity?.let { set("opacity", it.toString()) } ?: clear("opacity")
        spec.textStyle?.let { applyTextStyle(it) }
            ?: run {
                clear("font-size"); clear("font-weight"); clear("font-family")
                clear("text-align"); clear("line-height")
            }
    }

    internal fun applyTextStyle(ts: TextStyle) {
        if (ts.fontSize.isSpecified) set("font-size", "${ts.fontSize.value}px") else clear("font-size")
        ts.fontWeight?.let { set("font-weight", cssFontWeight(it).toString()) } ?: clear("font-weight")
        ts.fontFamily?.let { set("font-family", cssFontFamily(it)) } ?: clear("font-family")
        ts.textAlign?.let { set("text-align", it.name.lowercase()) } ?: clear("text-align")
        if (ts.lineHeight.isSpecified) set("line-height", "${ts.lineHeight.value}px") else clear("line-height")
        // ts.color participates in the same "color" slot as style.foreground
        // (cleared/overwritten by applyStyle on the next pass).
        ts.color?.let { set("color", cssColor(it)) }
    }

    fun applyModifier(modifier: Modifier) {
        var hasScale = false
        var hasGrow = false
        var hasSize = false
        var hasPadding = false
        for (element in modifier.elements()) {
            when (element) {
                is PaddingElement -> {
                    set(
                        "padding",
                        "${element.padding.top.value}px ${element.padding.right.value}px " +
                            "${element.padding.bottom.value}px ${element.padding.left.value}px",
                    )
                    hasPadding = true
                }
                is SizeElement -> {
                    if (element.width.isSpecified) set("width", "${element.width.value}px")
                    if (element.height.isSpecified) set("height", "${element.height.value}px")
                    hasSize = true
                }
                // Flex items default to `min-width/height: auto`, which refuses to
                // shrink below their content. A growing child must be able to take
                // exactly its share (and a growing scroll viewport must be able to
                // be shorter than its content), matching the other renderers.
                is GrowElement -> {
                    set("flex-grow", element.weight.toString())
                    set("min-width", "0")
                    set("min-height", "0")
                    hasGrow = true
                }
                // Standalone `scale` (not `transform`) so it composes with the
                // centering translate that Box overlay placement writes into
                // `transform` on the same element.
                is ScaleElement -> {
                    set("scale", "${element.scaleX} ${element.scaleY}")
                    hasScale = true
                }
                // System safe areas via CSS environment variables; the page must
                // declare `viewport-fit=cover` (injected by startBirchWeb) for the
                // browser to actually draw under the cutout.
                is SafeAreaElement -> {
                    set(
                        "padding",
                        "env(safe-area-inset-top) env(safe-area-inset-right) " +
                            "env(safe-area-inset-bottom) env(safe-area-inset-left)",
                    )
                    hasPadding = true
                }
            }
        }
        // Clear properties a previous composition may have written.
        if (!hasScale) clear("scale")
        if (!hasGrow) {
            clear("flex-grow")
            clear("min-width")
            clear("min-height")
            // Compose never shrinks children to fit an overflowing container —
            // they overflow. Only grow children (min-size 0, e.g. a scroll
            // viewport) may be compressed by flex; everything else keeps its
            // natural/explicit size.
            set("flex-shrink", "0")
        } else {
            clear("flex-shrink")
        }
        if (!hasSize) {
            clear("width")
            clear("height")
        }
        if (!hasPadding) clear("padding")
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
    val effectiveAlignment = (arrangement as? Arrangement.SpacedBy)?.alignment ?: alignment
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
        peer.applyStackPlacement(vertical = true, arrangement, alignment)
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
        peer.applyStackPlacement(vertical = false, arrangement, alignment)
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
        peer.applyStackPlacement(vertical = true, arrangement, alignment)
        // The viewport scrolls when content outgrows the node's own height.
        peer.set("overflow-y", "auto")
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
            val childAnchor = child.alignOf() ?: anchor
            val fills = child.growWeight() > 0f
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
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    // Child placement (anchor vs grow-stretch) depends on the child's modifier,
    // which is written AFTER the child is inserted — re-sync on child updates.
    override fun onChildUpdated(child: BirchNode) = sync()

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
