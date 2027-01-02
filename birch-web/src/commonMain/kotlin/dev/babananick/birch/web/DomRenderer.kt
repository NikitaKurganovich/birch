package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.layout.BirchMeasurable
import dev.babananick.birch.core.layout.BirchPlaceable
import dev.babananick.birch.core.layout.BirchPlacementScope
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontFamily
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
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.roundToInt

private const val LAYOUT_AFFECTING_MASK: Int =
    BirchPropFlags.MODIFIER or BirchPropFlags.STYLE or BirchPropFlags.TEXT or
        BirchPropFlags.TEXT_STYLE or BirchPropFlags.LAYOUT or BirchPropFlags.IMAGE or
        BirchPropFlags.HOST_SPEC or BirchPropFlags.LAZY

internal val BirchNode.domPeer: DomPeer get() = peer as DomPeer
internal val BirchNode.domPeerOrNull: DomPeer? get() = peer as? DomPeer
internal val BirchNode.domEl: HTMLElement get() = (peer as DomPeer).el

/**
 * Unified DOM peer shared by js(IR) and wasmJs. Handles all standard widget kinds
 * (`Root`, `Box`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `Scroll`, `Text`,
 * `Button`, `Switch`, `Checkbox`, `RadioButton`, `Spacer`) directly via granular
 * [BirchPropFlags] masks, with 4 small subclasses ([DomLayoutPeer], [DomImagePeer],
 * [DomOverlayPeer], [DomHostPeer]) for stateful specialized widgets.
 */
