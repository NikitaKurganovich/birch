@file:Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")

package dev.babananick.birch.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState as ComposeLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState as rememberComposeLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListItemInfo
import dev.babananick.birch.core.lazy.LazyListLayoutInfo
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyScrollDriver
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.resolve
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private class ComposeLazyScrollDriver(
    private val composeState: ComposeLazyListState,
    private val density: Float,
    private val scope: CoroutineScope,
    private val estimatedItemSizePx: () -> Float,
) : LazyScrollDriver {

    override val currentScrollOffset: Float
        get() {
            val info = composeState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) return 0f
            val first = visible.first()
            val avgPx = visible.sumOf { it.size }.toFloat() / visible.size
            val est = if (avgPx > 0f) avgPx else estimatedItemSizePx()
            val absPx = first.index * est - first.offset
            return absPx.coerceAtLeast(0f) / density
        }

    override fun scrollToItem(index: Int, scrollOffset: Float) {
        val px = (scrollOffset * density).roundToInt().coerceAtLeast(0)
        scope.launch {
            composeState.scrollToItem(index, px)
        }
    }

    override fun targetScrollOffsetFor(index: Int, scrollOffset: Float): Float {
        val info = composeState.layoutInfo
        val total = info.totalItemsCount
        if (total <= 0) return 0f
        val clamped = index.coerceIn(0, total - 1)
        val visible = info.visibleItemsInfo
        val visibleTarget = visible.firstOrNull { it.index == clamped }
        val avgPx = if (visible.isNotEmpty()) {
            visible.sumOf { it.size }.toFloat() / visible.size
        } else {
            estimatedItemSizePx()
        }
        val curPx = currentScrollOffset * density
        val targetPx = if (visibleTarget != null) {
            curPx + visibleTarget.offset + scrollOffset * density
        } else {
            clamped * avgPx + scrollOffset * density
        }
        return (targetPx / density).coerceAtLeast(0f)
    }

    override fun scrollToAbsoluteOffset(offset: Float) {
        val deltaPx = (offset - currentScrollOffset) * density
        if (abs(deltaPx) >= 0.5f) {
            composeState.dispatchRawDelta(deltaPx)
        }
    }

    override fun maxScrollOffset(): Float {
        val info = composeState.layoutInfo
        val total = info.totalItemsCount
        if (total <= 0) return 0f
        val visible = info.visibleItemsInfo
        val avgPx = if (visible.isNotEmpty()) {
            visible.sumOf { it.size }.toFloat() / visible.size
        } else {
            estimatedItemSizePx()
        }
        val viewportPx = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
        return ((total * avgPx - viewportPx).coerceAtLeast(0f)) / density
    }
}

