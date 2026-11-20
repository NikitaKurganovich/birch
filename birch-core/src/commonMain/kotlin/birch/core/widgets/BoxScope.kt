package birch.core.widgets

import birch.core.ui.AlignElement
import birch.core.ui.Alignment2D
import birch.core.ui.Modifier

/** Receiver for [Box] content: lets a child anchor itself in the overlay. */
public class BoxScope {
    /** Anchors this child inside the Box, overriding the Box's default [alignment]. */
    public fun Modifier.align(alignment: Alignment2D): Modifier = then(AlignElement(alignment))
}
