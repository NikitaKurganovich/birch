package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.ui.AlignElement
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier

/** Receiver for [Box] content: lets a child anchor itself in the overlay. */
@Immutable
public class BoxScope {
    /** Anchors this child inside the Box, overriding the Box's default [alignment]. */
    public fun Modifier.align(alignment: Alignment2D): Modifier = then(AlignElement(alignment))

    internal companion object {
        internal val Instance = BoxScope()
    }
}
