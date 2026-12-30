package dev.babananick.birch.layout.flex

import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchContainerNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchOverlayNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchStackNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.alignOf
import dev.babananick.birch.core.growWeight
import dev.babananick.birch.core.layout.BirchLayoutResult
import dev.babananick.birch.core.layout.BirchMeasurable
import dev.babananick.birch.core.layout.BirchPlaceable
import dev.babananick.birch.core.layout.BirchPlacementScope
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutSize
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.PaddingElement
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.ScaleElement
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.ui.horizontalRank
import dev.babananick.birch.core.ui.verticalRank
import dev.babananick.birch.core.widgets.TextFieldDefaults

/**
 * Axis-aligned layout rectangle in logical pixels (renderer-agnostic).
 */
public data class LayoutRect(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
) {
    public fun contains(px: Float, py: Float): Boolean =
        px >= x && px < x + width && py >= y && py < y + height

    public companion object {
        public val Zero: LayoutRect = LayoutRect(0f, 0f, 0f, 0f)
    }
}

/**
 * Resolved structural insets extracted from [PaddingElement] modifiers.
 */
public data class LayoutInsets(
    public val left: Float = 0f,
    public val top: Float = 0f,
    public val right: Float = 0f,
    public val bottom: Float = 0f,
) {
    public val horizontal: Float get() = left + right
    public val vertical: Float get() = top + bottom
}

/**
 * Summary of structural layout directives carried on a [Modifier].
 */
public data class ModifierLayoutSpec(
    public val padding: LayoutInsets,
    public val width: Float?,
    public val height: Float?,
    public val grow: Float,
)

/**
 * Extracts cumulative padding, explicit size overrides, and grow weight from [Modifier].
 */
public fun Modifier.toLayoutSpec(): ModifierLayoutSpec = toLayoutSpec(isRtl = false)

public fun Modifier.toLayoutSpec(isRtl: Boolean): ModifierLayoutSpec =
    resolve().toLayoutSpec(isRtl = isRtl)

internal fun ResolvedModifier.toLayoutSpec(isRtl: Boolean = false): ModifierLayoutSpec = ModifierLayoutSpec(
    padding = LayoutInsets(
        left = resolvedLeft(isRtl = isRtl),
        top = resolvedTop,
        right = resolvedRight(isRtl = isRtl),
        bottom = resolvedBottom,
    ),
    width = if (width.isSpecified) width.value else null,
    height = if (height.isSpecified) height.value else null,
    grow = growWeight,
)

/**
 * Returns the effective visual [ScaleElement] on a [BirchNode], or `null` if unscaled.
 */
public fun BirchNode.scaleElement(): ScaleElement? = resolvedModifier.scale