@Composable
@UiComposable
internal fun ComposeDirectLazyList(
    orientation: Orientation,
    modifier: BirchModifier,
    state: LazyListState,
    arrangement: Arrangement,
    alignment: Alignment,
    estimatedItemSize: Dp,
    style: StyleSpec,
    itemProvider: LazyItemProvider,
) {
    val effectiveAlign = arrangement.effectiveAlignment(alignment)
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()

    // Only seed the saved Compose state. Observing these reads would invalidate
    // this entire wrapper whenever the collector below publishes a scroll.
    val (initialIndex, initialOffsetPx) = remember(state, density) {
        Snapshot.withoutReadObservation {
            state.firstVisibleItemIndex to (state.firstVisibleItemScrollOffset * density).roundToInt().coerceAtLeast(0)
        }
    }
    val composeState = rememberComposeLazyListState(
        initialFirstVisibleItemIndex = initialIndex,
        initialFirstVisibleItemScrollOffset = initialOffsetPx,
    )

    DisposableEffect(state, composeState, density, scope) {
        val driver = ComposeLazyScrollDriver(
            composeState = composeState,
            density = density,
            scope = scope,
            estimatedItemSizePx = {
                (if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) estimatedItemSize.value else 48f) * density
            },
        ).also { state.attachDriver(it) }
        onDispose {
            state.detachDriver(driver)
        }
    }

    LaunchedEffect(state, composeState, orientation, density) {
        snapshotFlow {
            Triple(
                composeState.layoutInfo,
                composeState.canScrollBackward,
                composeState.canScrollForward,
            )
        }.collect { (info, canBack, canFwd) ->
            val visible = info.visibleItemsInfo
            val firstIdx = visible.firstOrNull()?.index ?: composeState.firstVisibleItemIndex
            val birchVisible = visible.map { item ->
                LazyListItemInfo(
                    index = item.index,
                    key = item.key,
                    offset = item.offset / density,
                    size = item.size / density,
                    contentType = item.contentType,
                )
            }
            val vpStart = info.viewportStartOffset / density
            val vpEnd = info.viewportEndOffset / density
            val firstOffsetDp = (composeState.firstVisibleItemScrollOffset / density).coerceAtLeast(0f)
            state.updateLayoutInfo(
                firstVisibleItemIndex = firstIdx,
                firstVisibleItemScrollOffset = firstOffsetDp,
                layoutInfo = LazyListLayoutInfo(
                    visibleItemsInfo = birchVisible,
                    viewportStartOffset = vpStart,
                    viewportEndOffset = vpEnd,
                    totalItemsCount = info.totalItemsCount,
                    viewportSize = (vpEnd - vpStart).coerceAtLeast(0f),
                    orientation = orientation,
                ),
                canScrollBackward = canBack,
                canScrollForward = canFwd,
            )
        }
    }

    LaunchedEffect(state, composeState) {
        snapshotFlow { composeState.isScrollInProgress }.collect { inProgress ->
            state.setScrollInProgress(inProgress)
        }
    }

    val resolved = modifier.resolve()
    val containerModifier = ComposeModifier
        .birchChildLayoutData(resolved)
        .then(visualLayer(resolved, style))
        .then(resolved.toComposeSizeModifier())
        .then(style.paintModifier())
        .then(resolved.toComposeSafeAreaModifier())

    val contentPadding = resolved.contentPaddingOrNull() ?: PaddingValues(0.dp)

    if (orientation == Orientation.Vertical) {
        LazyColumn(
            modifier = containerModifier,
            state = composeState,
            contentPadding = contentPadding,
            verticalArrangement = arrangement.toVerticalComposeArrangement(),
            horizontalAlignment = effectiveAlign.toComposeHorizontalAlignment(),
        ) {
            items(
                count = itemProvider.itemCount,
                key = { idx -> itemProvider.key(idx) },
                contentType = { idx -> itemProvider.contentType(idx) },
            ) { idx ->
                val itemModifier = if (effectiveAlign == Alignment.Fill) {
                    ComposeModifier.fillMaxWidth()
                } else {
                    ComposeModifier
                }
                Box(modifier = itemModifier, propagateMinConstraints = effectiveAlign == Alignment.Fill) {
                    itemProvider.ItemContent(idx)
                }
            }
        }
    } else {
        LazyRow(
            modifier = containerModifier,
            state = composeState,
            contentPadding = contentPadding,
            horizontalArrangement = arrangement.toHorizontalComposeArrangement(),
            verticalAlignment = effectiveAlign.toComposeVerticalAlignment(),
        ) {
            items(
                count = itemProvider.itemCount,
                key = { idx -> itemProvider.key(idx) },
                contentType = { idx -> itemProvider.contentType(idx) },
            ) { idx ->
                val itemModifier = if (effectiveAlign == Alignment.Fill) {
                    ComposeModifier.fillMaxHeight()
                } else {
                    ComposeModifier
                }
                Box(modifier = itemModifier, propagateMinConstraints = effectiveAlign == Alignment.Fill) {
                    itemProvider.ItemContent(idx)
                }
            }
        }
    }
}
