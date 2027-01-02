package dev.babananick.birch.core.layout

import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.BirchNode

/**
 * Two-dimensional layout extent in logical pixels.
 */
public data class LayoutSize(
    public val width: Float,
    public val height: Float,
) {
    public companion object {
        public val Zero: LayoutSize = LayoutSize(0f, 0f)
    }
}

/**
 * Constraints handed to a [LayoutPolicy], in renderer logical units (dp on
 * Compose hosts, px on DOM/desktop renderers). `Float.POSITIVE_INFINITY` means
 * unbounded on that side; `min <= max` always holds.
 *
 * This is Birch's small analogue of Compose's `Constraints`: it is *not* a full
 * constraints-solving system — Birch renderers measure intrinsic size first and
 * then place children; a policy reports its own size and child rects.
 */
@Immutable
public class LayoutConstraints(
    minWidth: Float = 0f,
    maxWidth: Float = Float.POSITIVE_INFINITY,
    minHeight: Float = 0f,
    maxHeight: Float = Float.POSITIVE_INFINITY,
) {
    public val minWidth: Float = safeMin(minWidth)
    public val maxWidth: Float = safeMax(maxWidth, this.minWidth)
    public val minHeight: Float = safeMin(minHeight)
    public val maxHeight: Float = safeMax(maxHeight, this.minHeight)

    public val hasBoundedWidth: Boolean get() = maxWidth != Float.POSITIVE_INFINITY
    public val hasBoundedHeight: Boolean get() = maxHeight != Float.POSITIVE_INFINITY

    /** Clamp [width] into `[minWidth, maxWidth]`. */
    public fun constrainWidth(width: Float): Float =
        width.safe().coerceIn(minWidth, maxWidth)

    /** Clamp [height] into `[minHeight, maxHeight]`. */
    public fun constrainHeight(height: Float): Float =
        height.safe().coerceIn(minHeight, maxHeight)

    /** Constraints with both axes bounded above and no minimum. */
    public fun copy(
        minWidth: Float = this.minWidth,
        maxWidth: Float = this.maxWidth,
        minHeight: Float = this.minHeight,
        maxHeight: Float = this.maxHeight,
    ): LayoutConstraints = LayoutConstraints(minWidth, maxWidth, minHeight, maxHeight)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayoutConstraints) return false
        return minWidth == other.minWidth &&
            maxWidth == other.maxWidth &&
            minHeight == other.minHeight &&
            maxHeight == other.maxHeight
    }

    override fun hashCode(): Int {
        var result = minWidth.hashCode()
        result = 31 * result + maxWidth.hashCode()
        result = 31 * result + minHeight.hashCode()
        result = 31 * result + maxHeight.hashCode()
        return result
    }

    override fun toString(): String =
        "LayoutConstraints(minWidth=$minWidth, maxWidth=$maxWidth, minHeight=$minHeight, maxHeight=$maxHeight)"

    public companion object {
        /** Nothing bounded, no minimum. */
        public val Unbounded: LayoutConstraints = LayoutConstraints()

        /** No minimum; bounded above on both axes. */
        public fun atMost(maxWidth: Float, maxHeight: Float): LayoutConstraints =
            LayoutConstraints(maxWidth = maxWidth, maxHeight = maxHeight)

        /** Exactly [width] x [height]. */
        public fun fixed(width: Float, height: Float): LayoutConstraints =
            LayoutConstraints(width.safeMinVal(), width.safeMinVal(), height.safeMinVal(), height.safeMinVal())
    }
}

private fun safeMin(v: Float): Float = if (v.isFinite() && v > 0f) v else 0f
private fun Float.safeMinVal(): Float = safeMin(this)
private fun safeMax(v: Float, min: Float): Float = when {
    v.isNaN() -> min
    v == Float.POSITIVE_INFINITY -> Float.POSITIVE_INFINITY
    v < min -> min
    else -> v
}
private fun Float.safe(): Float = if (isNaN()) 0f else this

/**
 * A child handed to a [LayoutPolicy]: the underlying [BirchNode] plus its
 * intrinsic (unconstrained) measured size. [measure] clamps the child's
 * intrinsic size into the given constraints and returns a [BirchPlaceable];
 * the child's own subtree is (re)laid out inside the rect it is finally
 * placed with.
 */
