package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable

/**
 * Main-axis placement of a Row's or Column's children. [SpacedBy] carries a fixed
 * gap; the free-space modes own all leftover space along the axis and imply no
 * extra gap of their own.
 */
@Immutable
public sealed interface Arrangement {
    /**
     * Fixed gap between every pair of children; leftover space stays at the end.
     *
     * [alignment] optionally overrides the container's cross-axis placement for
     * this arrangement (`null` = fall back to the container's `alignment`).
     */
    public data class SpacedBy(
        val space: Dp,
        val alignment: Alignment? = null,
    ) : Arrangement

    /** Pack children at the start of the main axis. */
    public data object Start : Arrangement
    public data object End : Arrangement
    public data object Center : Arrangement
    public data object SpaceBetween : Arrangement
    public data object SpaceAround : Arrangement
    public data object SpaceEvenly : Arrangement

    public companion object {
        /** Fixed gap, container cross-axis alignment unchanged. */
        public fun spacedBy(space: Dp): Arrangement = SpacedBy(space)

        /** Fixed gap plus a cross-axis alignment override for this stack. */
        public fun spacedBy(space: Dp, alignment: Alignment): Arrangement =
            SpacedBy(space, alignment)
    }
}

/** Main-axis layout direction for scroll and lazy containers. */
public enum class Orientation { Vertical, Horizontal }

/**
 * Placement along a container's cross axis (vertical for a Row, horizontal for a
 * Column). [Fill] stretches children across the cross axis — the previous Birch
 * default and still the default for Row/Column so existing layouts keep their size
 * behavior before a deliberate per-constraint migration.
 */
public enum class Alignment { Start, Center, End, Fill }

/** 2D anchor for a Box's children (overlay container). */
public enum class Alignment2D {
    TopStart, TopCenter, TopEnd,
    CenterStart, Center, CenterEnd,
    BottomStart, BottomCenter, BottomEnd,
}

/** 0 = pack at start, 1 = center, 2 = pack at end (horizontal side of this anchor). */
public val Alignment2D.horizontalRank: Int
    get() = when (this) {
        Alignment2D.TopStart, Alignment2D.CenterStart, Alignment2D.BottomStart -> 0
        Alignment2D.TopCenter, Alignment2D.Center, Alignment2D.BottomCenter -> 1
        Alignment2D.TopEnd, Alignment2D.CenterEnd, Alignment2D.BottomEnd -> 2
    }

/** 0 = pack at start, 1 = center, 2 = pack at end (vertical side of this anchor). */
public val Alignment2D.verticalRank: Int
    get() = when (this) {
        Alignment2D.TopStart, Alignment2D.TopCenter, Alignment2D.TopEnd -> 0
        Alignment2D.CenterStart, Alignment2D.Center, Alignment2D.CenterEnd -> 1
        Alignment2D.BottomStart, Alignment2D.BottomCenter, Alignment2D.BottomEnd -> 2
    }

/** Resolves cross-axis alignment using [Arrangement.SpacedBy.alignment] when present, or [fallback]. */
public fun Arrangement.effectiveAlignment(fallback: Alignment): Alignment =
    (this as? Arrangement.SpacedBy)?.alignment ?: fallback
