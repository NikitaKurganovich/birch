package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReusableComposeNode
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.LocalBirchRuntimeFailureSink
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.ProvideContainerContentStyle
import dev.babananick.birch.core.widgets.componentStyle

/**
 * Vertically scrolling lazy list that composes and renders only the items currently
 * inside the viewport (plus [overscan] items on each side).
 */
@Composable
@BirchComposable
public fun LazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    overscan: Int = 2,
    estimatedItemSize: Dp = 48.dp,
    style: StyleSpec? = null,
    content: LazyListScope.() -> Unit,
) {
    LazyList(
        orientation = Orientation.Vertical,
        modifier = modifier,
        state = state,
        arrangement = arrangement,
        alignment = alignment,
        overscan = overscan,
        estimatedItemSize = estimatedItemSize,
        style = style,
        content = content,
    )
}

/**
 * Horizontally scrolling lazy list that composes and renders only the items
 * currently inside the viewport (plus [overscan] items on each side).
 */
@Composable
@BirchComposable
public fun LazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    overscan: Int = 2,
    estimatedItemSize: Dp = 48.dp,
    style: StyleSpec? = null,
    content: LazyListScope.() -> Unit,
) {
    LazyList(
        orientation = Orientation.Horizontal,
        modifier = modifier,
        state = state,
        arrangement = arrangement,
        alignment = alignment,
        overscan = overscan,
        estimatedItemSize = estimatedItemSize,
        style = style,
        content = content,
    )
}

@Composable
@BirchComposable
internal fun LazyList(
    orientation: Orientation,
    modifier: Modifier,
    state: LazyListState,
    arrangement: Arrangement,
    alignment: Alignment,
    overscan: Int,
    estimatedItemSize: Dp,
    style: StyleSpec?,
    content: LazyListScope.() -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val providerState = remember(content) {
        derivedStateOf(referentialEqualityPolicy()) {
            LazyListScopeImpl().apply(content).build()
        }
    }
    val provider = providerState.value
    val clampedOverscan = overscan.coerceAtLeast(0)
    ProvideContainerContentStyle(foreground = style?.foreground, textStyle = effective.textStyle) {
        val direct = LocalBirchDirectRenderer.current
        if (direct != null) {
            direct.LazyList(
                orientation = orientation,
                modifier = modifier,
                state = state,
                arrangement = arrangement,
                alignment = alignment,
                overscan = clampedOverscan,
                estimatedItemSize = estimatedItemSize,
                style = effective,
                itemProvider = provider,
            )
            return@ProvideContainerContentStyle
        }
        val factory = LocalWidgetFactory.current
        val parentContext = rememberCompositionContext()
        val failureCoordinator = LocalBirchRuntimeFailureSink.current
        val nodeRef = remember { arrayOfNulls<BirchLazyListNode>(1) }

        ReusableComposeNode<BirchLazyListNode, BirchApplier>(
            factory = { factory.createLazyList() },
            update = {
                set(nodeRef) { it[0] = this }
                set(orientation) { this.orientation = it }
                set(arrangement) { this.arrangement = it }
                set(alignment) { this.alignment = it }
                set(clampedOverscan) { this.overscan = it }
                set(estimatedItemSize) { this.estimatedItemSize = it }
                set(modifier) { this.modifier = it }
                set(effective) { this.style = it }
                set(state) { this.state = it }
                set(parentContext) { this.parentCompositionContext = it }
                set(failureCoordinator) { this.compositionFailureCoordinator = it }
                // Update itemProvider after context and state so SideEffect sees a consistent snapshot.
                set(provider) { this.itemProvider = it }
            },
        )

        SideEffect {
            nodeRef[0]?.dispatchCommitted()
        }
    }
}