public class BirchMeasurable private constructor(
    /**
     * The composed child node, when the renderer has a [BirchNode] tree.
     * `null` on renderers that emit directly into another toolkit's applier.
     */
    public val node: BirchNode?,
    eagerIntrinsicSize: LayoutSize?,
    private val intrinsicSizeProvider: (() -> LayoutSize)?,
    private val measureBlock: (LayoutConstraints) -> BirchPlaceable,
) {
    private var cachedIntrinsicSize: LayoutSize? = eagerIntrinsicSize

    public constructor(
        node: BirchNode?,
        intrinsicSize: LayoutSize,
        measureBlock: (LayoutConstraints) -> BirchPlaceable,
    ) : this(node, intrinsicSize, null, measureBlock)

    /** Lazy variant that avoids computing intrinsic dimensions unless queried by the [LayoutPolicy]. */
    public constructor(
        node: BirchNode?,
        intrinsicSizeProvider: () -> LayoutSize,
        measureBlock: (LayoutConstraints) -> BirchPlaceable,
    ) : this(node, null, intrinsicSizeProvider, measureBlock)

    /** Intrinsic outer size (including the child's own padding/size modifiers). */
    public val intrinsicSize: LayoutSize
        get() = cachedIntrinsicSize ?: (intrinsicSizeProvider?.invoke() ?: LayoutSize.Zero).also {
            cachedIntrinsicSize = it
        }

    public val intrinsicWidth: Float get() = intrinsicSize.width
    public val intrinsicHeight: Float get() = intrinsicSize.height

    /**
     * Measure this child under [constraints]. Birch clamps the child's
     * intrinsic size into the constraints; calling [BirchPlaceable.place]
     * on the result inside [BirchLayoutResult]'s placement block attaches it.
     */
    public fun measure(constraints: LayoutConstraints = LayoutConstraints.Unbounded): BirchPlaceable =
        measureBlock(constraints)

    /** Measure with no bounds; same as [measure] with [LayoutConstraints.Unbounded]. */
    public fun measureIntrinsic(): BirchPlaceable = measureBlock(LayoutConstraints.Unbounded)
}

/**
 * A measured child ready to be placed. [width]/[height] are the sizes after
 * constraint clamping (or an explicit override passed to [place]).
 */
public class BirchPlaceable public constructor(
    public val width: Float,
    public val height: Float,
    private val placeBlock: (x: Float, y: Float, width: Float, height: Float) -> Unit,
) {
    /** Place at ([x], [y]) relative to the custom layout's content origin. */
    public fun place(x: Float, y: Float) {
        placeBlock(x, y, width, height)
    }

    /** Place at ([x], [y]) with an explicit [width]/[height] override. */
    public fun place(x: Float, y: Float, width: Float, height: Float) {
        placeBlock(x, y, width.safeNonNegative(), height.safeNonNegative())
    }
}

/** Receiver for the placement block of [BirchLayoutResult]. */
public class BirchPlacementScope public constructor() {
    /** This layout's reported width. */
    public var width: Float = 0f

    /** This layout's reported height. */
    public var height: Float = 0f
}

/** Result of a [LayoutPolicy]: own size + child placements. */
public class BirchLayoutResult public constructor(
    public val width: Float,
    public val height: Float,
    public val placement: BirchPlacementScope.() -> Unit,
)

/**
 * Build a [BirchLayoutResult]: report own [width]/[height] and place measured
 * children inside [placementBlock] (Compose `layout(w, h) { place... }` shape).
 */
public fun layout(
    width: Float,
    height: Float,
    placementBlock: BirchPlacementScope.() -> Unit = {},
): BirchLayoutResult = BirchLayoutResult(
    width = width.safeNonNegative(),
    height = height.safeNonNegative(),
    placement = placementBlock,
)

/** One child placement recorded during a policy's placement block. */
public class ChildPlacement internal constructor(
    public val node: BirchNode,
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
)

/**
 * Custom layout policy — Birch's analogue of Compose `MeasurePolicy`.
 *
 * Called with the composed [BirchMeasurable]s and [LayoutConstraints]; measure
 * children, then return [layout]. Policies may run more than once per frame
 * (intrinsic sizing pass + placement pass), so keep them pure.
 */
public fun interface LayoutPolicy {
    public fun measure(measurables: List<BirchMeasurable>, constraints: LayoutConstraints): BirchLayoutResult

    public companion object {
        /**
         * Fallback policy: children stacked... no — overlay at top-start; own
         * size is the largest child; children keep intrinsic size (Compose
         * `Box`-like without alignment). Used when no policy is provided.
         */
        public val Default: LayoutPolicy = LayoutPolicy { measurables, constraints ->
            var w = 0f
            var h = 0f
            val placeables = measurables.map { m ->
                val p = m.measure(constraints)
                if (p.width > w) w = p.width
                if (p.height > h) h = p.height
                p
            }
            val outW = constraints.constrainWidth(w)
            val outH = constraints.constrainHeight(h)
            layout(outW, outH) {
                placeables.forEach { it.place(0f, 0f) }
            }
        }
    }
}

// (Scroll orientation uses [dev.babananick.birch.core.ui.Orientation]; see [dev.babananick.birch.core.ui.scrollable].)

private fun Float.safeNonNegative(): Float = if (isNaN() || isInfinite() || this < 0f) 0f else this
