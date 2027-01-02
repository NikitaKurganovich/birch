package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ParentDataModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp as ComposeDp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.effectiveAlignment
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Private layout parent-data attached to direct CMP nodes emitted by
 * [ComposeDirectRenderer]. Keeps Birch's `grow` and `BoxScope.align` isolated from
 * CMP's own `ColumnScope`/`RowScope` so intermediate CMP containers inside
 * `ComposeView` never corrupt parent-data types.
 */
@androidx.compose.runtime.Immutable
internal data class BirchChildLayoutData(
    val growWeight: Float = 0f,
    val boxAlign: Alignment2D? = null,
    val hasExplicitWidth: Boolean = false,
    val hasExplicitHeight: Boolean = false,
    val isForeignHost: Boolean = false,
)

internal fun ResolvedModifier.toChildLayoutData(isForeignHost: Boolean = false): BirchChildLayoutData =
    BirchChildLayoutData(
        growWeight = growWeight,
        boxAlign = alignment,
        hasExplicitWidth = hasExplicitWidth,
        hasExplicitHeight = hasExplicitHeight,
        isForeignHost = isForeignHost,
    )

internal fun Modifier.birchChildLayoutData(
    resolved: ResolvedModifier,
    isForeignHost: Boolean = false,
): Modifier {
    val data = resolved.toChildLayoutData(isForeignHost = isForeignHost)
    if (data.growWeight == 0f && data.boxAlign == null && !data.hasExplicitWidth && !data.hasExplicitHeight && !data.isForeignHost) {
        return this
    }
    return this.then(BirchChildLayoutDataElement(data))
}

private data class BirchChildLayoutDataElement(
    private val data: BirchChildLayoutData,
) : ModifierNodeElement<BirchChildLayoutDataNode>() {
    override fun create(): BirchChildLayoutDataNode = BirchChildLayoutDataNode(data)

    override fun update(node: BirchChildLayoutDataNode) {
        node.data = data
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "birchChildLayoutData"
        properties["data"] = data
    }
}

private class BirchChildLayoutDataNode(
    var data: BirchChildLayoutData,
) : Modifier.Node(), ParentDataModifierNode {
    override fun Density.modifyParentData(parentData: Any?): Any = data
}

/**
 * Custom overlay layout matching Birch's `Box` contract:
 * - non-grow children measure with relaxed min bounds and anchor via `boxAlign ?: alignment`
 * - `growWeight > 0f` children expand to fill bounded/resolved axes.
 */
@Composable
@UiComposable
internal fun BirchBoxLayout(
    modifier: Modifier,
    alignment: Alignment2D,
    content: @Composable @UiComposable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
        measurePolicy = remember(alignment) { BirchBoxMeasurePolicy(alignment) },
    )
}