internal open class DomPeer(
    val el: HTMLElement,
    protected val postApplyQueue: DomPostApplyQueue? = null,
    private val resetOnInsert: Boolean = true,
) : BirchPeer {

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
    private var lastBoxAlignment: Alignment2D? = null

    /** Direct `Layout` children for O(1) sibling relayout notification without scanning containers. */
    private var layoutChildren: MutableList<BirchNode>? = null

    // Interactive listener state (used only by Button / Switch / Checkbox / RadioButton).
    private var interactiveOwner: BirchNode? = null
    private var primaryListener: ((Event) -> Unit)? = null
    private var secondaryListener: ((Event) -> Unit)? = null
    private var listenersAttached: Boolean = false
    private var interactiveDisposed: Boolean = false
    private var lastEnabled: Boolean? = null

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
            set("flex-grow", resolved.growWeight.toString())
            set("min-width", "0")
            set("min-height", "0")
            clear("flex-shrink")
        } else {
            clear("flex-grow")
            clear("min-width")
            clear("min-height")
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

    private fun notifyLayoutSiblings(changedChild: BirchNode? = null) {
        val layouts = layoutChildren ?: return
        for (i in layouts.indices) {
            val layout = layouts[i]
            if (layout !== changedChild) (layout.peer as? DomLayoutPeer)?.scheduleRelayout(layout)
        }
    }

    private fun syncBoxChildPlacement(boxNode: BirchNode, child: BirchNode) {
        if (child.kind.isOverlay) return
        val cp = child.domPeer
        val childAnchor: Alignment2D = child.resolvedModifier.alignment ?: boxNode.alignment2D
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
        cp.set("grid-area", "1 / 1")
        cp.set("justify-self", justifySelf)
        cp.set("align-self", alignSelf)
    }

    private fun ensureInteractiveListeners(node: BirchNode) {
        if (interactiveDisposed) return
        interactiveOwner = node
        if (listenersAttached) return
        when (node.kind) {
            BirchNodeKind.Button -> {
                val onClick: (Event) -> Unit = {
                    val owner = interactiveOwner
                    if (!interactiveDisposed && owner != null && owner.enabled) {
                        owner.onClick?.invoke()
                    }
                }
                primaryListener = onClick
                listenersAttached = true
                el.addEventListener("click", onClick)
            }
            BirchNodeKind.Switch, BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                val input = el as HTMLInputElement
                val isRadio = node.kind == BirchNodeKind.RadioButton
                val onClick: (Event) -> Unit = { event ->
                    event.preventDefault()
                    val owner = interactiveOwner
                    if (!interactiveDisposed && owner != null && owner.enabled) {
                        if (isRadio) owner.onClick?.invoke() else owner.onCheckedChange?.invoke(!owner.checked)
                    }
                }
                val onChange: (Event) -> Unit = {
                    val owner = interactiveOwner
                    if (!interactiveDisposed && owner != null && input.checked != owner.checked) {
                        val next = input.checked
                        input.checked = owner.checked
                        if (owner.enabled) {
                            if (isRadio) owner.onClick?.invoke() else owner.onCheckedChange?.invoke(next)
                        }
                    }
                }
                primaryListener = onClick
                secondaryListener = onChange
                listenersAttached = true
                input.addEventListener("click", onClick)
                input.addEventListener("change", onChange)
            }
            else -> Unit
        }
    }

    private fun detachInteractiveListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        primaryListener?.let { el.removeEventListener("click", it) }
        secondaryListener?.let { el.removeEventListener("change", it) }
    }

    private fun syncKind(node: BirchNode, changedMask: Int) {
        if (interactiveDisposed) return
        if (changedMask == BirchPropFlags.CALLBACK) return

        when (node.kind) {
            BirchNodeKind.Text -> {
                if (changedMask == BirchPropFlags.TEXT) {
                    if (el.textContent != node.text) el.textContent = node.text
                    return
                }
                if (changedMask and (BirchPropFlags.STYLE or BirchPropFlags.TEXT_STYLE) != 0) {
                    applyStyle(node.style, textStyleOverride = node.textStyle)
                }
                if (changedMask and BirchPropFlags.MODIFIER != 0) {
                    applyModifier(node.resolvedModifier)
                }
                if (changedMask and BirchPropFlags.TEXT != 0 && el.textContent != node.text) {
                    el.textContent = node.text
                }
            }
            BirchNodeKind.Spacer -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
            }
            BirchNodeKind.Button -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
                if (changedMask and BirchPropFlags.ENABLED != 0 && lastEnabled != node.enabled) {
                    lastEnabled = node.enabled
                    if (node.enabled) el.removeAttribute("disabled") else el.setAttribute("disabled", "disabled")
                }
            }
            BirchNodeKind.Switch, BirchNodeKind.Checkbox, BirchNodeKind.RadioButton -> {
                val input = el as HTMLInputElement
                if (changedMask and BirchPropFlags.STYLE != 0) {
                    applyStyle(node.style)
                    val isSwitch = node.kind == BirchNodeKind.Switch
                    val fg = node.style.foreground
                    if (fg != null) {
                        val css = cssColor(fg)
                        set("accent-color", css)
                        if (isSwitch) set("--_birch-switch-accent", css)
                    } else {
                        clear("accent-color")
                        if (isSwitch) clear("--_birch-switch-accent")
                    }
                }
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
                if (changedMask and BirchPropFlags.CHECKED != 0) input.checked = node.checked
                if (changedMask and BirchPropFlags.ENABLED != 0) input.disabled = !node.enabled
            }
            BirchNodeKind.Box -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
                if (changedMask == BirchPropFlags.ALL) {
                    set("display", "grid")
                    set("grid-template-columns", "minmax(0, 1fr)")
                    set("grid-template-rows", "minmax(0, 1fr)")
                }
                if (changedMask and BirchPropFlags.LAYOUT != 0 && lastBoxAlignment != node.alignment2D) {
                    lastBoxAlignment = node.alignment2D
                    for (child in node.children) syncBoxChildPlacement(node, child)
                }
                if (changedMask and LAYOUT_AFFECTING_MASK != 0) notifyLayoutSiblings()
            }
            BirchNodeKind.Column, BirchNodeKind.Row, BirchNodeKind.Scroll -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
                if (changedMask and BirchPropFlags.LAYOUT != 0) {
                    applyStackPlacementCached(
                        vertical = node.kind != BirchNodeKind.Row,
                        arrangement = node.arrangement,
                        alignment = node.alignment,
                    )
                }
                if (node.kind == BirchNodeKind.Scroll && changedMask == BirchPropFlags.ALL) {
                    set("overflow-y", "auto")
                }
                if (changedMask and LAYOUT_AFFECTING_MASK != 0) notifyLayoutSiblings()
            }
            BirchNodeKind.FlowRow, BirchNodeKind.FlowColumn -> {
                if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
                if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
                if (changedMask and BirchPropFlags.LAYOUT != 0) {
                    applyFlowPlacementCached(
                        vertical = node.kind == BirchNodeKind.FlowColumn,
                        arrangement = node.arrangement,
                        alignment = node.alignment,
                        crossAxisSpacing = node.crossAxisSpacing,
                    )
                }
                if (changedMask and LAYOUT_AFFECTING_MASK != 0) notifyLayoutSiblings()
            }
            else -> Unit
        }
    }

    override fun onInserted(node: BirchNode) {
        if (node.kind == BirchNodeKind.Button || node.kind.isToggle) {
            ensureInteractiveListeners(node)
        }
        syncKind(node, BirchPropFlags.ALL)
    }

    override fun onUpdated(node: BirchNode, changedMask: Int) {
        if ((node.kind == BirchNodeKind.Button || node.kind.isToggle) && interactiveOwner == null) {
            ensureInteractiveListeners(node)
        }
        syncKind(node, changedMask)
    }

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        if (resetOnInsert && parent.kind != BirchNodeKind.Box && parent.kind != BirchNodeKind.Button) {
            resetChildPlacement(child)
        }
        insertChildElement(el, index, child.domEl)
        if (parent.kind == BirchNodeKind.Box) {
            syncBoxChildPlacement(parent, child)
        }
        if (child.kind == BirchNodeKind.Layout) {
            val list = layoutChildren ?: ArrayList<BirchNode>(2).also { layoutChildren = it }
            if (child !in list) list.add(child)
        }
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(el)) {
            notifyDomSubtreeAttached(child)
        }
        notifyLayoutSiblings(changedChild = child)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        removeChildElements(el, index, count)
        layoutChildren?.let { list ->
            list.retainAll { it.parent === parent }
            if (list.isEmpty()) layoutChildren = null
        }
        notifyLayoutSiblings()
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        moveChildElements(el, from, to, count)
        notifyLayoutSiblings()
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask == BirchPropFlags.CALLBACK || changedMask == BirchPropFlags.OVERLAY_ANIM) return
        if (parent.kind == BirchNodeKind.Box && (changedMask and BirchPropFlags.MODIFIER != 0)) {
            syncBoxChildPlacement(parent, child)
        }
        if (changedMask and LAYOUT_AFFECTING_MASK != 0) {
            notifyLayoutSiblings(changedChild = child)
        }
    }

    override fun onDeactivate(node: BirchNode) {
        detachInteractiveListeners()
    }

    override fun onReuse(node: BirchNode) {
        if (node.kind == BirchNodeKind.Button || node.kind.isToggle) {
            ensureInteractiveListeners(node)
        }
    }

    override fun onRemoved(node: BirchNode) {
        if (interactiveDisposed) return
        interactiveDisposed = true
        detachInteractiveListeners()
        interactiveOwner = null
        primaryListener = null
        secondaryListener = null
        layoutChildren = null
        if (node.kind == BirchNodeKind.Button || node.kind == BirchNodeKind.RadioButton) {
            node.onClick = null
        }
        if (node.kind == BirchNodeKind.Switch || node.kind == BirchNodeKind.Checkbox) {
            node.onCheckedChange = null
        }
    }

    override fun onChangesApplied(root: BirchRootNode) {
        postApplyQueue?.flush(connectedRoot = isElementConnected(el))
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

private fun insertChildElement(parent: HTMLElement, index: Int, child: HTMLElement) {
    parent.insertBefore(child, parent.children.item(index) as? Node)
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
        parent.insertBefore(node, parent.children.item(insertAt) as? Node)
        insertAt++
    }
}