private data class CustomPlacement(
    val child: BirchNode,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

private data class MeasureKey(
    val node: BirchNode,
    val budgetWidth: Float,
    val budgetHeight: Float,
)

private fun Float.safeNonNegative(): Float = if (isFinite() && this > 0f) this else 0f

private fun Float.safeFinite(): Float = if (isFinite()) this else 0f

private fun Float.safePositiveSum(addend: Float): Float {
    val sum = this.safeNonNegative() + addend.safeNonNegative()
    return if (sum.isFinite()) sum else Float.MAX_VALUE
}

private inline fun forEachFlowLine(
    children: List<BirchNode>,
    skipOverlays: Boolean,
    horizontal: Boolean,
    maxMain: Float,
    mainGap: Float,
    sizeAt: (child: BirchNode, index: Int) -> LayoutSize,
    onLine: (startIndex: Int, endIndexExclusive: Int, mainSize: Float, crossSize: Float) -> Unit,
) {
    val finiteMaxMain = maxMain.isFinite() && maxMain > 0f
    var lineStart = 0
    var lineItemCount = 0
    var lineMain = 0f
    var lineCross = 0f
    for (index in children.indices) {
        val child = children[index]
        if (skipOverlays && child is BirchOverlayNode) continue
        val size = sizeAt(child, index)
        val childMain = (if (horizontal) size.width else size.height).safeNonNegative()
        val childCross = (if (horizontal) size.height else size.width).safeNonNegative()
        if (lineItemCount > 0) {
            val needed = lineMain + mainGap + childMain
            if (finiteMaxMain && needed > maxMain) {
                onLine(lineStart, index, lineMain, lineCross)
                lineStart = index
                lineItemCount = 0
                lineMain = 0f
                lineCross = 0f
            }
        }
        if (lineItemCount == 0) {
            lineStart = index
            lineMain = childMain
            lineCross = childCross
        } else {
            lineMain = lineMain.safePositiveSum(mainGap).safePositiveSum(childMain)
            if (childCross > lineCross) lineCross = childCross
        }
        lineItemCount++
    }
    if (lineItemCount > 0) onLine(lineStart, children.size, lineMain, lineCross)
}

/**
 * Platform measurement adapter consumed by [FlexLiteLayoutEngine].
 */
public interface LayoutMeasurer {
    /** Measures a [BirchTextNode]'s intrinsic content size (without modifier padding). */
    public fun measureText(node: BirchTextNode): LayoutSize = LayoutSize.Zero

    /** Measures a [BirchTextNode]'s content size wrapped to [maxWidth]. */
    public fun measureText(node: BirchTextNode, maxWidth: Float): LayoutSize = measureText(node)

    /**
     * Optional outer-size override for native-managed widgets (for example GTK's
     * `GtkLabel`, `GtkButton`, and `GtkEntry`) whose CSS padding/border/chrome are measured
     * directly by the toolkit. Explicit `Modifier.width`/`height` still win over
     * the returned dimensions. Returning `null` uses [FlexLiteLayoutEngine]'s
     * built-in intrinsic measurement + modifier padding.
     */
    public fun measureNativeOuter(node: BirchNode): LayoutSize? = null

    /** Optional width-constrained outer-size override for native-managed widgets. */
    public fun measureNativeOuter(node: BirchNode, maxWidth: Float): LayoutSize? = measureNativeOuter(node)

    /** Whether [node] resolves logical horizontal insets in right-to-left order. */
    public fun isRtl(node: BirchNode): Boolean = false
}

private fun LayoutMeasurer.layoutSpec(node: BirchNode): ModifierLayoutSpec =
    node.resolvedModifier.toLayoutSpec(isRtl = isRtl(node))

/**
 * Output of a [FlexLiteLayoutEngine] pass.
 */
public data class LayoutResult(
    public val bounds: Map<BirchNode, LayoutRect>,
    public val scrollContentHeights: Map<BirchScrollNode, Float>,
) {
    public fun rectOf(node: BirchNode): LayoutRect = bounds[node] ?: LayoutRect.Zero

    public fun contentHeightOf(node: BirchScrollNode): Float = scrollContentHeights[node] ?: 0f
}

/**
 * Shared two-phase flex-lite layout engine used by desktop renderers (`birch-gtk`)
 * and preview tooling.
 *
 * Phase 1 computes memoized outer sizes bottom-up via [LayoutMeasurer].
 * Phase 2 places children top-down along stacks (`Column`, `Row`), overlays (`Box`),
 * unbounded scroll viewports (`ScrollableColumn`), and native/custom buttons.
 */
public class FlexLiteLayoutEngine(
    private val buttonPaddingH: Float = 16f,
    private val buttonPaddingV: Float = 10f,
    private val emptyButtonWidth: Float = 96f,
    private val emptyButtonHeight: Float = 36f,
    private val switchWidth: Float = 44f,
    private val switchHeight: Float = 24f,
    private val checkboxSize: Float = 20f,
    private val radioButtonSize: Float = 20f,
) {
    /**
     * Runs a full layout pass of [root] inside `(0, 0, width, height)`.
     */
    public fun layout(
        root: BirchNode,
        width: Float,
        height: Float,
        measurer: LayoutMeasurer,
    ): LayoutResult = layoutSubtree(
        node = root,
        bounds = LayoutRect(0f, 0f, width.safeNonNegative(), height.safeNonNegative()),
        measurer = measurer,
    )

    /**
     * Runs a layout pass for [node] within [bounds].
     */
    public fun layoutSubtree(
        node: BirchNode,
        bounds: LayoutRect,
        measurer: LayoutMeasurer,
    ): LayoutResult {
        val safeBounds = LayoutRect(
            x = bounds.x.safeFinite(),
            y = bounds.y.safeFinite(),
            width = bounds.width.safeNonNegative(),
            height = bounds.height.safeNonNegative(),
        )
        val pass = Pass(measurer)
        pass.layoutNode(node, safeBounds)
        return LayoutResult(pass.bounds, pass.scrollContentHeights)
    }

    /**
     * Measures [node]'s preferred outer size (including padding and explicit size modifiers).
     */
    public fun measureOuterSize(node: BirchNode, measurer: LayoutMeasurer): LayoutSize =
        Pass(measurer).outerSize(node)

    /**
     * Measures [node]'s preferred outer size constrained by [maxWidth] and [maxHeight],
     * allowing wrapping containers (`FlowRow`/`FlowColumn`) and text to compute wrapped extent.
     */
    public fun measureOuterSize(
        node: BirchNode,
        measurer: LayoutMeasurer,
        maxWidth: Float = Float.POSITIVE_INFINITY,
        maxHeight: Float = Float.POSITIVE_INFINITY,
    ): LayoutSize = Pass(measurer).outerSize(node, maxWidth, maxHeight)

    /**
     * Measures an overlay's preferred outer surface dimensions from its children,
     * [BirchOverlayNode.modifier] padding, and explicit size modifiers, clamped to
     * optional [maxWidth] and [maxHeight].
     */
    public fun measureOverlayContent(
        overlay: BirchOverlayNode,
        measurer: LayoutMeasurer,
        maxWidth: Float = Float.POSITIVE_INFINITY,
        maxHeight: Float = Float.POSITIVE_INFINITY,
    ): LayoutSize {
        val spec = measurer.layoutSpec(overlay)
        val padH = spec.padding.horizontal.safeNonNegative()
        val padV = spec.padding.vertical.safeNonNegative()
        val budgetW = spec.width?.safeNonNegative()
            ?: if (maxWidth.isFinite() && maxWidth >= 0f) maxWidth else Float.POSITIVE_INFINITY
        val budgetH = spec.height?.safeNonNegative()
            ?: if (maxHeight.isFinite() && maxHeight >= 0f) maxHeight else Float.POSITIVE_INFINITY
        val innerMaxW = if (budgetW.isFinite()) (budgetW - padH).safeNonNegative() else Float.POSITIVE_INFINITY
        val innerMaxH = if (budgetH.isFinite()) (budgetH - padV).safeNonNegative() else Float.POSITIVE_INFINITY
        val pass = Pass(measurer)
        val contentSize = pass.measureOverlayIntrinsic(overlay, innerMaxW, innerMaxH)
        val rawW = spec.width?.safeNonNegative() ?: contentSize.width.safePositiveSum(padH)
        val rawH = spec.height?.safeNonNegative() ?: contentSize.height.safePositiveSum(padV)
        val clampedW = if (maxWidth.isFinite() && maxWidth >= 0f) minOf(rawW, maxWidth) else rawW
        val clampedH = if (maxHeight.isFinite() && maxHeight >= 0f) minOf(rawH, maxHeight) else rawH
        return LayoutSize(clampedW, clampedH)
    }

    /**
     * Lays out [overlay] and its descendants inside [surfaceBounds] as a vertical
     * flow container respecting [BirchOverlayNode.modifier] padding.
     */
    public fun layoutOverlayContent(
        overlay: BirchOverlayNode,
        surfaceBounds: LayoutRect,
        measurer: LayoutMeasurer,
    ): LayoutResult {
        val safeBounds = LayoutRect(
            x = surfaceBounds.x.safeFinite(),
            y = surfaceBounds.y.safeFinite(),
            width = surfaceBounds.width.safeNonNegative(),
            height = surfaceBounds.height.safeNonNegative(),
        )
        val pass = Pass(measurer)
        pass.layoutOverlayRoot(overlay, safeBounds)
        return LayoutResult(pass.bounds, pass.scrollContentHeights)
    }

    private inner class Pass(private val measurer: LayoutMeasurer) {
        private val measuredSizes = HashMap<MeasureKey, LayoutSize>()
        val bounds = HashMap<BirchNode, LayoutRect>()
        val scrollContentHeights = HashMap<BirchScrollNode, Float>()

        fun outerSize(
            node: BirchNode,
            maxWidth: Float = Float.POSITIVE_INFINITY,
            maxHeight: Float = Float.POSITIVE_INFINITY,
        ): LayoutSize {
            val spec = measurer.layoutSpec(node)
            val explicitW = spec.width?.safeNonNegative()
            val explicitH = spec.height?.safeNonNegative()
            val padH = spec.padding.horizontal.safeNonNegative()
            val padV = spec.padding.vertical.safeNonNegative()
            val budgetW = explicitW ?: if (maxWidth.isFinite()) maxWidth.safeNonNegative() else Float.POSITIVE_INFINITY
            val budgetH = explicitH ?: if (maxHeight.isFinite()) maxHeight.safeNonNegative() else Float.POSITIVE_INFINITY
            val key = MeasureKey(node, budgetW, budgetH)
            measuredSizes[key]?.let { return it }
            val nativeSize = if (budgetW.isFinite() && budgetW > 0f) {
                measurer.measureNativeOuter(node, budgetW)
            } else {
                measurer.measureNativeOuter(node)
            }
            val resolved = if (nativeSize != null) {
                LayoutSize(
                    width = explicitW ?: nativeSize.width.safeNonNegative(),
                    height = explicitH ?: nativeSize.height.safeNonNegative(),
                )
            } else if (node is BirchTextFieldNode) {
                val lines = if (node.singleLine) 1 else node.minLines.coerceIn(1, node.maxLines.coerceAtLeast(1))
                val lineHeight = node.textStyle.lineHeight.value.safeNonNegative().takeIf { it > 0f }?.toDouble()
                    ?: node.textStyle.fontSize.value.safeNonNegative().takeIf { it > 0f }?.let { it * 1.25 }
                    ?: 20.0
                val height = (lineHeight * lines + padV).coerceAtMost(Float.MAX_VALUE.toDouble()).toFloat()
                LayoutSize(
                    width = explicitW ?: minOf(TextFieldDefaults.MinWidth.value, budgetW),
                    height = explicitH ?: minOf(height, budgetH),
                )
            } else {
                val innerMaxW = if (budgetW.isFinite()) (budgetW - padH).safeNonNegative() else Float.POSITIVE_INFINITY
                val innerMaxH = if (budgetH.isFinite()) (budgetH - padV).safeNonNegative() else Float.POSITIVE_INFINITY
                val intrinsic = intrinsicSize(node, innerMaxW, innerMaxH)
                LayoutSize(
                    width = explicitW ?: intrinsic.width.safeNonNegative().safePositiveSum(padH),
                    height = explicitH ?: intrinsic.height.safeNonNegative().safePositiveSum(padV),
                )
            }
            measuredSizes[key] = resolved
            return resolved
        }

        private fun intrinsicSize(
            node: BirchNode,
            maxWidth: Float = Float.POSITIVE_INFINITY,
            maxHeight: Float = Float.POSITIVE_INFINITY,
        ): LayoutSize = when (node) {
            is BirchLayoutNode -> runCustomPolicy(
                node = node,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                collectPlacements = false,
            ).let { LayoutSize(it.width.safeNonNegative(), it.height.safeNonNegative()) }
            is BirchTextNode -> if (maxWidth.isFinite() && maxWidth > 0f) {
                measurer.measureText(node, maxWidth)
            } else {
                measurer.measureText(node)
            }
            is BirchButtonNode -> measureButtonIntrinsic(node)
            is BirchSwitchNode -> LayoutSize(switchWidth, switchHeight)
            is BirchCheckboxNode -> LayoutSize(checkboxSize, checkboxSize)
            is BirchRadioButtonNode -> LayoutSize(radioButtonSize, radioButtonSize)
            is BirchFlowColumnNode -> measureFlowIntrinsic(
                container = node,
                horizontal = false,
                maxMain = maxHeight,
            )
            is BirchFlowRowNode -> measureFlowIntrinsic(
                container = node,
                horizontal = true,
                maxMain = maxWidth,
            )
            is BirchColumnNode, is BirchScrollNode -> measureStackIntrinsic(
                children = node.children,
                gap = gapOf(node.arrangement),
                vertical = true,
                maxCross = maxWidth,
            )
            is BirchRowNode -> measureStackIntrinsic(
                children = node.children,
                gap = gapOf(node.arrangement),
                vertical = false,
                maxCross = maxHeight,
            )
            is BirchBoxNode -> {
                var w = 0f
                var h = 0f
                for (child in node.children) {
                    if (child is BirchOverlayNode) continue
                    val m = outerSize(child, maxWidth, maxHeight)
                    if (m.width > w) w = m.width
                    if (m.height > h) h = m.height
                }
                LayoutSize(w, h)
            }
            is BirchOverlayNode -> LayoutSize.Zero
            is BirchLazyListNode -> LayoutSize.Zero
            is BirchLazySlotNode -> measureStackIntrinsic(
                children = node.children,
                gap = 0f,
                vertical = node.orientation == Orientation.Vertical,
                maxCross = if (node.orientation == Orientation.Vertical) maxWidth else maxHeight,
            )
            else -> LayoutSize.Zero
        }

        fun measureOverlayIntrinsic(
            overlay: BirchOverlayNode,
            maxWidth: Float = Float.POSITIVE_INFINITY,
            maxHeight: Float = Float.POSITIVE_INFINITY,
        ): LayoutSize = measureStackIntrinsic(
            children = overlay.children,
            gap = 0f,
            vertical = true,
            maxCross = maxWidth,
        )

        fun layoutOverlayRoot(overlay: BirchOverlayNode, rect: LayoutRect) {
            bounds[overlay] = rect
            layoutLinear(overlay, rect, vertical = true)
        }

        private fun measureFlowIntrinsic(
            container: BirchContainerNode,
            horizontal: Boolean,
            maxMain: Float,
        ): LayoutSize {
            val arrangement = (container as? BirchStackNode)?.arrangement ?: Arrangement.Start
            val mainGap = gapOf(arrangement)
            val lineGap = when (container) {
                is BirchFlowRowNode -> container.crossAxisSpacing.value.safeNonNegative()
                is BirchFlowColumnNode -> container.crossAxisSpacing.value.safeNonNegative()
                else -> 0f
            }
            val finiteMaxMain = maxMain.isFinite() && maxMain > 0f
            var maxLineMain = 0f
            var totalCross = 0f
            var lineCount = 0
            forEachFlowLine(
                children = container.children,
                skipOverlays = true,
                horizontal = horizontal,
                maxMain = maxMain,
                mainGap = mainGap,
                sizeAt = { child, _ ->
                    if (finiteMaxMain) {
                        if (horizontal) outerSize(child, maxWidth = maxMain) else outerSize(child, maxHeight = maxMain)
                    } else {
                        outerSize(child)
                    }
                },
            ) { _, _, mainSize, crossSize ->
                if (mainSize > maxLineMain) maxLineMain = mainSize
                if (lineCount > 0) totalCross = totalCross.safePositiveSum(lineGap)
                totalCross = totalCross.safePositiveSum(crossSize)
                lineCount++
            }
            val usedMain = if (lineCount > 1 && finiteMaxMain) maxOf(maxLineMain, maxMain) else maxLineMain
            return if (horizontal) LayoutSize(usedMain, totalCross) else LayoutSize(totalCross, usedMain)
        }

        private fun measureButtonIntrinsic(button: BirchButtonNode): LayoutSize {
            val flowChildren = button.children.filter { it !is BirchOverlayNode }
            if (flowChildren.isEmpty()) {
                return LayoutSize(emptyButtonWidth, emptyButtonHeight)
            }
            var w = 0f
            var h = 0f
            for (child in flowChildren) {
                val m = outerSize(child)
                w += m.width
                if (m.height > h) h = m.height
            }
            return LayoutSize(w + buttonPaddingH * 2f, h + buttonPaddingV * 2f)
        }

        private fun measureStackIntrinsic(
            children: List<BirchNode>,
            gap: Float,
            vertical: Boolean,
            maxCross: Float = Float.POSITIVE_INFINITY,
        ): LayoutSize {
            val safeGap = gap.safeNonNegative()
            val finiteCross = maxCross.isFinite()
            var w = 0f
            var h = 0f
            var first = true
            for (child in children) {
                if (child is BirchOverlayNode) continue
                val m = if (finiteCross) {
                    if (vertical) outerSize(child, maxWidth = maxCross)
                    else outerSize(child, maxHeight = maxCross)
                } else {
                    outerSize(child)
                }
                val cw = m.width.safeNonNegative()
                val ch = m.height.safeNonNegative()
                if (vertical) {
                    if (cw > w) w = cw
                    if (!first) h = h.safePositiveSum(safeGap)
                    h = h.safePositiveSum(ch)
                } else {
                    if (!first) w = w.safePositiveSum(safeGap)
                    w = w.safePositiveSum(cw)
                    if (ch > h) h = ch
                }
                first = false
            }
            return LayoutSize(w, h)
        }

        fun layoutNode(node: BirchNode, rect: LayoutRect) {
            bounds[node] = rect
            when (node) {
                is BirchOverlayNode -> bounds[node] = LayoutRect.Zero
                is BirchLayoutNode -> layoutCustom(node, rect)
                is BirchFlowColumnNode -> layoutFlow(node, rect, horizontal = false)
                is BirchFlowRowNode -> layoutFlow(node, rect, horizontal = true)
                is BirchColumnNode -> layoutLinear(node, rect, vertical = true)
                is BirchRowNode -> layoutLinear(node, rect, vertical = false)
                is BirchLazySlotNode -> layoutLinear(node, rect, vertical = node.orientation == Orientation.Vertical)
                is BirchLazyListNode -> Unit // Renderer lays out virtualized active slots inside bounds[node].
                is BirchRootNode -> layoutLinear(node, rect, vertical = true)
                is BirchScrollNode -> layoutScroll(node, rect)
                is BirchBoxNode -> layoutOverlay(node, rect)
                is BirchButtonNode -> {
                    // When a native widget owns button layout (e.g., GtkButton), skip placing children.
                    if (measurer.measureNativeOuter(node) == null) {
                        layoutButton(node, rect)
                    }
                }
                else -> Unit
            }
        }

        private fun layoutButton(button: BirchButtonNode, rect: LayoutRect) {
            val pad = measurer.layoutSpec(button).padding
            val inner = LayoutRect(
                x = rect.x + pad.left + buttonPaddingH,
                y = rect.y + pad.top + buttonPaddingV,
                width = (rect.width - pad.horizontal - buttonPaddingH * 2f).coerceAtLeast(0f),
                height = (rect.height - pad.vertical - buttonPaddingV * 2f).coerceAtLeast(0f),
            )
            if (button.children.isEmpty()) return
            if (button.children.size == 1) {
                val child = button.children[0]
                val size = outerSize(child)
                val w = minOf(size.width, inner.width)
                val h = minOf(size.height, inner.height)
                layoutNode(
                    child,
                    LayoutRect(
                        x = inner.x + (inner.width - w) / 2f,
                        y = inner.y + (inner.height - h) / 2f,
                        width = w,
                        height = h,
                    ),
                )
                return
            }
            val sizes = button.children.map { outerSize(it) }
            val totalWidth = sizes.sumOf { it.width.toDouble() }.toFloat()
            var cursor = inner.x + ((inner.width - totalWidth) / 2f).coerceAtLeast(0f)
            button.children.forEachIndexed { index, child ->
                val size = sizes[index]
                val w = minOf(size.width, (inner.x + inner.width - cursor).coerceAtLeast(0f))
                val h = minOf(size.height, inner.height)
                layoutNode(
                    child,
                    LayoutRect(
                        x = cursor,
                        y = inner.y + (inner.height - h) / 2f,
                        width = w,
                        height = h,
                    ),
                )
                cursor += w
            }
        }

        private fun layoutLinear(container: BirchContainerNode, rect: LayoutRect, vertical: Boolean) {
            val rawPad = measurer.layoutSpec(container).padding
            val padL = rawPad.left.safeNonNegative()
            val padT = rawPad.top.safeNonNegative()
            val padH = rawPad.horizontal.safeNonNegative()
            val padV = rawPad.vertical.safeNonNegative()
            val inner = LayoutRect(
                x = rect.x.safeFinite() + padL,
                y = rect.y.safeFinite() + padT,
                width = (rect.width.safeNonNegative() - padH).safeNonNegative(),
                height = (rect.height.safeNonNegative() - padV).safeNonNegative(),
            )
            val children = mutableListOf<BirchNode>()
            for (c in container.children) {
                if (c is BirchOverlayNode) {
                    bounds[c] = LayoutRect.Zero
                } else {
                    children += c
                }
            }
            if (children.isEmpty()) return

            val arrangement = (container as? BirchStackNode)?.arrangement ?: Arrangement.Start
            val alignment = (container as? BirchStackNode)?.effectiveAlignment ?: Alignment.Fill
            val mainAxis = if (vertical) inner.height else inner.width
            val crossAxis = if (vertical) inner.width else inner.height
            val sizes = children.map { child ->
                if (vertical) outerSize(child, maxWidth = inner.width)
                else outerSize(child, maxHeight = inner.height)
            }

            val grown: List<LayoutSize> = run {
                val totalGrow = children.sumOf { it.growWeight().safeNonNegative().toDouble() }.toFloat()
                if (totalGrow <= 0f || !totalGrow.isFinite()) return@run sizes
                val gap = gapOf(arrangement)
                val fixedExtent = children.mapIndexed { index, child -> child to sizes[index] }
                    .filter { (child, _) -> child.growWeight().safeNonNegative() <= 0f }
                    .sumOf { (_, size) -> (if (vertical) size.height else size.width).safeNonNegative().toDouble() }
                    .toFloat() + gap * (children.size - 1)
                val remaining = (mainAxis - fixedExtent).safeNonNegative()
                children.mapIndexed { index, child ->
                    val grow = child.growWeight().safeNonNegative()
                    if (grow > 0f) {
                        val share = (remaining * (grow / totalGrow)).safeNonNegative()
                        if (vertical) sizes[index].copy(height = share)
                        else sizes[index].copy(width = share)
                    } else sizes[index]
                }
            }

            val usedTotal = grown.sumOf { (if (vertical) it.height else it.width).safeNonNegative().toDouble() }.toFloat()
            val freeForArrangement = (mainAxis - usedTotal).safeNonNegative()
            val n = children.size
            val (offset, gap) = when (arrangement) {
                is Arrangement.SpacedBy -> 0f to arrangement.space.value.safeNonNegative()
                is Arrangement.Start -> 0f to 0f
                is Arrangement.End -> freeForArrangement to 0f
                is Arrangement.Center -> freeForArrangement / 2f to 0f
                is Arrangement.SpaceBetween ->
                    if (n > 1) 0f to freeForArrangement / (n - 1) else 0f to 0f
                is Arrangement.SpaceAround -> freeForArrangement / (2f * n) to freeForArrangement / n
                is Arrangement.SpaceEvenly -> freeForArrangement / (n + 1) to freeForArrangement / (n + 1)
            }

            var cursor = (if (vertical) inner.y else inner.x) + offset
            children.forEachIndexed { index, child ->
                val main = (if (vertical) grown[index].height else grown[index].width).safeNonNegative()
                val cross = (if (vertical) grown[index].width else grown[index].height).safeNonNegative()
                val crossSize = clampFlowCross(child, if (alignment == Alignment.Fill) crossAxis else cross, crossAxis)
                val crossOffset = when (alignment) {
                    Alignment.Fill, Alignment.Start -> 0f
                    Alignment.Center -> (crossAxis - cross) / 2f
                    Alignment.End -> crossAxis - cross
                }
                val childRect = if (vertical) {
                    LayoutRect(inner.x + crossOffset, cursor, crossSize, main)
                } else {
                    LayoutRect(cursor, inner.y + crossOffset, main, crossSize)
                }
                layoutNode(child, childRect)
                cursor += main + gap
            }
        }


        /** Measures a [BirchLayoutNode] under explicit outer bounds (subtracting its padding). */
        private fun measureCustomForBounds(
            node: BirchLayoutNode,
            outerMaxWidth: Float,
            outerMaxHeight: Float,
        ): LayoutSize {
            val spec = measurer.layoutSpec(node)
            val padH = spec.padding.horizontal.safeNonNegative()
            val padV = spec.padding.vertical.safeNonNegative()
            val explicitW = spec.width?.safeNonNegative()
            val explicitH = spec.height?.safeNonNegative()
            val maxContentW = when {
                explicitW != null -> (explicitW - padH).safeNonNegative()
                outerMaxWidth == Float.POSITIVE_INFINITY -> Float.POSITIVE_INFINITY
                else -> (outerMaxWidth.safeNonNegative() - padH).safeNonNegative()
            }
            val maxContentH = when {
                explicitH != null -> (explicitH - padV).safeNonNegative()
                outerMaxHeight == Float.POSITIVE_INFINITY -> Float.POSITIVE_INFINITY
                else -> (outerMaxHeight.safeNonNegative() - padV).safeNonNegative()
            }
            val result = runCustomPolicy(
                node = node,
                maxWidth = maxContentW,
                maxHeight = maxContentH,
                collectPlacements = false,
            )
            return LayoutSize(
                width = explicitW ?: result.width.safeNonNegative().safePositiveSum(padH),
                height = explicitH ?: result.height.safeNonNegative().safePositiveSum(padV),
            )
        }

        private fun zeroSubtreeBounds(node: BirchNode) {
            bounds[node] = LayoutRect.Zero
            for (child in node.children) {
                zeroSubtreeBounds(child)
            }
        }

        /** Custom layout: run policy with bounds, then place children. */
        private fun layoutCustom(node: BirchLayoutNode, rect: LayoutRect) {
            val rawPad = measurer.layoutSpec(node).padding
            val padL = rawPad.left.safeNonNegative()
            val padT = rawPad.top.safeNonNegative()
            val padH = rawPad.horizontal.safeNonNegative()
            val padV = rawPad.vertical.safeNonNegative()
            val inner = LayoutRect(
                x = rect.x.safeFinite() + padL,
                y = rect.y.safeFinite() + padT,
                width = (rect.width.safeNonNegative() - padH).safeNonNegative(),
                height = (rect.height.safeNonNegative() - padV).safeNonNegative(),
            )

            val placements = mutableListOf<CustomPlacement>()
            runCustomPolicy(
                node = node,
                maxWidth = inner.width,
                maxHeight = inner.height,
                collectPlacements = true,
                placements = placements,
            )

            val placedChildren = HashSet<BirchNode>(placements.size)
            for (placement in placements) {
                placedChildren.add(placement.child)
                layoutNode(
                    placement.child,
                    LayoutRect(
                        x = inner.x + placement.x.safeFinite(),
                        y = inner.y + placement.y.safeFinite(),
                        width = placement.width.safeNonNegative(),
                        height = placement.height.safeNonNegative(),
                    ),
                )
            }
            for (child in node.children) {
                if (child !in placedChildren) {
                    zeroSubtreeBounds(child)
                }
            }
        }

        private fun runCustomPolicy(
            node: BirchLayoutNode,
            maxWidth: Float,
            maxHeight: Float,
            collectPlacements: Boolean,
            placements: MutableList<CustomPlacement>? = null,
        ): BirchLayoutResult {
            val children = mutableListOf<BirchNode>()
            for (c in node.children) {
                if (c is BirchOverlayNode) {
                    bounds[c] = LayoutRect.Zero
                } else {
                    children += c
                }
            }

            val measurables = children.map { child ->
                val intrinsic = outerSize(child).let { LayoutSize(it.width.safeNonNegative(), it.height.safeNonNegative()) }
                BirchMeasurable(
                    node = child,
                    intrinsicSize = intrinsic,
                    measureBlock = { constraints ->
                        val w = constraints.constrainWidth(intrinsic.width)
                        val h = constraints.constrainHeight(intrinsic.height)
                        BirchPlaceable(
                            width = w,
                            height = h,
                            placeBlock = { px, py, pw, ph ->
                                if (collectPlacements && placements != null) {
                                    placements += CustomPlacement(child, px, py, pw, ph)
                                }
                            },
                        )
                    },
                )
            }

            val constraints = LayoutConstraints(
                minWidth = 0f,
                maxWidth = maxWidth,
                minHeight = 0f,
                maxHeight = maxHeight,
            )

            val result = node.layoutPolicy.measure(measurables, constraints)

            if (collectPlacements && placements != null) {
                val scope = BirchPlacementScope()
                scope.width = result.width
                scope.height = result.height
                result.placement.invoke(scope)
            }

            return result
        }
        /**
         * Flow layout: children pack along the main axis into lines; when the next
         * child would outgrow the inner main extent a new line starts. Lines stack
         * on the cross axis separated by [BirchFlowRowNode.crossAxisSpacing] /
         * [BirchFlowColumnNode.crossAxisSpacing]; items are spaced by
         * [Arrangement.SpacedBy] gap (other arrangements pack at start) and align
         * within each line per [BirchStackNode.alignment]
         * ([Alignment.Fill] behaves as [Alignment.Start]; no cross stretching).
         * Overlay children are excluded.
         */
        private fun layoutFlow(container: BirchContainerNode, rect: LayoutRect, horizontal: Boolean) {
            val rawPad = measurer.layoutSpec(container).padding
            val padL = rawPad.left.safeNonNegative()
            val padT = rawPad.top.safeNonNegative()
            val padH = rawPad.horizontal.safeNonNegative()
            val padV = rawPad.vertical.safeNonNegative()
            val inner = LayoutRect(
                x = rect.x.safeFinite() + padL,
                y = rect.y.safeFinite() + padT,
                width = (rect.width.safeNonNegative() - padH).safeNonNegative(),
                height = (rect.height.safeNonNegative() - padV).safeNonNegative(),
            )
            val children = mutableListOf<BirchNode>()
            for (c in container.children) {
                if (c is BirchOverlayNode) {
                    bounds[c] = LayoutRect.Zero
                } else {
                    children += c
                }
            }
            if (children.isEmpty()) return

            val stackNode = container as? BirchStackNode
            val arrangement = stackNode?.arrangement ?: Arrangement.Start
            val alignment = stackNode?.effectiveAlignment ?: Alignment.Start
            val mainGap = gapOf(arrangement)
            val lineGap = when (container) {
                is BirchFlowRowNode -> container.crossAxisSpacing.value.safeNonNegative()
                is BirchFlowColumnNode -> container.crossAxisSpacing.value.safeNonNegative()
                else -> 0f
            }
            val mainAxis = if (horizontal) inner.width else inner.height
            val sizes = children.map { child ->
                if (mainAxis.isFinite() && mainAxis > 0f) {
                    if (horizontal) outerSize(child, maxWidth = mainAxis)
                    else outerSize(child, maxHeight = mainAxis)
                } else {
                    outerSize(child)
                }
            }

            // Pack children into lines; a child always keeps at least its own slot.
            var lineCursor = if (horizontal) inner.y else inner.x
            forEachFlowLine(
                children = children,
                skipOverlays = false,
                horizontal = horizontal,
                maxMain = mainAxis,
                mainGap = mainGap,
                sizeAt = { _, index -> sizes[index] },
            ) { startIndex, endExclusive, _, lineCross ->
                var mainCursor = if (horizontal) inner.x else inner.y
                for (index in startIndex until endExclusive) {
                    val child = children[index]
                    val main = (if (horizontal) sizes[index].width else sizes[index].height).safeNonNegative()
                    val cross = (if (horizontal) sizes[index].height else sizes[index].width).safeNonNegative()
                    val crossOffset = when (alignment) {
                        Alignment.Fill, Alignment.Start -> 0f
                        Alignment.Center -> (lineCross - cross) / 2f
                        Alignment.End -> lineCross - cross
                    }
                    val childRect = if (horizontal) {
                        LayoutRect(mainCursor.safeFinite(), (lineCursor + crossOffset).safeFinite(), main, cross)
                    } else {
                        LayoutRect((lineCursor + crossOffset).safeFinite(), mainCursor.safeFinite(), cross, main)
                    }
                    layoutNode(child, childRect)
                    mainCursor = mainCursor.safePositiveSum(main).safePositiveSum(mainGap)
                }
                lineCursor = lineCursor.safePositiveSum(lineCross).safePositiveSum(lineGap)
            }
        }

        private fun layoutScroll(node: BirchScrollNode, rect: LayoutRect) {
            val rawPad = measurer.layoutSpec(node).padding
            val padL = rawPad.left.safeNonNegative()
            val padT = rawPad.top.safeNonNegative()
            val padH = rawPad.horizontal.safeNonNegative()
            val padV = rawPad.vertical.safeNonNegative()
            val inner = LayoutRect(
                x = rect.x.safeFinite() + padL,
                y = rect.y.safeFinite() + padT,
                width = (rect.width.safeNonNegative() - padH).safeNonNegative(),
                height = (rect.height.safeNonNegative() - padV).safeNonNegative(),
            )
            val alignment = node.effectiveAlignment
            val gap = gapOf(node.arrangement)
            var cursor = inner.y
            var first = true
            for (child in node.children) {
                if (child is BirchOverlayNode) {
                    bounds[child] = LayoutRect.Zero
                    continue
                }
                val size = if (child is BirchLayoutNode) {
                    measureCustomForBounds(child, inner.width, Float.POSITIVE_INFINITY)
                } else {
                    outerSize(child, maxWidth = inner.width)
                }
                if (!first) cursor += gap
                first = false
                val crossSize = clampFlowCross(child, if (alignment == Alignment.Fill) inner.width else size.width, inner.width)
                val crossOffset = when (alignment) {
                    Alignment.Fill, Alignment.Start -> 0f
                    Alignment.Center -> (inner.width - size.width) / 2f
                    Alignment.End -> inner.width - size.width
                }
                layoutNode(child, LayoutRect(inner.x + crossOffset, cursor, crossSize, size.height))
                cursor += size.height
            }
            scrollContentHeights[node] = (cursor - inner.y).safeNonNegative()
        }

        private fun layoutOverlay(box: BirchBoxNode, rect: LayoutRect) {
            val rawPad = measurer.layoutSpec(box).padding
            val padL = rawPad.left.safeNonNegative()
            val padT = rawPad.top.safeNonNegative()
            val padH = rawPad.horizontal.safeNonNegative()
            val padV = rawPad.vertical.safeNonNegative()
            val inner = LayoutRect(
                x = rect.x.safeFinite() + padL,
                y = rect.y.safeFinite() + padT,
                width = (rect.width.safeNonNegative() - padH).safeNonNegative(),
                height = (rect.height.safeNonNegative() - padV).safeNonNegative(),
            )
            val anchor = box.alignment
            for (child in box.children) {
                if (child is BirchOverlayNode) {
                    bounds[child] = LayoutRect.Zero
                    continue
                }
                val fills = child.growWeight() > 0f
                val size = outerSize(child, maxWidth = inner.width, maxHeight = inner.height)
                val width = if (fills) inner.width else size.width
                val height = if (fills) inner.height else size.height
                val childAnchor = child.alignOf() ?: anchor
                val x = when (childAnchor.horizontalRank) {
                    0 -> inner.x
                    1 -> inner.x + (inner.width - width) / 2f
                    else -> inner.x + (inner.width - width)
                }
                val y = when (childAnchor.verticalRank) {
                    0 -> inner.y
                    1 -> inner.y + (inner.height - height) / 2f
                    else -> inner.y + (inner.height - height)
                }
                layoutNode(child, LayoutRect(x, y, width, height))
            }
        }
    }

    /**
     * Flow containers wrap rather than overflow: a [BirchFlowRowNode] /
     * [BirchFlowColumnNode] child never exceeds the available cross-axis space.
     */
    private fun clampFlowCross(child: BirchNode, value: Float, available: Float): Float =
        if (child is BirchFlowRowNode || child is BirchFlowColumnNode) {
            value.safeNonNegative().coerceAtMost(available.safeNonNegative())
        } else {
            value
        }

    private fun gapOf(arrangement: Arrangement): Float =
        ((arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f).safeNonNegative()
}
