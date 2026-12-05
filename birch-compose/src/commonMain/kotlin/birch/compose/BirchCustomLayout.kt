package birch.compose

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.unit.Constraints
import birch.core.layout.BirchLayoutResult
import birch.core.layout.BirchMeasurable
import birch.core.layout.BirchPlaceable
import birch.core.layout.BirchPlacementScope
import birch.core.layout.LayoutConstraints
import birch.core.layout.LayoutPolicy
import birch.core.ui.Modifier as BirchModifier
import birch.core.ui.Orientation
import birch.core.ui.ScrollableElement
import birch.core.ui.elements
import kotlin.math.roundToInt

/**
 * Compose Multiplatform implementation of Birch's custom `Layout`: runs a
 * [LayoutPolicy] as a Compose [MeasurePolicy]. `Modifier.scrollable`
 * ([ScrollableElement]) maps to `Modifier.verticalScroll`.
 *
 * Differences from the BirchNode-renderer semantics (honest, documented):
 *  - sizes are **pixels** (Compose density-independent px), not dp floats;
 *  - `BirchMeasurable.node` is `null` (no BirchNode tree in direct mode);
 *  - `BirchPlaceable.place(x, y, width, height)` — explicit size override is
 *    ignored: a Compose `Placeable`'s measured size is fixed once measured;
 *    measure with explicit constraints to change size;
 *  - Compose `Constraints` min/max are Int px; infinity maps to
 *    [Constraints.Infinity].
 */
@Composable
@UiComposable
internal fun BirchCustomLayout(
    birchModifier: BirchModifier,
    modifier: ComposeModifier,
    measurePolicy: LayoutPolicy,
    content: @Composable @UiComposable () -> Unit,
) {
    val scrollable = birchModifier.elements().filterIsInstance<ScrollableElement>().firstOrNull()
    val scrollModifier = if (scrollable != null && scrollable.orientation != Orientation.Horizontal) {
        modifier.verticalScroll(rememberScrollState())
    } else modifier

    Layout(
        modifier = scrollModifier,
        content = content,
        measurePolicy = toComposeMeasurePolicy(measurePolicy),
    )
}

internal fun toComposeMeasurePolicy(policy: LayoutPolicy): MeasurePolicy = MeasurePolicy { measurables, constraints ->
    val birchConstraints = constraints.toBirch()

    val captured = mutableListOf<CapturedPlacement>()

    val birchMeasurables = measurables.map { cmp ->
        BirchMeasurable(
            node = null,
            intrinsicSize = birch.core.layout.LayoutSize(
                // intrinsic estimate; measured size comes from measure()
                width = 0f,
                height = 0f,
            ),
            measureBlock = { birchC ->
                val placeable = cmp.measure(birchC.toCompose())
                BirchPlaceable(
                    width = placeable.width.toFloat(),
                    height = placeable.height.toFloat(),
                    placeBlock = { px, py, _, _ ->
                        captured += CapturedPlacement(placeable, px, py)
                    },
                )
            },
        )
    }

    val result: BirchLayoutResult = policy.measure(birchMeasurables, birchConstraints)

    val outW = result.width.roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
    val outH = result.height.roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)

    layout(outW, outH) {
        // clear + re-collect inside Compose's placement block
        captured.clear()
        val scope = BirchPlacementScope()
        scope.width = result.width
        scope.height = result.height
        result.placement.invoke(scope)
        for (c in captured) {
            c.placeable.place(c.x.roundToInt(), c.y.roundToInt())
        }
    }
}

private data class CapturedPlacement(
    val placeable: androidx.compose.ui.layout.Placeable,
    val x: Float,
    val y: Float,
)

internal fun Constraints.toBirch(): LayoutConstraints = LayoutConstraints(
    minWidth = minWidth.toFloat(),
    maxWidth = if (maxWidth == Constraints.Infinity) Float.POSITIVE_INFINITY else maxWidth.toFloat(),
    minHeight = minHeight.toFloat(),
    maxHeight = if (maxHeight == Constraints.Infinity) Float.POSITIVE_INFINITY else maxHeight.toFloat(),
)

internal fun LayoutConstraints.toCompose(): Constraints = Constraints(
    minWidth = minWidth.roundToInt().coerceAtLeast(0),
    maxWidth = if (maxWidth == Float.POSITIVE_INFINITY) Constraints.Infinity else maxWidth.roundToInt().coerceAtLeast(0),
    minHeight = minHeight.roundToInt().coerceAtLeast(0),
    maxHeight = if (maxHeight == Float.POSITIVE_INFINITY) Constraints.Infinity else maxHeight.roundToInt().coerceAtLeast(0),
)