internal fun childElements(el: HTMLElement): List<HTMLElement> =
    (0 until el.children.length).mapNotNull { el.children.item(it) as? HTMLElement }

internal fun DomPeer.applyStackPlacement(
    vertical: Boolean,
    arrangement: Arrangement,
    alignment: Alignment,
) {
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
    set("justify-content", "flex-start")
    set("align-content", "flex-start")
    set("min-width", "0")
    set("min-height", "0")
    if (vertical) {
        set("max-height", "100%")
        set("gap", "${mainGap}px ${lineGap}px")
    } else {
        set("max-width", "100%")
        set("gap", "${lineGap}px ${mainGap}px")
    }
}

private val ResetPlacementProps = listOf(
    "position", "left", "right", "top", "bottom", "transform", "translate",
    "grid-area", "justify-self", "align-self",
)

internal fun resetChildPlacement(child: BirchNode) {
    val cp = child.domPeer
    val el = cp.el
    el.classList.remove("birch-unplaced")
    for (prop in ResetPlacementProps) {
        el.style.removeProperty(prop)
        cp.clearApplied(prop)
    }
    if (child.kind == BirchNodeKind.Layout) {
        cp.set("position", "relative")
    }
}

/**
 * Tracks pending post-apply DOM work (top-layer overlays, deferred foreign hosts,
 * custom layouts) so [DomPeer.onChangesApplied] runs in O(pending) instead of
 * walking the entire DOM tree on every Compose apply pass.
 */
internal class DomPostApplyQueue {
    private val pendingOverlays = LinkedHashSet<BirchNode>()
    private val pendingHosts = LinkedHashSet<BirchNode>()
    private val pendingLayouts = LinkedHashSet<BirchNode>()
    var liveSpecialNodes: Int = 0
        private set

    private val hasPending: Boolean
        get() = pendingOverlays.isNotEmpty() || pendingHosts.isNotEmpty() || pendingLayouts.isNotEmpty()

    fun registerSpecialNode() { liveSpecialNodes++ }
    fun unregisterSpecialNode() { if (liveSpecialNodes > 0) liveSpecialNodes-- }

    fun enqueueOverlay(node: BirchNode) { pendingOverlays.add(node) }
    fun removeOverlay(node: BirchNode) { pendingOverlays.remove(node) }
    fun enqueueHost(node: BirchNode) { pendingHosts.add(node) }
    fun removeHost(node: BirchNode) { pendingHosts.remove(node) }
    fun enqueueLayout(node: BirchNode) { pendingLayouts.add(node) }
    fun removeLayout(node: BirchNode) { pendingLayouts.remove(node) }

