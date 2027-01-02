package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import dev.babananick.birch.core.layout.BirchLayoutResult
import dev.babananick.birch.core.layout.BirchMeasurable
import dev.babananick.birch.core.layout.BirchPlaceable
import dev.babananick.birch.core.layout.BirchPlacementScope
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.LayoutSize
import kotlin.math.roundToInt

/**
 * Compose Multiplatform implementation of Birch's custom `Layout`: runs a
 * [LayoutPolicy] as a remembered Compose [MeasurePolicy] in logical `dp`
 * (converting physical Compose pixels <-> dp via [LocalDensity]).
 */
@Composable
@UiComposable
internal fun BirchCustomLayout(
    modifier: ComposeModifier,
    measurePolicy: LayoutPolicy,
    content: @Composable @UiComposable () -> Unit,
) {
    val density = LocalDensity.current
    val composePolicy = remember(measurePolicy, density) {
        toComposeMeasurePolicy(measurePolicy, density)
    }

    Layout(
        modifier = modifier,
        content = content,
        measurePolicy = composePolicy,
    )
}

internal fun toComposeMeasurePolicy(
    policy: LayoutPolicy,
    density: Density = Density(1f),
): MeasurePolicy = MeasurePolicy { measurables, constraints ->
    val d = if (density.density.isFinite() && density.density > 0f) density.density else 1f
    val birchConstraints = constraints.toBirch(density)
    val captured = mutableListOf<CapturedPlacement>()

    val birchMeasurables = measurables.map { cmp ->
        var measuredPlaceable: androidx.compose.ui.layout.Placeable? = null
        BirchMeasurable(
            node = null,
            intrinsicSizeProvider = {
                val intrW = try {
                    cmp.maxIntrinsicWidth(Constraints.Infinity).toFloat() / d
                } catch (_: IllegalStateException) {
                    0f
                }
                val intrH = try {
                    cmp.maxIntrinsicHeight(Constraints.Infinity).toFloat() / d
                } catch (_: IllegalStateException) {
                    0f
                }
                LayoutSize(intrW, intrH)
            },
            measureBlock = { birchC ->
                val placeable = measuredPlaceable ?: cmp.measure(birchC.toCompose(density)).also {
                    measuredPlaceable = it
                }
                val wDp = birchC.constrainWidth(placeable.width.toFloat() / d)
                val hDp = birchC.constrainHeight(placeable.height.toFloat() / d)
                BirchPlaceable(
                    width = wDp,
                    height = hDp,
                    placeBlock = { pxDp, pyDp, _, _ ->
                        captured += CapturedPlacement(placeable, pxDp * d, pyDp * d)
                    },
                )
            },
        )
    }

    val result: BirchLayoutResult = policy.measure(birchMeasurables, birchConstraints)

    val outW = toClampedPx(result.width, d, constraints.minWidth, constraints.maxWidth)
    val outH = toClampedPx(result.height, d, constraints.minHeight, constraints.maxHeight)

    layout(outW, outH) {
        captured.clear()
        val scope = BirchPlacementScope()
        scope.width = result.width
        scope.height = result.height
        result.placement.invoke(scope)
        for (c in captured) {
            val px = if (c.x.isFinite()) c.x.roundToInt() else 0
            val py = if (c.y.isFinite()) c.y.roundToInt() else 0
            c.placeable.place(px, py)
        }
    }
}

private fun toClampedPx(dp: Float, density: Float, minPx: Int, maxPx: Int): Int {
    if (!dp.isFinite() || dp <= 0f) return minPx
    val scaled = dp * density
    val raw = when {
        !scaled.isFinite() -> maxPx
        scaled >= Int.MAX_VALUE.toFloat() -> Int.MAX_VALUE
        else -> scaled.roundToInt()
    }
    return raw.coerceIn(minPx, maxPx)
}

private data class CapturedPlacement(
    val placeable: androidx.compose.ui.layout.Placeable,
    val x: Float,
    val y: Float,
)

internal fun Constraints.toBirch(density: Density = Density(1f)): LayoutConstraints {
    val d = if (density.density.isFinite() && density.density > 0f) density.density else 1f
    return LayoutConstraints(
        minWidth = minWidth.toFloat() / d,
        maxWidth = if (maxWidth == Constraints.Infinity) Float.POSITIVE_INFINITY else maxWidth.toFloat() / d,
        minHeight = minHeight.toFloat() / d,
        maxHeight = if (maxHeight == Constraints.Infinity) Float.POSITIVE_INFINITY else maxHeight.toFloat() / d,
    )
}

internal fun LayoutConstraints.toCompose(density: Density = Density(1f)): Constraints {
    val d = if (density.density.isFinite() && density.density > 0f) density.density else 1f
    val maxFinite = Constraints.Infinity - 1
    fun toPx(dpVal: Float): Int {
        if (!dpVal.isFinite() || dpVal <= 0f) return 0
        val scaled = dpVal * d
        return when {
            !scaled.isFinite() -> maxFinite
            scaled >= maxFinite.toFloat() -> maxFinite
            else -> scaled.roundToInt().coerceIn(0, maxFinite)
        }
    }
    val minW = toPx(minWidth)
    val maxW = if (maxWidth == Float.POSITIVE_INFINITY) Constraints.Infinity else toPx(maxWidth).coerceAtLeast(minW)
    val minH = toPx(minHeight)
    val maxH = if (maxHeight == Float.POSITIVE_INFINITY) Constraints.Infinity else toPx(maxHeight).coerceAtLeast(minH)
    return Constraints.fitPrioritizingWidth(minW, maxW, minH, maxH)
}
