package birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import birch.core.lazy.LazyItemProvider
import birch.core.lazy.LazyListState
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.Orientation
import birch.core.ui.TextStyle
import birch.core.widgets.BoxScope

/**
 * Optional fast-path renderer that executes Birch widgets directly against an
 * enclosing declarative runtime (such as Compose Multiplatform's `UiApplier`)
 * instead of emitting [BirchNode] instances into [BirchApplier].
 */
public interface BirchDirectRenderer {
    @Composable
    @BirchComposable
    public fun Box(
        modifier: Modifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Column(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Row(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun ScrollableColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun LazyList(
        orientation: Orientation,
        modifier: Modifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    )

    @Composable
    @BirchComposable
    public fun Text(
        text: String,
        modifier: Modifier,
        textStyle: TextStyle,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun Button(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    @BirchComposable
    public fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    )

    @Composable
    @BirchComposable
    public fun Spacer(modifier: Modifier)

    @Composable
    @BirchComposable
    public fun Host(
        modifier: Modifier,
        style: StyleSpec,
        spec: Any?,
    )
}

/**
 * Active direct renderer when composing inside an enclosing declarative toolkit
 * (`BirchView` with `ComposeDirect`), or `null` when targeting [BirchApplier].
 */
public val LocalBirchDirectRenderer: ProvidableCompositionLocal<BirchDirectRenderer?> =
    staticCompositionLocalOf { null }