    fun flush(connectedRoot: Boolean) {
        if (!hasPending) return
        if (pendingOverlays.isNotEmpty()) {
            val overlays = pendingOverlays.toList()
            pendingOverlays.clear()
            for (overlay in overlays) {
                val peer = overlay.peer as? DomOverlayPeer ?: continue
                if (connectedRoot || isElementConnected(peer.el)) {
                    peer.syncPresentation(overlay)
                }
            }
        }
        if (pendingHosts.isNotEmpty()) {
            val hosts = pendingHosts.toList()
            pendingHosts.clear()
            for (host in hosts) {
                (host.peer as? DomHostPeer)?.ensureMountedIfDeferred(host, allowDisconnected = !connectedRoot)
            }
        }
        if (pendingLayouts.isNotEmpty()) {
            val layouts = pendingLayouts.toList()
            pendingLayouts.clear()
            if (layouts.size > 1) {
                val ordered = layouts.sortedBy { nodeDepth(it) }
                for (layout in ordered) (layout.peer as? DomLayoutPeer)?.flushRelayoutIfPending(layout)
            } else {
                val layout = layouts[0]
                (layout.peer as? DomLayoutPeer)?.flushRelayoutIfPending(layout)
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

internal fun notifyDomSubtreeAttached(node: BirchNode) {
    when (val p = node.peer) {
        is DomOverlayPeer -> p.syncPresentation(node)
        is DomHostPeer -> p.ensureMountedIfDeferred(node, allowDisconnected = false)
        is DomLayoutPeer -> p.scheduleRelayout(node)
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

/**
 * Custom-layout peer (`BirchNodeKind.Layout`). DOM children are measured intrinsic,
 * [BirchNode.layoutPolicy] runs, children are absolutely positioned inside the
 * content box, and own size comes from the policy (clamped by explicit size modifiers).
 */
internal class DomLayoutPeer(
    el: HTMLElement,
    postApplyQueue: DomPostApplyQueue? = null,
) : DomPeer(el, postApplyQueue) {
    private var ownerNode: BirchNode? = null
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

    private fun siblingElements(node: BirchNode, parentNode: BirchNode): List<HTMLElement> =
        parentNode.children.mapNotNull { sibling ->
            if (sibling === node || sibling.kind.isOverlay) return@mapNotNull null
            sibling.domPeerOrNull?.el
        }

    private fun attachResizeObservers(node: BirchNode) {
        if (disposed || deactivated) return
        ownerNode = node
        if (disconnectResizeSelf == null) {
            disconnectResizeSelf = observeElementResize(el) { ownerNode?.let { scheduleRelayout(it) } }
        }
        val parentNode = node.parent
        val parentEl = parentNode?.domPeerOrNull?.el
        if (parentEl != null && parentEl !== observedParentEl) {
            disconnectResizeParent?.invoke()
            observedParentEl = parentEl
            disconnectResizeParent = observeElementResize(parentEl) { ownerNode?.let { scheduleRelayout(it) } }
        }
        val siblings = if (parentNode != null && siblingsAffectBounds(parentNode)) {
            siblingElements(node, parentNode)
        } else {
            emptyList()
        }
        val stale = siblingDisconnects.keys.filter { it !in siblings }
        for (siblingEl in stale) siblingDisconnects.remove(siblingEl)?.invoke()
        for (siblingEl in siblings) {
            if (siblingEl !in siblingDisconnects) {
                siblingDisconnects[siblingEl] = observeElementResize(siblingEl) {
                    ownerNode?.let { scheduleRelayout(it) }
                }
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

    internal fun scheduleRelayout(node: BirchNode) {
        if (disposed || deactivated) return
        ownerNode = node
        relayoutPending = true
        postApplyQueue?.enqueueLayout(node)
        if (postApplyQueue != null && node.isApplyingChanges) return
        if (microtaskScheduled) return
        microtaskScheduled = true
        scheduleMicrotask {
            microtaskScheduled = false
            ownerNode?.let { flushRelayoutIfPending(it) }
        }
    }

    internal fun flushRelayoutIfPending(node: BirchNode) {
        if (disposed || deactivated || !relayoutPending) return
        relayoutPending = false
        postApplyQueue?.removeLayout(node)
        relayout(node)
    }

    private fun sync(node: BirchNode, changedMask: Int) {
        if (disposed) return
        if (changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
        set("position", "relative")
        attachResizeObservers(node)
        scheduleRelayout(node)
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        resetChildPlacement(child)
        insertChildElement(el, index, child.domEl)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(el)) {
            notifyDomSubtreeAttached(child)
        }
        scheduleRelayout(parent)
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {
        removeChildElements(el, index, count)
        scheduleRelayout(parent)
    }

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {
        moveChildElements(el, from, to, count)
        scheduleRelayout(parent)
    }

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {
        if (changedMask and LAYOUT_AFFECTING_MASK != 0) {
            scheduleRelayout(parent)
        }
    }

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        relayoutPending = false
        postApplyQueue?.removeLayout(node)
        detachResizeObservers()
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        attachResizeObservers(node)
        scheduleRelayout(node)
    }

    override fun onRemoved(node: BirchNode) {
        if (disposed) return
        disposed = true
        relayoutPending = false
        ownerNode = null
        postApplyQueue?.removeLayout(node)
        postApplyQueue?.unregisterSpecialNode()
        detachResizeObservers()
    }

    private fun relayout(node: BirchNode) {
        if (disposed || deactivated) return
        attachResizeObservers(node)

        val children = ArrayList<BirchNode>(node.childCount)
        for (c in node.children) {
            if (!c.kind.isOverlay) children += c
        }

        val resolved = node.resolvedModifier
        val explicitW = resolved.width.value.takeIf { resolved.hasExplicitWidth }
        val explicitH = resolved.height.value.takeIf { resolved.hasExplicitHeight }
        if (explicitW == null) clear("width")
        if (explicitH == null) clear("height")

        for (child in children) {
            val childPeer = child.domPeer
            val ce = childPeer.el
            ce.classList.remove("birch-unplaced")
            if (child.kind == BirchNodeKind.Layout) {
                childPeer.set("position", "relative")
            } else {
                ce.style.removeProperty("position")
                childPeer.clearApplied("position")
            }
            ce.style.removeProperty("left")
            ce.style.removeProperty("top")
            childPeer.clearApplied("left")
            childPeer.clearApplied("top")
            childPeer.restoreExplicitSize(child.resolvedModifier)
        }

        val pad = getComputedPadding(el)
        val padH = pad.left + pad.right
        val padV = pad.top + pad.bottom

        val parentNode = node.parent
        val parentEl = parentNode?.domPeerOrNull?.el
        var cachedParentPad: ComputedPadding? = null
        fun parentPad(): ComputedPadding =
            cachedParentPad ?: getComputedPadding(parentEl!!).also { cachedParentPad = it }
        val horizontal = resolveAxis(
            node = node,
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = false,
            scrollContentMainAxis = false,
            preferredOuter = explicitW,
            pad = padH,
            parentPadProvider = ::parentPad,
        )
        val vertical = resolveAxis(
            node = node,
            parentNode = parentNode,
            parentEl = parentEl,
            vertical = true,
            scrollContentMainAxis = parentNode?.kind == BirchNodeKind.Scroll,
            preferredOuter = explicitH,
            pad = padV,
            parentPadProvider = ::parentPad,
        )
        horizontal.fixedOuter?.let { set("width", "${it}px"); invalidateModifier() }
        vertical.fixedOuter?.let { set("height", "${it}px"); invalidateModifier() }

        val intrinsic = children.map { child ->
            val ce = child.domEl
            LayoutSize(ce.offsetWidth.toFloat(), ce.offsetHeight.toFloat())
        }

        val placements = mutableListOf<DomPlacement>()
        val measurables = children.mapIndexed { i, child ->
            val intrinsicSize = intrinsic[i]
            val childPeer = child.domPeer
            val ce = childPeer.el
            BirchMeasurable(
                node = child,
                intrinsicSize = intrinsicSize,
                measureBlock = { constraints ->
                    val measuredW = constraints.constrainWidth(intrinsicSize.width)
                    var measuredH = intrinsicSize.height
                    if (constraints.hasBoundedWidth && constraints.maxWidth < intrinsicSize.width &&
                        child.kind != BirchNodeKind.Layout
                    ) {
                        childPeer.set("width", "${measuredW}px")
                        measuredH = ce.offsetHeight.toFloat()
                        childPeer.restoreExplicitSize(child.resolvedModifier)
                    }
                    val h = constraints.constrainHeight(measuredH)
                    BirchPlaceable(
                        width = measuredW,
                        height = h,
                        placeBlock = { px, py, pw, ph ->
                            placements += DomPlacement(child, px, py, pw, ph)
                        },
                    )
                },
            )
        }

        val constraints = LayoutConstraints(
            maxWidth = horizontal.maxContent,
            maxHeight = vertical.maxContent,
        )
        val result = node.layoutPolicy.measure(measurables, constraints)
        val scope = BirchPlacementScope()
        scope.width = result.width
        scope.height = result.height
        result.placement.invoke(scope)

        val resultWidth = finiteConstraintSize(constraints.constrainWidth(result.width))
        val resultHeight = finiteConstraintSize(constraints.constrainHeight(result.height))

        val widthOuter = horizontal.fixedOuter ?: (resultWidth + padH)
        val heightOuter = vertical.fixedOuter ?: (resultHeight + padV)
        set("width", "${widthOuter}px")
        set("height", "${heightOuter}px")
        invalidateModifier()

        val leftInset = directionalLeftInset(resolved)
        val placedSet = HashSet<BirchNode>(placements.size)
        for (placement in placements) {
            placedSet.add(placement.child)
            val cp = placement.child.domPeer
            val ce = cp.el
            ce.classList.remove("birch-unplaced")
            cp.set("position", "absolute")
            ce.style.left = if (leftInset == null) "${pad.left + placement.x}px"
                else "calc(${placement.x}px + $leftInset)"
            ce.style.top = "${pad.top + placement.y}px"
            cp.set("width", "${placement.width}px")
            cp.set("height", "${placement.height}px")
            cp.invalidateModifier()
        }
        for (child in children) {
            if (child !in placedSet) {
                child.domEl.classList.add("birch-unplaced")
            }
        }
    }

    private fun finiteConstraintSize(value: Float): Float =
        if (value.isFinite() && value > 0f) value else 0f

    private data class AxisResolution(
        val maxContent: Float,
        val fixedOuter: Float?,
    )

    private fun resolveAxis(
        node: BirchNode,
        parentNode: BirchNode?,
        parentEl: HTMLElement?,
        vertical: Boolean,
        scrollContentMainAxis: Boolean,
        preferredOuter: Float?,
        pad: Float,
        parentPadProvider: () -> ComputedPadding,
    ): AxisResolution {
        if (scrollContentMainAxis) {
            return if (preferredOuter != null) {
                AxisResolution((preferredOuter - pad).coerceAtLeast(0f), preferredOuter)
            } else {
                AxisResolution(Float.POSITIVE_INFINITY, null)
            }
        }
        val available = axisAvailableOuter(node, parentNode, parentEl, vertical, parentPadProvider)
        if (preferredOuter != null) {
            val effective = available?.let { minOf(preferredOuter, it) } ?: preferredOuter
            return AxisResolution((effective - pad).coerceAtLeast(0f), effective)
        }
        val maxContent = available?.let { (it - pad).coerceAtLeast(0f) } ?: Float.POSITIVE_INFINITY
        return AxisResolution(maxContent, null)
    }

    private fun axisAvailableOuter(
        node: BirchNode,
        parentNode: BirchNode?,
        parentEl: HTMLElement?,
        vertical: Boolean,
        parentPadProvider: () -> ComputedPadding,
    ): Float? {
        if (parentNode == null || parentEl == null) return null
        if (parentNode.kind == BirchNodeKind.Scroll && vertical) return null
        if (!isAxisBounded(parentNode, vertical)) return null

        val parentPad = parentPadProvider()
        val contentExtent = (if (vertical) {
            parentEl.clientHeight.toFloat() - parentPad.top - parentPad.bottom
        } else {
            parentEl.clientWidth.toFloat() - parentPad.left - parentPad.right
        }).coerceAtLeast(0f)

        if (parentNode.kind == BirchNodeKind.Box) return contentExtent
        val mainVertical = stackMainVertical(parentNode) ?: return null
        if (vertical != mainVertical) return contentExtent
        if (parentNode.kind.isFlow) return contentExtent

        val siblings = inFlowSiblings(node, parentNode)
        val siblingExtent = measureSiblingBaseExtent(siblings, vertical)
        val gap = if (parentNode.kind.isStack) {
            (parentNode.arrangement as? Arrangement.SpacedBy)?.space?.value?.takeIf { it.isFinite() && it > 0f } ?: 0f
        } else {
            0f
        }
        return (contentExtent - siblingExtent - gap * siblings.size).coerceAtLeast(0f)
    }

    private fun siblingsAffectBounds(parentNode: BirchNode): Boolean {
        if (parentNode.kind != BirchNodeKind.Root &&
            parentNode.kind != BirchNodeKind.Column &&
            parentNode.kind != BirchNodeKind.Row
        ) {
            return false
        }
        val mainVertical = stackMainVertical(parentNode) ?: return false
        return isAxisBounded(parentNode, mainVertical)
    }

    private fun inFlowSiblings(node: BirchNode, parentNode: BirchNode): List<HTMLElement> {
        val result = ArrayList<HTMLElement>()
        for (sibling in parentNode.children) {
            if (sibling === node || sibling.kind.isOverlay) continue
            val siblingEl = sibling.domPeerOrNull?.el ?: continue
            if (siblingEl.classList.contains("birch-unplaced") || siblingEl.style.display == "none") continue
            val inlinePos = siblingEl.style.position
            if (inlinePos == "absolute" || inlinePos == "fixed") continue
            if (sibling.kind == BirchNodeKind.Host) {
                val cs = window.getComputedStyle(siblingEl)
                if (cs.display == "none" || cs.position == "absolute" || cs.position == "fixed") continue
            }
            result += siblingEl
        }
        return result
    }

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

    private fun stackMainVertical(node: BirchNode): Boolean? = when (node.kind) {
        BirchNodeKind.Root, BirchNodeKind.Column, BirchNodeKind.FlowColumn, BirchNodeKind.Scroll -> true
        BirchNodeKind.Row, BirchNodeKind.FlowRow -> false
        else -> null
    }

    private fun isAxisBounded(node: BirchNode, vertical: Boolean): Boolean {
        val nodeEl = node.domPeerOrNull?.el ?: return false
        if (node.kind == BirchNodeKind.Root) return rootAxisIsDefinite(nodeEl, vertical)
        val resolved = node.resolvedModifier
        val explicit = if (vertical) resolved.hasExplicitHeight else resolved.hasExplicitWidth
        if (explicit) return true
        val parent = node.parent ?: return false
        if (parent.domPeerOrNull == null) return false
        if (parent.kind == BirchNodeKind.Box) return isAxisBounded(parent, vertical)
        val parentMainVertical = stackMainVertical(parent) ?: return false
        if (vertical == parentMainVertical) {
            return resolved.growWeight > 0f && isAxisBounded(parent, vertical)
        }
        if (parent.kind.isFlow) return false
        val stretchedByParent = when {
            parent.kind == BirchNodeKind.Root -> true
            parent.kind.isStack -> parent.effectiveAlignment == Alignment.Fill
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
}

private data class DomPlacement(
    val child: BirchNode,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

@OptIn(ExperimentalEncodingApi::class)
internal class DomImagePeer(el: HTMLElement) : DomPeer(el) {
    private val img = el as HTMLImageElement
    private var disposed = false
    private var deactivated = false
    private val scope = CoroutineScope(Dispatchers.Main)
    private var generation = 0
    private var lastAppliedSource: ImageSource? = null
    private var lastAppliedEngine: ImageNetworkEngine? = null
    private var sourceLoaded = false
    private var pendingReloadOnReuse = false
    private var activeBlobUrl: String? = null

    init {
        img.style.setProperty("display", "block")
    }

    private fun sync(node: BirchNode, changedMask: Int) {
        if (disposed || deactivated) return
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) applyModifier(node.resolvedModifier)
        if (changedMask and BirchPropFlags.IMAGE != 0) {
            set("object-fit", objectFit(node.contentScale))
            set("max-width", "100%")
            val desc = node.contentDescription
            if (desc.isNullOrEmpty()) {
                img.setAttribute("alt", "")
                img.setAttribute("aria-hidden", "true")
            } else {
                img.setAttribute("alt", desc)
                img.removeAttribute("aria-hidden")
            }
            applySource(node, force = false)
        }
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

    private fun applySource(node: BirchNode, force: Boolean) {
        val src = node.source
        val engine = if (src is ImageSource.Remote) node.networkEngine else null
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
                val url = "data:;base64," + Base64.Default.encode(src.bytes)
                if (img.getAttribute("src") != url) img.setAttribute("src", url)
                sourceLoaded = true
            }
            is ImageSource.Remote -> {
                if (engine == null) {
                    if (img.getAttribute("src") != src.url) img.setAttribute("src", src.url)
                    sourceLoaded = true
                } else {
                    scope.launch {
                        try {
                            val bytes = engine.fetch(src.url, src.headers)
                            if (disposed || deactivated || myGen != generation) return@launch
                            val url = "data:;base64," + Base64.Default.encode(bytes)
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

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        generation++
        scope.coroutineContext.cancelChildren()
        pendingReloadOnReuse = !sourceLoaded
        releaseActiveBlob()
        img.removeAttribute("src")
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        if (pendingReloadOnReuse || img.getAttribute("src") == null) {
            applySource(node, force = true)
        }
    }

    override fun onRemoved(node: BirchNode) {
        if (disposed) return
        disposed = true
        generation++
        scope.cancel()
        releaseActiveBlob()
        img.removeAttribute("src")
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

/**
 * Unified top-layer DOM peer for `Dialog`, `BottomSheet`, and `Popup` overlays.
 * Uses `<dialog>` top-layer presentation for `Dialog`/`BottomSheet` and manual popover
 * top-layer presentation for `Popup`, with a dedicated [BirchPropFlags.OVERLAY_ANIM]
 * fast path that updates opacity/transform/scrim only during animation frames.
 */
internal class DomOverlayPeer(
    private val kind: BirchNodeKind,
    el: HTMLElement,
    postApplyQueue: DomPostApplyQueue? = null,
) : DomPeer(el, postApplyQueue) {
    private val isDialogBased: Boolean = kind != BirchNodeKind.Popup
    internal val surfaceEl: HTMLElement = (document.createElement("div") as HTMLElement).apply {
        classList.add(
            when (kind) {
                BirchNodeKind.Dialog -> "birch-dialog-surface"
                BirchNodeKind.BottomSheet -> "birch-bottom-sheet-surface"
                else -> "birch-popup-surface"
            },
        )
    }
    private val surfacePeer = DomPeer(surfaceEl)
    private var ownerNode: BirchNode? = null
    private var disposed = false
    private var deactivated = false
    private var listenersAttached = false

    private val cancelListener: (Event) -> Unit = { event ->
        event.preventDefault()
        val node = ownerNode
        if (!disposed && !deactivated && node != null && node.dismissOnEscape) {
            node.onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val backdropClickListener: (Event) -> Unit = { event ->
        val node = ownerNode
        if (!disposed && !deactivated && node != null && node.dismissOnOutsideClick && eventTargetNode(event) === el) {
            node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    private val keyDownListener: (Event) -> Unit = { event ->
        val node = ownerNode
        if (!disposed && !deactivated && node != null && node.presented && node.dismissOnEscape && isEscapeKeyEvent(event)) {
            node.onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        }
    }

    private val outsidePointerListener: (Event) -> Unit = { event ->
        val node = ownerNode
        if (!disposed && !deactivated && node != null && node.presented && node.dismissOnOutsideClick && !eventPathContains(event, surfaceEl)) {
            node.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        }
    }

    init {
        postApplyQueue?.registerSpecialNode()
        if (!isDialogBased) {
            el.setAttribute("popover", "manual")
        }
        el.appendChild(surfaceEl)
        if (isDialogBased) attachListeners()
    }

    private fun attachListeners() {
        if (listenersAttached || disposed || deactivated) return
        listenersAttached = true
        if (isDialogBased) {
            el.addEventListener("cancel", cancelListener)
            el.addEventListener("click", backdropClickListener)
        } else {
            document.addEventListener("keydown", keyDownListener)
            document.addEventListener("pointerdown", outsidePointerListener)
        }
    }

    private fun detachListeners() {
        if (!listenersAttached) return
        listenersAttached = false
        if (isDialogBased) {
            el.removeEventListener("cancel", cancelListener)
            el.removeEventListener("click", backdropClickListener)
        } else {
            document.removeEventListener("keydown", keyDownListener)
            document.removeEventListener("pointerdown", outsidePointerListener)
        }
    }

    internal fun syncPresentation(node: BirchNode) {
        if (disposed || deactivated) return
        ownerNode = node
        val shouldBeOpen = node.presented || node.animationProgress > 0f
        if (isDialogBased) {
            if (shouldBeOpen) {
                if (!isElementConnected(el)) {
                    postApplyQueue?.enqueueOverlay(node)
                    return
                }
                if (!isDialogOpen(el)) {
                    val modal = kind == BirchNodeKind.BottomSheet || node.modal
                    val opened = if (modal) showModalDialog(el) else showNonModalDialog(el)
                    if (!opened) {
                        el.setAttribute("open", "")
                        set("z-index", "2147483647")
                    } else {
                        clear("z-index")
                    }
                }
            } else if (isDialogOpen(el)) {
                closeDialog(el)
            }
        } else {
            if (shouldBeOpen) {
                if (!isElementConnected(el)) {
                    postApplyQueue?.enqueueOverlay(node)
                    return
                }
                val topLayerOk = showPopoverTopLayer(el)
                el.setAttribute("data-birch-open", "true")
                if (!topLayerOk) set("z-index", "2147483647") else clear("z-index")
                attachListeners()
            } else {
                hidePopoverTopLayer(el)
                detachListeners()
            }
        }
    }

    private fun applyScrimAndVisual(node: BirchNode, updatePointerEvents: Boolean) {
        val visual = when (kind) {
            BirchNodeKind.Dialog -> node.animation.resolveVisualTransform(
                progress = node.animationProgress,
                defaultInitialScale = 0.92f,
            )
            BirchNodeKind.BottomSheet -> node.animation.resolveVisualTransform(
                progress = node.animationProgress,
                defaultSlideYFraction = 1f,
            )
            else -> node.animation.resolveVisualTransform(
                progress = node.animationProgress,
                defaultInitialScale = 0.95f,
            )
        }
        surfacePeer.applyOverlayVisual(node.style, visual.alpha, visual.scale, visual.slideYFraction)
        when (kind) {
            BirchNodeKind.Dialog -> {
                if (node.modal) {
                    set("--_birch-scrim", resolveScrimCss(node.scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
                    if (updatePointerEvents) clear("pointer-events")
                } else {
                    set("--_birch-scrim", "transparent")
                    if (updatePointerEvents) {
                        set("pointer-events", "none")
                        surfacePeer.set("pointer-events", "auto")
                    }
                }
            }
            BirchNodeKind.BottomSheet -> {
                set("--_birch-scrim", resolveScrimCss(node.scrimColor, BirchWebRuntime.deviceTheme.value, visual.alpha))
            }
            else -> {
                val sc = node.scrimColor
                if (sc != null) {
                    set("background", cssColor(sc.copy(alpha = (sc.alpha * visual.alpha).coerceIn(0f, 1f))))
                    if (updatePointerEvents) set("pointer-events", "auto")
                } else {
                    clear("background")
                    if (updatePointerEvents) set("pointer-events", "none")
                }
            }
        }
    }

    private fun sync(node: BirchNode, changedMask: Int) {
        if (disposed || deactivated) return
        ownerNode = node
        if (changedMask == BirchPropFlags.CALLBACK) return
        if (changedMask == BirchPropFlags.OVERLAY_ANIM) {
            applyScrimAndVisual(node, updatePointerEvents = false)
            syncPresentation(node)
            return
        }
        if (changedMask and BirchPropFlags.STYLE != 0) surfacePeer.applyStyle(node.style)
        if (changedMask and (BirchPropFlags.MODIFIER or BirchPropFlags.OVERLAY_CONFIG) != 0) {
            surfacePeer.applyModifier(node.resolvedModifier)
            if (kind == BirchNodeKind.BottomSheet) {
                when (node.detent) {
                    BottomSheetDetent.FitContent -> Unit
                    BottomSheetDetent.Half -> { surfacePeer.set("height", "50vh"); surfacePeer.invalidateModifier() }
                    BottomSheetDetent.Expanded -> { surfacePeer.set("height", "90vh"); surfacePeer.invalidateModifier() }
                }
            }
        }
        if (changedMask and BirchPropFlags.OVERLAY_CONFIG != 0 || changedMask == BirchPropFlags.ALL) {
            when (kind) {
                BirchNodeKind.Dialog -> surfacePeer.applyOverlayAlignment(node.alignment2D)
                BirchNodeKind.BottomSheet -> {
                    surfacePeer.set("grid-area", "1 / 1")
                    surfacePeer.set("justify-self", "center")
                    surfacePeer.set("align-self", "end")
                }
                else -> {
                    val ox = if (node.offsetX.isSpecified && node.offsetX.value.isFinite()) node.offsetX.value else 0f
                    val oy = if (node.offsetY.isSpecified && node.offsetY.value.isFinite()) node.offsetY.value else 0f
                    surfacePeer.applyOverlayAlignment(node.alignment2D, ox, oy)
                }
            }
        }
        applyScrimAndVisual(node, updatePointerEvents = true)
        syncPresentation(node)
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {
        resetChildPlacement(child)
        insertChildElement(surfaceEl, index, child.domEl)
        if ((postApplyQueue == null || postApplyQueue.liveSpecialNodes > 0) && isElementConnected(surfaceEl)) {
            notifyDomSubtreeAttached(child)
        }
    }

    override fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) =
        removeChildElements(surfaceEl, index, count)

    override fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) =
        moveChildElements(surfaceEl, from, to, count)

    override fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) = Unit

    override fun onDeactivate(node: BirchNode) {
        deactivated = true
        postApplyQueue?.removeOverlay(node)
        detachListeners()
        if (isDialogBased) closeDialog(el) else hidePopoverTopLayer(el)
    }

    override fun onReuse(node: BirchNode) {
        deactivated = false
        ownerNode = node
        if (isDialogBased) attachListeners()
        syncPresentation(node)
    }

    override fun onRemoved(node: BirchNode) {
        if (disposed) return
        disposed = true
        ownerNode = null
        postApplyQueue?.removeOverlay(node)
        postApplyQueue?.unregisterSpecialNode()
        detachListeners()
        if (isDialogBased) closeDialog(el) else hidePopoverTopLayer(el)
        node.onDismissRequest = null
    }
}

internal class DomWidgetFactory(
    private val embedded: Boolean = false,
    private val sizingClass: String? = null,
    private val slotRegistry: WebSlotRegistry? = null,
    private val useShadowSlotProjection: Boolean = false,
) : WidgetFactory {
    internal lateinit var host: HTMLElement
    private val postApplyQueue = DomPostApplyQueue()

    override fun createRoot(): BirchRootNode {
        ensureDirectionalPaddingStyles(host)
        host.classList.add("birch-root")
        if (embedded) host.classList.add("birch-embedded")
        if (sizingClass != null) host.classList.add(sizingClass)
        return BirchRootNode(peer = DomPeer(host, postApplyQueue, resetOnInsert = false))
    }

    override fun createLazyList(): BirchLazyListNode =
        DomLazyListNode(DomPeer(createElement("div", "birch-lazy-list"), postApplyQueue), postApplyQueue)

    override fun createPeer(kind: BirchNodeKind): BirchPeer = when (kind) {
        BirchNodeKind.Root -> DomPeer(host, postApplyQueue, resetOnInsert = false)
        BirchNodeKind.Box -> DomPeer(createElement("div", "birch-box"), postApplyQueue, resetOnInsert = false)
        BirchNodeKind.Column -> DomPeer(createElement("div", "birch-column"), postApplyQueue)
        BirchNodeKind.Row -> DomPeer(createElement("div", "birch-row"), postApplyQueue)
        BirchNodeKind.FlowRow -> DomPeer(createElement("div", "birch-flow-row", "birch-row"), postApplyQueue)
        BirchNodeKind.FlowColumn -> DomPeer(createElement("div", "birch-flow-column", "birch-column"), postApplyQueue)
        BirchNodeKind.Scroll -> DomPeer(createElement("div", "birch-scroll", "birch-column"), postApplyQueue)
        BirchNodeKind.Layout -> DomLayoutPeer(createElement("div", "birch-layout"), postApplyQueue)
        BirchNodeKind.Text -> DomPeer(createElement("div", "birch-text"))
        BirchNodeKind.Spacer -> DomPeer(createElement("div", "birch-spacer"))
        BirchNodeKind.Button -> {
            val btn = createElement("button", "birch-button")
            btn.setAttribute("type", "button")
            DomPeer(btn, postApplyQueue, resetOnInsert = false)
        }
        BirchNodeKind.Switch -> {
            val input = createElement("input", "birch-switch") as HTMLInputElement
            input.type = "checkbox"
            input.setAttribute("switch", "")
            input.setAttribute("role", "switch")
            if (supportsNativeHtmlSwitch()) input.classList.add("birch-switch-native")
            DomPeer(input)
        }
        BirchNodeKind.Checkbox -> {
            val input = createElement("input", "birch-checkbox") as HTMLInputElement
            input.type = "checkbox"
            DomPeer(input)
        }
        BirchNodeKind.RadioButton -> {
            val input = createElement("input", "birch-radio") as HTMLInputElement
            input.type = "radio"
            DomPeer(input)
        }
        BirchNodeKind.Image -> DomImagePeer(createElement("img", "birch-image"))
        BirchNodeKind.Dialog -> DomOverlayPeer(kind, createElement("dialog", "birch-dialog"), postApplyQueue)
        BirchNodeKind.BottomSheet -> DomOverlayPeer(kind, createElement("dialog", "birch-bottom-sheet"), postApplyQueue)
        BirchNodeKind.Popup -> DomOverlayPeer(kind, createElement("div", "birch-popup"), postApplyQueue)
        BirchNodeKind.Host -> DomHostPeer(
            el = createElement("div", "birch-host"),
            slotRegistry = slotRegistry,
            useShadowSlotProjection = useShadowSlotProjection,
            postApplyQueue = postApplyQueue,
        )
        BirchNodeKind.LazyList -> DomPeer(createElement("div", "birch-lazy-list"), postApplyQueue)
    }

    private fun createElement(tag: String, vararg classes: String): HTMLElement {
        val el = document.createElement(tag) as HTMLElement
        el.classList.add(*classes)
        return el
    }
}

/**
 * Creates a [WidgetFactory] bound to an embedded DOM [hostElement] (marked
 * with `.birch-root.birch-embedded`), suitable for linked subcompositions.
 */
public fun createEmbeddedDomWidgetFactory(hostElement: HTMLElement): WidgetFactory =
    DomWidgetFactory(embedded = true).apply { host = hostElement }
