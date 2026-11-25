package birch.android

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState as ComposeLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState as rememberComposeLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier as AndroidxModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.LazyListItemInfo
import birch.core.lazy.LazyListLayoutInfo
import birch.core.lazy.LazyScrollDriver
import birch.core.ui.Alignment
import birch.core.ui.Dp
import birch.core.ui.Modifier as BirchModifier
import birch.core.ui.Orientation
import birch.core.ui.SafeAreaElement
import birch.core.ui.elements
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal class AndroidLazyListNode : BirchLazyListNode() {
    var commitVersion by mutableIntStateOf(0)
        private set

    override fun onCommitted() {
        commitVersion++
    }
}

private class AndroidLazyScrollDriver(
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
private fun BirchModifier.toAndroidxSafeAreaModifier(): AndroidxModifier {
    var m: AndroidxModifier = AndroidxModifier
    for (element in elements()) {
        if (element is SafeAreaElement) {
            var sides: WindowInsetsSides? = null
            fun include(s: WindowInsetsSides) {
                sides = sides?.plus(s) ?: s
            }
            if (element.top) include(WindowInsetsSides.Top)
            if (element.bottom) include(WindowInsetsSides.Bottom)
            if (element.start) include(WindowInsetsSides.Start)
            if (element.end) include(WindowInsetsSides.End)
            sides?.let {
                val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                m = m.windowInsetsPadding(insets.only(it))
            }
        }
    }
    return m
}

@Composable
internal fun LazyListMirror(
    node: AndroidLazyListNode,
    extraModifier: AndroidxModifier = AndroidxModifier,
) {
    val commitVersion = node.commitVersion
    val orientation = node.orientation
    val alignment = effectiveAlignment(node.arrangement, node.alignment)
    val overscan = node.overscan
    val estimatedSize = node.estimatedItemSize
    val provider = node.itemProvider
    val lazyState = node.state
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()

    val initialIndex = lazyState?.firstVisibleItemIndex ?: 0
    val initialOffsetPx = ((lazyState?.firstVisibleItemScrollOffset ?: 0f) * density).roundToInt().coerceAtLeast(0)
    val composeState = rememberComposeLazyListState(
        initialFirstVisibleItemIndex = initialIndex,
        initialFirstVisibleItemScrollOffset = initialOffsetPx,
    )

    DisposableEffect(lazyState, composeState, density, scope) {
        val driver = lazyState?.let { st ->
            AndroidLazyScrollDriver(
                composeState = composeState,
                density = density,
                scope = scope,
                estimatedItemSizePx = {
                    (if (estimatedSize.isSpecified && estimatedSize.value > 0f) estimatedSize.value else 48f) * density
                },
            ).also { st.attachDriver(it) }
        }
        onDispose {
            driver?.let { lazyState.detachDriver(it) }
        }
    }

    LaunchedEffect(node, composeState, overscan, orientation) {
        snapshotFlow {
            // Read commitVersion inside snapshotFlow so dataset updates re-trigger
            // prefetch without cancelling and restarting the collector coroutine.
            @Suppress("UNUSED_VARIABLE")
            val version = node.commitVersion
            Triple(
                composeState.layoutInfo,
                composeState.canScrollBackward,
                composeState.canScrollForward,
            )
        }.collect { (info, canBack, canFwd) ->
            val visible = info.visibleItemsInfo
            val firstIdx = visible.firstOrNull()?.index ?: composeState.firstVisibleItemIndex
            val lastIdx = visible.lastOrNull()?.index ?: firstIdx
            val currentProvider = node.itemProvider
            if (currentProvider.itemCount > 0 && visible.isNotEmpty()) {
                val prefetchStart = (firstIdx - overscan).coerceAtLeast(0)
                val prefetchEnd = (lastIdx + overscan).coerceAtMost(currentProvider.itemCount - 1)
                node.prefetchRange(prefetchStart..prefetchEnd)
            }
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
            node.state?.updateLayoutInfo(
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

    LaunchedEffect(node, composeState) {
        snapshotFlow { composeState.isScrollInProgress }.collect { inProgress ->
            node.state?.setScrollInProgress(inProgress)
        }
    }

    val containerModifier = node
        .visualLayer()
        .then(node.style.paintModifier())
        .then(node.modifier.toAndroidxSafeAreaModifier())
        .then(node.modifier.toAndroidxSizeModifier())
        .then(extraModifier)

    val contentPadding = node.modifier.contentPaddingOrNull() ?: PaddingValues(0.dp)

    if (orientation == Orientation.Vertical) {
        LazyColumn(
            modifier = containerModifier,
            state = composeState,
            contentPadding = contentPadding,
            verticalArrangement = node.arrangement.toVerticalComposeArrangement(),
            horizontalAlignment = alignment.toComposeHorizontalAlignment(),
        ) {
            items(
                count = provider.itemCount,
                key = { idx -> provider.key(idx) },
                contentType = { idx -> provider.contentType(idx) },
            ) { idx ->
                val itemKey = provider.key(idx)
                AndroidLazyItemSlot(
                    node = node,
                    index = idx,
                    itemKey = itemKey,
                    commitVersion = commitVersion,
                    orientation = orientation,
                    alignment = alignment,
                    estimatedItemSize = estimatedSize,
                )
            }
        }
    } else {
        LazyRow(
            modifier = containerModifier,
            state = composeState,
            contentPadding = contentPadding,
            horizontalArrangement = node.arrangement.toHorizontalComposeArrangement(),
            verticalAlignment = alignment.toComposeVerticalAlignment(),
        ) {
            items(
                count = provider.itemCount,
                key = { idx -> provider.key(idx) },
                contentType = { idx -> provider.contentType(idx) },
            ) { idx ->
                val itemKey = provider.key(idx)
                AndroidLazyItemSlot(
                    node = node,
                    index = idx,
                    itemKey = itemKey,
                    commitVersion = commitVersion,
                    orientation = orientation,
                    alignment = alignment,
                    estimatedItemSize = estimatedSize,
                )
            }
        }
    }
}

@Composable
private fun AndroidLazyItemSlot(
    node: AndroidLazyListNode,
    index: Int,
    itemKey: Any,
    commitVersion: Int,
    orientation: Orientation,
    alignment: Alignment,
    estimatedItemSize: Dp,
) {
    var slot by remember(node, itemKey) { mutableStateOf(node.peekPreparedSlot(itemKey)) }

    DisposableEffect(node, itemKey, commitVersion, index) {
        val acquired = node.acquireSlot(index)
        slot = acquired
        onDispose { }
    }

    DisposableEffect(node, itemKey) {
        onDispose {
            node.releaseSlot(itemKey)
        }
    }

    val activeSlot = slot
    if (activeSlot != null) {
        val childExtra = when {
            alignment != Alignment.Fill -> AndroidxModifier
            orientation == Orientation.Vertical -> AndroidxModifier.fillMaxWidth()
            else -> AndroidxModifier.fillMaxHeight()
        }
        for (child in activeSlot.root.children) {
            key(child) {
                RenderNode(child, extraModifier = childExtra)
            }
        }
    } else {
        val fallbackMod = if (orientation == Orientation.Vertical) {
            AndroidxModifier.fillMaxWidth().height(estimatedItemSize.toCompose())
        } else {
            AndroidxModifier.fillMaxHeight().width(estimatedItemSize.toCompose())
        }
        Spacer(modifier = fallbackMod)
    }
}
