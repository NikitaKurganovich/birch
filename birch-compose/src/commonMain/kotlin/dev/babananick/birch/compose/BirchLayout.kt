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
import dev.babananick.birch.core.ui.AlignElement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.GrowElement
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.SizeElement
import dev.babananick.birch.core.ui.elements
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Private layout parent-data attached to direct CMP nodes emitted by
 * [ComposeDirectRenderer]. Keeps Birch's `grow` and `BoxScope.align` isolated from
 * CMP's own `ColumnScope`/`RowScope` so intermediate CMP containers inside
 * `ComposeView` never corrupt parent-data types.
 */
internal data class BirchChildLayoutData(
    var growWeight: Float = 0f,
    var boxAlign: Alignment2D? = null,
    var hasExplicitWidth: Boolean = false,
    var hasExplicitHeight: Boolean = false,
    var isForeignHost: Boolean = false,
)

internal fun BirchModifier.toChildLayoutData(isForeignHost: Boolean = false): BirchChildLayoutData {
    var growWeight = 0f
    var boxAlign: Alignment2D? = null
    var hasW = false
    var hasH = false
    for (el in elements()) {
        when (el) {
            is GrowElement -> if (growWeight == 0f) growWeight = el.weight
            is AlignElement -> if (boxAlign == null) boxAlign = el.alignment
            is SizeElement -> {
                if (el.width.isSpecified) hasW = true
                if (el.height.isSpecified) hasH = true
            }
            else -> Unit
        }
    }
    return BirchChildLayoutData(
        growWeight = growWeight,
        boxAlign = boxAlign,
        hasExplicitWidth = hasW,
        hasExplicitHeight = hasH,
        isForeignHost = isForeignHost,
    )
}

