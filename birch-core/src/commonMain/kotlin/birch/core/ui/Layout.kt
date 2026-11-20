package birch.core.ui

/**
 * Main-axis placement of a Row's or Column's children. [SpacedBy] carries a fixed
 * gap; the free-space modes own all leftover space along the axis and imply no
 * extra gap of their own.
 */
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
