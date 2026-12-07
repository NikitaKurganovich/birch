package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Orientation

/** Snapshot of a currently visible item in a [LazyColumn] or [LazyRow]. */
@Immutable
public data class LazyListItemInfo(
    public val index: Int,
    public val key: Any,
    public val offset: Float,
    public val size: Float,
    public val contentType: Any? = null,
)

/** Snapshot of the current viewport and visible items of a [LazyColumn] or [LazyRow]. */
@Immutable
public data class LazyListLayoutInfo(
    public val visibleItemsInfo: List<LazyListItemInfo> = emptyList(),
    public val viewportStartOffset: Float = 0f,
    public val viewportEndOffset: Float = 0f,
    public val totalItemsCount: Int = 0,
    public val viewportSize: Float = 0f,
    public val orientation: Orientation = Orientation.Vertical,
)

/**
 * Renderer-supplied scroll controller bound to a [LazyListState].
 * Renderers attach an implementation when their lazy list mounts and detach it
 * on disposal.
 */
public interface LazyScrollDriver {
    public val currentScrollOffset: Float
    public fun scrollToItem(index: Int, scrollOffset: Float)
    public fun targetScrollOffsetFor(index: Int, scrollOffset: Float): Float
    public fun scrollToAbsoluteOffset(offset: Float)
    public fun maxScrollOffset(): Float
}

/**
 * State object hoisted for observing and controlling scroll position in [LazyColumn]
 * and [LazyRow]. All offset and size metrics are in density-independent pixels (dp).
 */
@Stable
public class LazyListState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Float = 0f,
) {
    init {
        require(initialFirstVisibleItemIndex >= 0) {
            "initialFirstVisibleItemIndex must be >= 0, was $initialFirstVisibleItemIndex"
        }
        require(initialFirstVisibleItemScrollOffset >= 0f) {
            "initialFirstVisibleItemScrollOffset must be >= 0f, was $initialFirstVisibleItemScrollOffset"
        }
    }

    private data class PendingScroll(val index: Int, val offset: Float)

    private val firstVisibleItemIndexState = mutableStateOf(initialFirstVisibleItemIndex)
    private val firstVisibleItemScrollOffsetState = mutableStateOf(initialFirstVisibleItemScrollOffset)
    private val layoutInfoState = mutableStateOf(LazyListLayoutInfo())
    private val canScrollForwardState = mutableStateOf(false)
    private val canScrollBackwardState = mutableStateOf(false)
    private val isScrollInProgressState = mutableStateOf(false)

    private var driver: LazyScrollDriver? = null
    private var pendingScroll: PendingScroll? =
        if (initialFirstVisibleItemIndex > 0 || initialFirstVisibleItemScrollOffset > 0f) {
            PendingScroll(initialFirstVisibleItemIndex, initialFirstVisibleItemScrollOffset)
        } else {
            null
        }
    private var animationGeneration: Int = 0

    /** Index of the first item that is currently at least partially visible. */
    public val firstVisibleItemIndex: Int
        get() = firstVisibleItemIndexState.value

    /** Scroll offset in dp past the start of [firstVisibleItemIndex]. */
    public val firstVisibleItemScrollOffset: Float
        get() = firstVisibleItemScrollOffsetState.value

    /** Current layout metrics and visible item descriptors. */
    public val layoutInfo: LazyListLayoutInfo
        get() = layoutInfoState.value

    /** True when the list can scroll further forward toward the end. */
    public val canScrollForward: Boolean
        get() = canScrollForwardState.value

    /** True when the list can scroll backward toward index 0. */
    public val canScrollBackward: Boolean
        get() = canScrollBackwardState.value

    /** True while an animation or user drag/scroll is actively advancing the viewport. */
    public val isScrollInProgress: Boolean
        get() = isScrollInProgressState.value

    /** Instantly scrolls so item [index] sits at [scrollOffset] dp past the viewport start. */
    public suspend fun scrollToItem(index: Int, scrollOffset: Float = 0f) {
        val targetIndex = index.coerceAtLeast(0)
        val targetOffset = if (scrollOffset.isFinite()) scrollOffset.coerceAtLeast(0f) else 0f
        beginScrollAnimation()
        setScrollInProgress(false)
        val activeDriver = driver
        if (activeDriver != null) {
            pendingScroll = null
            activeDriver.scrollToItem(targetIndex, targetOffset)
        } else {
            pendingScroll = PendingScroll(targetIndex, targetOffset)
            if (firstVisibleItemIndexState.value != targetIndex) {
                firstVisibleItemIndexState.value = targetIndex
            }
            if (firstVisibleItemScrollOffsetState.value != targetOffset) {
                firstVisibleItemScrollOffsetState.value = targetOffset
            }
        }
    }

    /** Convenience overload taking a [Dp] offset past the start of item [index]. */
    public suspend fun scrollToItem(index: Int, scrollOffset: Dp) {
        scrollToItem(index, scrollOffset.value)
    }

    /** Binds a renderer's [LazyScrollDriver] and flushes any pending initial or queued scroll. */
    public fun attachDriver(driver: LazyScrollDriver) {
        this.driver = driver
        val pending = pendingScroll
        if (pending != null) {
            pendingScroll = null
            driver.scrollToItem(pending.index, pending.offset)
        }
    }

    /** Unbinds [driver] if it is currently the active driver for this state. */
    public fun detachDriver(driver: LazyScrollDriver) {
        if (this.driver === driver) {
            this.driver = null
        }
    }

    /** Returns the currently attached [LazyScrollDriver], if any. */
    public fun currentDriver(): LazyScrollDriver? = driver

    /** Publishes updated visible-window metrics from the active renderer. */
    public fun updateLayoutInfo(
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Float,
        layoutInfo: LazyListLayoutInfo,
        canScrollBackward: Boolean,
        canScrollForward: Boolean,
    ) {
        if (firstVisibleItemIndexState.value != firstVisibleItemIndex) {
            firstVisibleItemIndexState.value = firstVisibleItemIndex
        }
        if (firstVisibleItemScrollOffsetState.value != firstVisibleItemScrollOffset) {
            firstVisibleItemScrollOffsetState.value = firstVisibleItemScrollOffset
        }
        if (layoutInfoState.value != layoutInfo) {
            layoutInfoState.value = layoutInfo
        }
        if (canScrollBackwardState.value != canScrollBackward) {
            canScrollBackwardState.value = canScrollBackward
        }
        if (canScrollForwardState.value != canScrollForward) {
            canScrollForwardState.value = canScrollForward
        }
    }

    /** Updates [isScrollInProgress] without redundant snapshot writes. */
    public fun setScrollInProgress(inProgress: Boolean) {
        if (isScrollInProgressState.value != inProgress) {
            isScrollInProgressState.value = inProgress
        }
    }

    /** Starts a new scroll animation generation, superseding any prior running scroll animation. */
    public fun beginScrollAnimation(): Int = ++animationGeneration

    /** True while [token] remains the latest scroll animation generation. */
    public fun isScrollAnimationCurrent(token: Int): Boolean = token == animationGeneration
}

/** Creates and remembers a [LazyListState] across recompositions. */
@Composable
public fun rememberLazyListState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Float = 0f,
): LazyListState = remember {
    LazyListState(initialFirstVisibleItemIndex, initialFirstVisibleItemScrollOffset)
}