internal fun Modifier.birchChildLayoutData(
    modifier: BirchModifier,
    isForeignHost: Boolean = false,
): Modifier {
    val data = modifier.toChildLayoutData(isForeignHost = isForeignHost)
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
        measurePolicy = remember(alignment) { object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                if (measurables.isEmpty()) {
                    return layout(constraints.minWidth, constraints.minHeight) {}
                }
                val datas = measurables.map { it.parentData as? BirchChildLayoutData }
                val placeables = arrayOfNulls<Placeable>(measurables.size)
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                var maxNonGrowW = 0
                var maxNonGrowH = 0

                for (i in measurables.indices) {
                    val grow = datas[i]?.growWeight ?: 0f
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
                        val data = datas[i]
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
        } },
    )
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
        measurePolicy = remember(isVertical, arrangement, alignment, isScrollable) { object : MeasurePolicy {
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

                val effAlign = effectiveAlignment(arrangement, alignment)
                val fillCross = effAlign == Alignment.Fill
                val gapPx = gapPx(arrangement)
                val totalGap = saturatingGapTotal(gapPx, measurables.size)

                val datas = measurables.map { it.parentData as? BirchChildLayoutData }
                val weights = FloatArray(measurables.size) { i ->
                    if (isScrollable) 0f else (datas[i]?.growWeight ?: 0f).coerceAtLeast(0f)
                }
                var totalWeight = 0f
                for (w in weights) totalWeight += w

                val placeables = arrayOfNulls<Placeable>(measurables.size)
                var fixedMainSum = 0
                var maxMeasuredCross = 0

                fun childHasExplicitCross(data: BirchChildLayoutData?): Boolean =
                    if (isVertical) data?.hasExplicitWidth == true else data?.hasExplicitHeight == true

                fun makeChildConstraints(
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

                fun Placeable.mainSize(): Int = if (isVertical) height else width
                fun Placeable.crossSize(): Int = if (isVertical) width else height

                val hasFixedCross = crossMin == crossMax
                val canDistributeWeight = !isScrollable && mainMax != Constraints.Infinity && totalWeight > 0f

                // Phase 1: Determine cross-axis fill target when crossMin != crossMax.
                // Measure unweighted foreign hosts / explicit-cross children once upfront so
                // we never invoke intrinsics on a SubcomposeLayout child.
                var fillCrossTarget = if (hasFixedCross) crossMax else crossMin
                if (fillCross && !hasFixedCross) {
                    for (i in measurables.indices) {
                        if (weights[i] > 0f) continue
                        val d = datas[i]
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
                        val d = datas[i]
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
                    if (placeables[i] != null || weights[i] > 0f) continue
                    val d = datas[i]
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
                    val weight = weights[i]
                    if (placeables[i] != null || weight <= 0f) continue
                    val d = datas[i]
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

                var childrenMainTotal = 0
                for (p in placeables) childrenMainTotal = childrenMainTotal.saturatingPlus(p?.mainSize() ?: 0)

                val containerMain = max(mainMin, childrenMainTotal.saturatingPlus(totalGap)).coerceIn(mainMin, mainMax)
                val containerCross = max(crossMin, maxMeasuredCross).coerceIn(crossMin, crossMax)

                val outWidth = if (isVertical) containerCross else containerMain
                val outHeight = if (isVertical) containerMain else containerCross

                val mainPositions = computeMainAxisPositions(
                    count = placeables.size,
                    mainSizes = IntArray(placeables.size) { placeables[it]?.mainSize() ?: 0 },
                    containerMain = containerMain,
                    arrangement = arrangement,
                    gapPx = gapPx,
                )

                return layout(outWidth, outHeight) {
                    for (i in placeables.indices) {
                        val p = placeables[i] ?: continue
                        val crossExtent = p.crossSize()
                        val crossOffset = when (effAlign) {
                            Alignment.Fill, Alignment.Start -> 0
                            Alignment.Center -> ((containerCross - crossExtent) / 2f).roundToInt()
                            Alignment.End -> containerCross - crossExtent
                        }
                        val pos = mainPositions[i]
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
            ): Int = linearIntrinsic(isVertical, queryingWidth = true, gapPx = gapPx(arrangement)) { m ->
                m.minIntrinsicWidth(height)
            }(measurables)

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int,
            ): Int = linearIntrinsic(isVertical, queryingWidth = true, gapPx = gapPx(arrangement)) { m ->
                m.maxIntrinsicWidth(height)
            }(measurables)

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = linearIntrinsic(isVertical, queryingWidth = false, gapPx = gapPx(arrangement)) { m ->
                m.minIntrinsicHeight(width)
            }(measurables)

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int = linearIntrinsic(isVertical, queryingWidth = false, gapPx = gapPx(arrangement)) { m ->
                m.maxIntrinsicHeight(width)
            }(measurables)
        } },
    )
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
    isVertical: Boolean,
    queryingWidth: Boolean,
    gapPx: Int,
    crossinline query: (IntrinsicMeasurable) -> Int,
): (List<IntrinsicMeasurable>) -> Int = { measurables ->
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
    acc
}

private fun computeMainAxisPositions(
    count: Int,
    mainSizes: IntArray,
    containerMain: Int,
    arrangement: Arrangement,
    gapPx: Int,
): IntArray {
    val positions = IntArray(count)
    if (count == 0) return positions

    var sumSizes = 0
    for (s in mainSizes) sumSizes += s
    val free = (containerMain - sumSizes).coerceAtLeast(0)

    when (arrangement) {
        is Arrangement.SpacedBy -> {
            var cursor = 0
            for (i in 0 until count) {
                positions[i] = cursor
                cursor = cursor.saturatingPlus(mainSizes[i]).saturatingPlus(gapPx)
            }
        }
        is Arrangement.Start -> {
            var cursor = 0
            for (i in 0 until count) {
                positions[i] = cursor
                cursor += mainSizes[i]
            }
        }
        is Arrangement.End -> {
            var cursor = free
            for (i in 0 until count) {
                positions[i] = cursor
                cursor += mainSizes[i]
            }
        }
        is Arrangement.Center -> {
            var cursor = (free / 2f).roundToInt()
            for (i in 0 until count) {
                positions[i] = cursor
                cursor += mainSizes[i]
            }
        }
        is Arrangement.SpaceBetween -> {
            if (count == 1) {
                positions[0] = 0
            } else {
                val step = free.toFloat() / (count - 1)
                var cursor = 0f
                for (i in 0 until count) {
                    positions[i] = cursor.roundToInt()
                    cursor += mainSizes[i] + step
                }
            }
        }
        is Arrangement.SpaceAround -> {
            val slot = free.toFloat() / count
            var cursor = slot / 2f
            for (i in 0 until count) {
                positions[i] = cursor.roundToInt()
                cursor += mainSizes[i] + slot
            }
        }
        is Arrangement.SpaceEvenly -> {
            val slot = free.toFloat() / (count + 1)
            var cursor = slot
            for (i in 0 until count) {
                positions[i] = cursor.roundToInt()
                cursor += mainSizes[i] + slot
            }
        }
    }
    return positions
}