private class BirchBoxMeasurePolicy(
    private val alignment: Alignment2D,
) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        if (measurables.isEmpty()) {
            return layout(constraints.minWidth, constraints.minHeight) {}
        }
        if (measurables.size == 1) {
            val m = measurables[0]
            val data = m.parentData as? BirchChildLayoutData
            val isGrow = (data?.growWeight ?: 0f) > 0f
            val childConstraints = if (isGrow) {
                Constraints(
                    minWidth = if (constraints.hasFixedWidth) constraints.maxWidth else constraints.minWidth,
                    maxWidth = constraints.maxWidth,
                    minHeight = if (constraints.hasFixedHeight) constraints.maxHeight else constraints.minHeight,
                    maxHeight = constraints.maxHeight,
                )
            } else {
                constraints.copy(minWidth = 0, minHeight = 0)
            }
            val p = m.measure(childConstraints)
            val boxW = max(constraints.minWidth, p.width).coerceIn(constraints.minWidth, constraints.maxWidth)
            val boxH = max(constraints.minHeight, p.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            return layout(boxW, boxH) {
                if (isGrow) {
                    p.placeRelative(0, 0)
                } else {
                    val anchor = (data?.boxAlign ?: alignment).toComposeAlignment()
                    val offset = anchor.align(IntSize(p.width, p.height), IntSize(boxW, boxH), layoutDirection)
                    p.placeRelative(offset.x, offset.y)
                }
            }
        }

        val placeables = arrayOfNulls<Placeable>(measurables.size)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        var maxNonGrowW = 0
        var maxNonGrowH = 0

        for (i in measurables.indices) {
            val grow = (measurables[i].parentData as? BirchChildLayoutData)?.growWeight ?: 0f
            if (grow <= 0f) {
                val p = measurables[i].measure(loose)
                placeables[i] = p
                maxNonGrowW = max(maxNonGrowW, p.width)
                maxNonGrowH = max(maxNonGrowH, p.height)
            }
        }

        val targetGrowMinW = when {
            constraints.hasFixedWidth -> constraints.maxWidth
            maxNonGrowW > 0 -> max(constraints.minWidth, maxNonGrowW)
            else -> constraints.minWidth
        }
        val targetGrowMinH = when {
            constraints.hasFixedHeight -> constraints.maxHeight
            maxNonGrowH > 0 -> max(constraints.minHeight, maxNonGrowH)
            else -> constraints.minHeight
        }
        val growConstraints = Constraints(
            minWidth = targetGrowMinW.coerceAtMost(constraints.maxWidth),
            maxWidth = constraints.maxWidth,
            minHeight = targetGrowMinH.coerceAtMost(constraints.maxHeight),
            maxHeight = constraints.maxHeight,
        )

        var maxW = max(constraints.minWidth, maxNonGrowW)
        var maxH = max(constraints.minHeight, maxNonGrowH)
        for (i in measurables.indices) {
            if (placeables[i] == null) {
                val p = measurables[i].measure(growConstraints)
                placeables[i] = p
                maxW = max(maxW, p.width)
                maxH = max(maxH, p.height)
            }
        }

        val boxW = maxW.coerceIn(constraints.minWidth, constraints.maxWidth)
        val boxH = maxH.coerceIn(constraints.minHeight, constraints.maxHeight)

        return layout(boxW, boxH) {
            for (i in placeables.indices) {
                val p = placeables[i] ?: continue
                val data = measurables[i].parentData as? BirchChildLayoutData
                if ((data?.growWeight ?: 0f) > 0f) {
                    p.placeRelative(0, 0)
                } else {
                    val anchor = (data?.boxAlign ?: alignment).toComposeAlignment()
                    val offset = anchor.align(
                        size = IntSize(p.width, p.height),
                        space = IntSize(boxW, boxH),
                        layoutDirection = layoutDirection,
                    )
                    p.placeRelative(offset.x, offset.y)
                }
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = safeMaxIntrinsic(measurables) { it.minIntrinsicWidth(height) }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = safeMaxIntrinsic(measurables) { it.maxIntrinsicWidth(height) }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = safeMaxIntrinsic(measurables) { it.minIntrinsicHeight(width) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = safeMaxIntrinsic(measurables) { it.maxIntrinsicHeight(width) }
}

/**
 * Custom linear stack (`Column`, `Row`, `ScrollableColumn`) implementing Birch's
 * exact single-pass measurement, `growWeight` proportional distribution,
 * `Arrangement` placement, and safe cross-axis `Alignment.Fill` without throwing
 * on `SubcomposeLayout` / `ComposeView` children.
 */
@Composable
@UiComposable
internal fun BirchLinearLayout(
    isVertical: Boolean,
    arrangement: Arrangement,
    alignment: Alignment,
    modifier: Modifier,
    isScrollable: Boolean = false,
    content: @Composable @UiComposable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
        measurePolicy = remember(isVertical, arrangement, alignment, isScrollable) {
            BirchLinearMeasurePolicy(isVertical, arrangement, alignment, isScrollable)
        },
    )
}

private class BirchLinearMeasurePolicy(
    private val isVertical: Boolean,
    private val arrangement: Arrangement,
    private val alignment: Alignment,
    private val isScrollable: Boolean,
) : MeasurePolicy {
    private val effAlign: Alignment = arrangement.effectiveAlignment(alignment)
    private val fillCross: Boolean = effAlign == Alignment.Fill

    private fun childHasExplicitCross(data: BirchChildLayoutData?): Boolean =
        if (isVertical) data?.hasExplicitWidth == true else data?.hasExplicitHeight == true

    private fun childWeight(m: Measurable): Float =
        if (isScrollable) 0f else ((m.parentData as? BirchChildLayoutData)?.growWeight ?: 0f).coerceAtLeast(0f)

    private fun makeChildConstraints(
        childMainMin: Int,
        childMainMax: Int,
        childCrossMin: Int,
        childCrossMax: Int,
    ): Constraints = if (isVertical) {
        Constraints(
            minWidth = childCrossMin,
            maxWidth = childCrossMax,
            minHeight = childMainMin,
            maxHeight = childMainMax,
        )
    } else {
        Constraints(
            minWidth = childMainMin,
            maxWidth = childMainMax,
            minHeight = childCrossMin,
            maxHeight = childCrossMax,
        )
    }

    private fun Placeable.mainSize(): Int = if (isVertical) height else width
    private fun Placeable.crossSize(): Int = if (isVertical) width else height

    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val mainMin = if (isVertical) constraints.minHeight else constraints.minWidth
        val mainMax = if (isVertical) constraints.maxHeight else constraints.maxWidth
        val crossMin = if (isVertical) constraints.minWidth else constraints.minHeight
        val crossMax = if (isVertical) constraints.maxWidth else constraints.maxHeight

        if (measurables.isEmpty()) {
            val w = if (isVertical) crossMin else mainMin
            val h = if (isVertical) mainMin else crossMin
            return layout(w, h) {}
        }

        val hasFixedCross = crossMin == crossMax
        if (measurables.size == 1) {
            val m = measurables[0]
            val d = m.parentData as? BirchChildLayoutData
            val weight = if (isScrollable) 0f else (d?.growWeight ?: 0f).coerceAtLeast(0f)
            val childCrossMin = if (fillCross && !childHasExplicitCross(d)) {
                if (hasFixedCross) crossMax else crossMin
            } else {
                0
            }
            val (cMainMin, cMainMax) = if (weight > 0f && !isScrollable && mainMax != Constraints.Infinity) {
                mainMax to mainMax
            } else {
                0 to mainMax
            }
            val p = m.measure(makeChildConstraints(cMainMin, cMainMax, childCrossMin, crossMax))
            val childMain = p.mainSize()
            val childCross = p.crossSize()
            val containerMain = max(mainMin, childMain).coerceIn(mainMin, mainMax)
            val containerCross = max(crossMin, childCross).coerceIn(crossMin, crossMax)
            val outW = if (isVertical) containerCross else containerMain
            val outH = if (isVertical) containerMain else containerCross
            return layout(outW, outH) {
                val free = (containerMain - childMain).coerceAtLeast(0)
                val pos = when (arrangement) {
                    is Arrangement.End -> free
                    is Arrangement.Center, is Arrangement.SpaceAround, is Arrangement.SpaceEvenly ->
                        (free / 2f).roundToInt()
                    else -> 0
                }
                val crossOffset = when (effAlign) {
                    Alignment.Fill, Alignment.Start -> 0
                    Alignment.Center -> ((containerCross - childCross) / 2f).roundToInt()
                    Alignment.End -> containerCross - childCross
                }
                if (isVertical) p.placeRelative(crossOffset, pos) else p.placeRelative(pos, crossOffset)
            }
        }

        val gapPx = gapPx(arrangement)
        val totalGap = saturatingGapTotal(gapPx, measurables.size)

        var totalWeight = 0f
        if (!isScrollable) {
            for (i in measurables.indices) totalWeight += childWeight(measurables[i])
        }

        val placeables = arrayOfNulls<Placeable>(measurables.size)
        var fixedMainSum = 0
        var maxMeasuredCross = 0
        val canDistributeWeight = !isScrollable && mainMax != Constraints.Infinity && totalWeight > 0f

        // Phase 1: Determine cross-axis fill target when crossMin != crossMax.
        // Measure unweighted foreign hosts / explicit-cross children once upfront so
        // we never invoke intrinsics on a SubcomposeLayout child.
        var fillCrossTarget = if (hasFixedCross) crossMax else crossMin
        if (fillCross && !hasFixedCross) {
            for (i in measurables.indices) {
                if (childWeight(measurables[i]) > 0f) continue
                val d = measurables[i].parentData as? BirchChildLayoutData
                if (d?.isForeignHost == true || childHasExplicitCross(d)) {
                    val availMain = if (mainMax == Constraints.Infinity) {
                        Constraints.Infinity
                    } else {
                        remainingMainSpace(mainMax, totalGap, fixedMainSum)
                    }
                    val p = measurables[i].measure(
                        makeChildConstraints(0, availMain, 0, crossMax),
                    )
                    placeables[i] = p
                    fixedMainSum = fixedMainSum.saturatingPlus(p.mainSize())
                    maxMeasuredCross = max(maxMeasuredCross, p.crossSize())
                }
            }

            var intrinsicMaxCross = 0
            for (i in measurables.indices) {
                if (placeables[i] != null) continue
                val d = measurables[i].parentData as? BirchChildLayoutData
                if (d?.isForeignHost == true) continue
                val est = runCatching {
                    if (isVertical) {
                        measurables[i].maxIntrinsicWidth(Constraints.Infinity)
                    } else {
                        val forWidth = if (mainMax != Constraints.Infinity) {
                            remainingMainSpace(mainMax, totalGap, fixedMainSum)
                        } else {
                            Constraints.Infinity
                        }
                        measurables[i].maxIntrinsicHeight(forWidth)
                    }
                }.getOrNull() ?: 0
                intrinsicMaxCross = max(intrinsicMaxCross, est)
            }
            fillCrossTarget = max(crossMin, max(maxMeasuredCross, intrinsicMaxCross))
                .coerceIn(crossMin, crossMax)
        }

        // Phase 2: Measure all remaining unweighted children once each.
        for (i in measurables.indices) {
            if (placeables[i] != null || childWeight(measurables[i]) > 0f) continue
            val d = measurables[i].parentData as? BirchChildLayoutData
            val childCrossMin = if (fillCross && !childHasExplicitCross(d)) {
                fillCrossTarget
            } else {
                0
            }
            val availMain = if (mainMax == Constraints.Infinity) {
                Constraints.Infinity
            } else {
                remainingMainSpace(mainMax, totalGap, fixedMainSum)
            }
            val p = measurables[i].measure(
                makeChildConstraints(0, availMain, childCrossMin, crossMax),
            )
            placeables[i] = p
            fixedMainSum = fixedMainSum.saturatingPlus(p.mainSize())
            maxMeasuredCross = max(maxMeasuredCross, p.crossSize())
        }

        // Phase 3: Measure weighted children once each, splitting remaining main space.
        if (totalWeight > 0f) {
            val remainingMain = if (canDistributeWeight) {
                remainingMainSpace(mainMax, totalGap, fixedMainSum)
            } else {
                0
            }
            var allocatedWeightedMain = 0
            var weightConsumed = 0f
            val weightedCrossMinBase = if (fillCross) {
                if (hasFixedCross) crossMax else max(fillCrossTarget, maxMeasuredCross).coerceIn(crossMin, crossMax)
            } else {
                0
            }

            for (i in measurables.indices) {
                val weight = childWeight(measurables[i])
                if (placeables[i] != null || weight <= 0f) continue
                val d = measurables[i].parentData as? BirchChildLayoutData
                val childCrossMin = if (fillCross && !childHasExplicitCross(d)) {
                    weightedCrossMinBase
                } else {
                    0
                }
                val (cMainMin, cMainMax) = if (canDistributeWeight) {
                    weightConsumed += weight
                    val targetEnd = if (weightConsumed >= totalWeight - 1e-4f) {
                        remainingMain
                    } else {
                        (remainingMain * (weightConsumed / totalWeight)).roundToInt()
                    }
                    val share = (targetEnd - allocatedWeightedMain).coerceAtLeast(0)
                    allocatedWeightedMain = targetEnd
                    share to share
                } else {
                    val unboundMax = if (isScrollable || mainMax == Constraints.Infinity) {
                        Constraints.Infinity
                    } else {
                        remainingMainSpace(mainMax, totalGap, fixedMainSum)
                    }
                    0 to unboundMax
                }
                val p = measurables[i].measure(
                    makeChildConstraints(cMainMin, cMainMax, childCrossMin, crossMax),
                )
                placeables[i] = p
                maxMeasuredCross = max(maxMeasuredCross, p.crossSize())
            }
        }

        var childrenMainTotal = 0
        for (p in placeables) childrenMainTotal = childrenMainTotal.saturatingPlus(p?.mainSize() ?: 0)

        val containerMain = max(mainMin, childrenMainTotal.saturatingPlus(totalGap)).coerceIn(mainMin, mainMax)
        val containerCross = max(crossMin, maxMeasuredCross).coerceIn(crossMin, crossMax)

        val outWidth = if (isVertical) containerCross else containerMain
        val outHeight = if (isVertical) containerMain else containerCross

        return layout(outWidth, outHeight) {
            val count = placeables.size
            val free = (containerMain - childrenMainTotal).coerceAtLeast(0)
            var intCursor = when (arrangement) {
                is Arrangement.End -> free
                is Arrangement.Center -> (free / 2f).roundToInt()
                else -> 0
            }
            val floatStep = when (arrangement) {
                is Arrangement.SpaceBetween -> if (count > 1) free.toFloat() / (count - 1) else 0f
                is Arrangement.SpaceAround -> free.toFloat() / count
                is Arrangement.SpaceEvenly -> free.toFloat() / (count + 1)
                else -> 0f
            }
            var floatCursor = when (arrangement) {
                is Arrangement.SpaceAround -> floatStep / 2f
                is Arrangement.SpaceEvenly -> floatStep
                else -> 0f
            }
            val usesFloat = arrangement is Arrangement.SpaceBetween ||
                arrangement is Arrangement.SpaceAround ||
                arrangement is Arrangement.SpaceEvenly

            for (i in placeables.indices) {
                val p = placeables[i] ?: continue
                val mainExtent = p.mainSize()
                val pos = if (usesFloat) {
                    val current = floatCursor.roundToInt()
                    floatCursor += mainExtent + floatStep
                    current
                } else {
                    val current = intCursor
                    intCursor = if (arrangement is Arrangement.SpacedBy) {
                        intCursor.saturatingPlus(mainExtent).saturatingPlus(gapPx)
                    } else {
                        intCursor + mainExtent
                    }
                    current
                }
                val crossExtent = p.crossSize()
                val crossOffset = when (effAlign) {
                    Alignment.Fill, Alignment.Start -> 0
                    Alignment.Center -> ((containerCross - crossExtent) / 2f).roundToInt()
                    Alignment.End -> containerCross - crossExtent
                }
                if (isVertical) {
                    p.placeRelative(crossOffset, pos)
                } else {
                    p.placeRelative(pos, crossOffset)
                }
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = linearIntrinsic(measurables, isVertical, queryingWidth = true, gapPx = gapPx(arrangement)) { m ->
        m.minIntrinsicWidth(height)
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = linearIntrinsic(measurables, isVertical, queryingWidth = true, gapPx = gapPx(arrangement)) { m ->
        m.maxIntrinsicWidth(height)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = linearIntrinsic(measurables, isVertical, queryingWidth = false, gapPx = gapPx(arrangement)) { m ->
        m.minIntrinsicHeight(width)
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = linearIntrinsic(measurables, isVertical, queryingWidth = false, gapPx = gapPx(arrangement)) { m ->
        m.maxIntrinsicHeight(width)
    }
}

private fun Density.gapPx(arrangement: Arrangement): Int {
    if (arrangement !is Arrangement.SpacedBy) return 0
    val raw = arrangement.space.value
    if (!raw.isFinite() || raw <= 0f) return 0
    return ComposeDp(raw).roundToPx().coerceAtLeast(0)
}

private fun Int.saturatingPlus(other: Int): Int =
    (this.toLong() + other.toLong()).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

private fun saturatingGapTotal(gapPx: Int, itemCount: Int): Int =
    if (itemCount > 1 && gapPx > 0) {
        (gapPx.toLong() * (itemCount - 1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    } else {
        0
    }

private fun remainingMainSpace(mainMax: Int, totalGap: Int, fixedMainSum: Int): Int =
    (mainMax.toLong() - totalGap.toLong() - fixedMainSum.toLong()).coerceAtLeast(0L).toInt()

private inline fun safeMaxIntrinsic(
    measurables: List<IntrinsicMeasurable>,
    query: (IntrinsicMeasurable) -> Int,
): Int {
    var result = 0
    for (m in measurables) {
        val data = m.parentData as? BirchChildLayoutData
        if (data?.isForeignHost == true) continue
        val v = runCatching { query(m) }.getOrNull() ?: 0
        if (v > result) result = v
    }
    return result
}

private inline fun linearIntrinsic(
    measurables: List<IntrinsicMeasurable>,
    isVertical: Boolean,
    queryingWidth: Boolean,
    gapPx: Int,
    query: (IntrinsicMeasurable) -> Int,
): Int {
    val summingMain = (isVertical && !queryingWidth) || (!isVertical && queryingWidth)
    var acc = 0
    for (m in measurables) {
        val data = m.parentData as? BirchChildLayoutData
        if (data?.isForeignHost == true) continue
        val v = runCatching { query(m) }.getOrNull() ?: 0
        if (summingMain) acc = acc.saturatingPlus(v) else if (v > acc) acc = v
    }
    if (summingMain && measurables.size > 1) {
        acc = acc.saturatingPlus(saturatingGapTotal(gapPx, measurables.size))
    }
    return acc
}
