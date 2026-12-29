package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReusableComposeNode
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchFlowColumnNode
import dev.babananick.birch.core.BirchFlowRowNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchLayoutNode
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.LocalBirchDirectRenderer
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.LocalBirchImageNetworkEngine
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalBirchThemeSync
import dev.babananick.birch.core.style.LocalBirchThemeSyncController
import dev.babananick.birch.core.style.StyleKey
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.ui.AbsolutePaddingElement
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.PaddingElement
import dev.babananick.birch.core.ui.ScrollableElement
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.findLast
import dev.babananick.birch.core.ui.forEachElement
import dev.babananick.birch.core.ui.scrollable
import dev.babananick.birch.core.ui.withoutScrollableElements

@Immutable
internal data class ContainerContentStyle(
    val foreground: Color? = null,
    val textStyle: TextStyle? = null,
) {
    companion object {
        val Empty: ContainerContentStyle = ContainerContentStyle()
    }
}

internal val LocalContainerContentStyle = compositionLocalOf { ContainerContentStyle.Empty }

@Composable
@BirchComposable
internal fun ProvideContainerContentStyle(
    foreground: Color?,
    textStyle: TextStyle?,
    content: @Composable @BirchComposable () -> Unit,
) {
    val inherited = LocalContainerContentStyle.current
    val next = if (foreground == null && textStyle == null) {
        inherited
    } else {
        val mergedText = when {
            textStyle == null -> inherited.textStyle
            inherited.textStyle == null -> textStyle
            else -> inherited.textStyle.merge(textStyle)
        }
        val nextFg = foreground ?: inherited.foreground
        if (nextFg == inherited.foreground && mergedText == inherited.textStyle) {
            inherited
        } else {
            ContainerContentStyle(foreground = nextFg, textStyle = mergedText)
        }
    }
    CompositionLocalProvider(
        LocalContainerContentStyle provides next,
        content = content,
    )
}

private fun wrapContainerContent(
    foreground: Color?,
    textStyle: TextStyle?,
    content: @Composable @BirchComposable () -> Unit,
): @Composable @BirchComposable () -> Unit = {
    ProvideContainerContentStyle(foreground = foreground, textStyle = textStyle, content = content)
}

@Composable
internal fun syncResolvedTheme(theme: BirchTheme) {
    val controller = LocalBirchThemeSyncController.current
    if (controller != null) {
        if (controller.needsSync(theme)) {
            SideEffect {
                if (controller.needsSync(theme)) controller.sync(theme)
            }
        }
        return
    }
    val sync = LocalBirchThemeSync.current ?: return
    SideEffect { sync(theme) }
}

/** Resolves a component's effective style: inline > theme default > empty. */
@Composable
internal fun componentStyle(key: StyleKey, inline: StyleSpec?): StyleSpec {
    val theme = LocalBirchTheme.current
    syncResolvedTheme(theme)
    val base = theme.style(key)
    return when {
        base == null -> inline ?: StyleSpec.Empty
        inline == null -> base
        else -> base.merge(inline)
    }
}

/**
 * Overlay container: children are stacked and anchored per [alignment];
 * declaration order is the z-order (later children paint on top). A child with a
 * [dev.babananick.birch.core.ui.GrowElement] fills the grown axis instead of keeping its
 * intrinsic size. A child that calls [BoxScope.align] anchors itself instead.
 */
@Composable
@BirchComposable
public fun Box(
    modifier: Modifier = Modifier,
    alignment: Alignment2D = Alignment2D.TopStart,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable BoxScope.() -> Unit = {},
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent: @Composable @BirchComposable BoxScope.() -> Unit = {
        ProvideContainerContentStyle(foreground = style?.foreground, textStyle = effective.textStyle) { content() }
    }
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Box(modifier, alignment, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchBoxNode, BirchApplier>(
        factory = { factory.box() },
        update = {
            set(alignment) { this.alignment = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = { BoxScope.Instance.wrappedContent() },
    )
}


/**
 * Custom layout — Birch's analogue of Compose `Layout`. Children are composed
 * normally; [measurePolicy] (a [LayoutPolicy]) measures the
 * [dev.babananick.birch.core.layout.BirchMeasurable]s, reports this view's own size, and
 * places each child (`layout(w, h) { placeable.place(x, y) }`).
 *
 * `measurePolicy` runs whenever children, this node's modifier, or incoming
 * constraints change, and may run more than once per frame (intrinsic sizing +
 * placement); keep it pure. Padding on [modifier] insets the content area;
 * [dev.babananick.birch.core.ui.Modifier.size] / `width` / `height` clamp the reported size;
 * [dev.babananick.birch.core.ui.Modifier.grow] distributes free space in a parent stack.
 *
 * **Scrolling:** add [dev.babananick.birch.core.ui.Modifier.scrollable] to [modifier] (or use
 * [ScrollableLayout]) to wrap the custom content in a scrollable viewport;
 * scrolling mechanics are renderer-owned. See [ScrollableLayout].
 *
 * Renderer support: full custom measure+placement on `birch-compose`
 * (`BirchRenderMode.ComposeDirect`, incl. Android), desktop layout renderers
 * (`birch-gtk`, previews), `birch-web` DOM, and
 * `birch-layout-flex`'s test renderer. Renderers without custom-layout support throw
 * `UnsupportedOperationException` (e.g. `birch-ios` native UIKit/SwiftUI)
 * rather than silently inventing placements; see the feature report.
 */
@Composable
@BirchComposable
public fun Layout(
    modifier: Modifier = Modifier,
    measurePolicy: LayoutPolicy = LayoutPolicy.Default,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Layout(modifier, measurePolicy, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    val movableBody = remember {
        movableContentOf<@Composable @BirchComposable () -> Unit> { body ->
            body()
        }
    }

    val scrollable = modifier.findLast<ScrollableElement>()?.orientation
    require(scrollable != Orientation.Horizontal) {
        "ScrollableLayout currently supports Orientation.Vertical only"
    }
    if (scrollable == Orientation.Vertical) {
        val (viewportModifier, contentPaddingModifier) = splitScrollableModifiers(modifier.withoutScrollableElements())
        ReusableComposeNode<BirchScrollNode, BirchApplier>(
            factory = { factory.scrollColumn() },
            update = {
                set(viewportModifier) { this.modifier = it }
                set(effective) { this.style = it }
            },
        ) {
            emitCustomLayoutNode(contentPaddingModifier, measurePolicy, StyleSpec.Empty, { movableBody(wrappedContent) }, factory)
        }
        return
    }

    emitCustomLayoutNode(modifier, measurePolicy, effective, { movableBody(wrappedContent) }, factory)
}

private fun splitScrollableModifiers(modifier: Modifier): Pair<Modifier, Modifier> {
    var viewport: Modifier = Modifier
    var contentPadding: Modifier = Modifier
    modifier.forEachElement { element ->
        if (element is PaddingElement || element is AbsolutePaddingElement) {
            contentPadding = contentPadding.then(element)
        } else {
            viewport = viewport.then(element)
        }
    }
    return viewport to contentPadding
}

@Composable
private fun emitCustomLayoutNode(
    modifier: Modifier,
    measurePolicy: LayoutPolicy,
    style: StyleSpec,
    content: @Composable @BirchComposable () -> Unit,
    factory: dev.babananick.birch.core.WidgetFactory,
) {
    ReusableComposeNode<BirchLayoutNode, BirchApplier>(
        factory = { factory.layout() },
        update = {
            set(measurePolicy) { this.layoutPolicy = it }
            set(modifier) { this.modifier = it }
            set(style) { this.style = it }
        },
        content = content,
    )
}

/**
 * Scrollable custom layout: [Layout] with a scrollable viewport. Equivalent
 * to `Layout(modifier = modifier.then(Modifier.scrollable(orientation)), ...)`.
 *
 * The custom content is measured with an unbounded main axis; give the view a
 * bounded size ([dev.babananick.birch.core.ui.Modifier.size], `grow`, or a bounded parent)
 * for scrolling to engage. Scroll mechanics are renderer-owned.
 */
@Composable
@BirchComposable
public fun ScrollableLayout(
    modifier: Modifier = Modifier,
    measurePolicy: LayoutPolicy = LayoutPolicy.Default,
    orientation: dev.babananick.birch.core.ui.Orientation = dev.babananick.birch.core.ui.Orientation.Vertical,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    Layout(
        modifier = modifier.scrollable(orientation),
        measurePolicy = measurePolicy,
        style = style,
        content = content,
    )
}

/**
 * Vertical stack. [arrangement] places children along the main axis
 * ([dev.babananick.birch.core.ui.Arrangement.spacedBy] carries a fixed gap); [alignment] places
 * them along the cross axis, defaulting to [Alignment.Fill] (stretch).
 */
@Composable
@BirchComposable
public fun Column(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Column(modifier, arrangement, alignment, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchColumnNode, BirchApplier>(
        factory = { factory.column() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Horizontal flow. Children lay out like [Row] and **wrap onto new lines** when
 * they outgrow the container's inner width. [arrangement] spaces items along
 * each line (a [Arrangement.SpacedBy] gap; other arrangements degrade to packed
 * start); [alignment] aligns items within each line on the cross axis, default
 * [Alignment.Start]; [crossAxisSpacing] separates stacked lines.
 */
@Composable
@BirchComposable
public fun FlowRow(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Start,
    crossAxisSpacing: Dp = Dp.Zero,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.FlowRow(modifier, arrangement, alignment, crossAxisSpacing, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchFlowRowNode, BirchApplier>(
        factory = { factory.flowRow() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(crossAxisSpacing) { this.crossAxisSpacing = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Vertical flow. Children lay out like [Column] and **wrap onto new columns**
 * when they outgrow the container's inner height. [arrangement] spaces items
 * along each column; [alignment] aligns items within each column on the cross
 * axis, default [Alignment.Start]; [crossAxisSpacing] separates stacked columns.
 */
@Composable
@BirchComposable
public fun FlowColumn(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Start,
    crossAxisSpacing: Dp = Dp.Zero,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.FlowColumn(modifier, arrangement, alignment, crossAxisSpacing, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchFlowColumnNode, BirchApplier>(
        factory = { factory.flowColumn() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(crossAxisSpacing) { this.crossAxisSpacing = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Vertical stack whose children scroll when they outgrow the node's own height.
 * Parameters match [Column]; the viewport is the node's own bounds, so give it a
 * height (a grow/size modifier or a bounded parent) for scrolling to engage.
 */
@Composable
@BirchComposable
public fun ScrollableColumn(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.ScrollableColumn(modifier, arrangement, alignment, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchScrollNode, BirchApplier>(
        factory = { factory.scrollColumn() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Horizontal stack. [arrangement] places children along the main axis
 * ([dev.babananick.birch.core.ui.Arrangement.spacedBy] carries a fixed gap); [alignment] places
 * them along the cross axis, defaulting to [Alignment.Fill] (stretch).
 */
@Composable
@BirchComposable
public fun Row(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val wrappedContent = wrapContainerContent(style?.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Row(modifier, arrangement, alignment, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchRowNode, BirchApplier>(
        factory = { factory.row() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

@Composable
@BirchComposable
public fun Text(
    text: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    style: StyleSpec? = null,
) {
    val resolvedStyle = componentStyle(DefaultStyleKeys.Text, style)
    val inheritedContent = LocalContainerContentStyle.current
    val contentFg = inheritedContent.foreground
    val inheritedTextStyle = inheritedContent.textStyle
    val mergedBaseTextStyle = when {
        inheritedTextStyle != null && resolvedStyle.textStyle != null ->
            inheritedTextStyle.merge(resolvedStyle.textStyle)
        resolvedStyle.textStyle != null -> resolvedStyle.textStyle
        else -> inheritedTextStyle
    }
    val effectiveForeground = textStyle.color
        ?: style?.foreground
        ?: style?.textStyle?.color
        ?: contentFg
        ?: inheritedTextStyle?.color
        ?: resolvedStyle.foreground
        ?: resolvedStyle.textStyle?.color
    val effective = if (effectiveForeground == resolvedStyle.foreground && mergedBaseTextStyle == resolvedStyle.textStyle) {
        resolvedStyle
    } else {
        resolvedStyle.copy(
            foreground = effectiveForeground,
            textStyle = mergedBaseTextStyle,
        )
    }
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Text(text, modifier, textStyle, effective)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchTextNode, BirchApplier>(
        factory = { factory.text() },
        update = {
            set(text) { this.text = it }
            set(modifier) { this.modifier = it }
            set(textStyle) { this.textStyle = it }
            set(effective) { this.style = it }
        },
    )
}

@Composable
@BirchComposable
public fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Button, style)
    val wrappedContent = wrapContainerContent(effective.foreground, effective.textStyle, content)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Button(onClick, modifier, enabled, effective, wrappedContent)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchButtonNode, BirchApplier>(
        factory = { factory.button() },
        update = {
            set(onClick) { this.onClick = it }
            set(enabled) { this.enabled = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = wrappedContent,
    )
}

/**
 * Two-state toggle switch. Uses native toolkit controls on every renderer.
 * Only `style.foreground` (accent tint), `style.opacity`, and structural [modifier]
 * are guaranteed to apply across native switch controls.
 */
@Composable
@BirchComposable
public fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: StyleSpec? = null,
) {
    val effective = componentStyle(DefaultStyleKeys.Switch, style)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Switch(checked, onCheckedChange, modifier, enabled, effective)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchSwitchNode, BirchApplier>(
        factory = { factory.switch() },
        update = {
            set(checked) { this.checked = it }
            set(onCheckedChange) { this.onCheckedChange = it }
            set(enabled) { this.enabled = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
    )
}

/**
 * Two-state checkbox. Uses native toolkit controls on every renderer.
 * Only `style.foreground` (checked accent tint), `style.opacity`, and structural
 * [modifier] are guaranteed to apply across native checkbox controls.
 */
@Composable
@BirchComposable
public fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: StyleSpec? = null,
) {
    val effective = componentStyle(DefaultStyleKeys.Checkbox, style)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Checkbox(checked, onCheckedChange, modifier, enabled, effective)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchCheckboxNode, BirchApplier>(
        factory = { factory.checkbox() },
        update = {
            set(checked) { this.checked = it }
            set(onCheckedChange) { this.onCheckedChange = it }
            set(enabled) { this.enabled = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
    )
}

/**
 * Single radio button representing one mutually-exclusive option. Manage group
 * state in the caller by passing `selected = (current == option)` and `onClick = { current = option }`.
 */
@Composable
@BirchComposable
public fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: StyleSpec? = null,
) {
    val effective = componentStyle(DefaultStyleKeys.RadioButton, style)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.RadioButton(selected, onClick, modifier, enabled, effective)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchRadioButtonNode, BirchApplier>(
        factory = { factory.radioButton() },
        update = {
            set(selected) { this.selected = it }
            set(onClick) { this.onClick = it }
            set(enabled) { this.enabled = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
    )
}

@Composable
@BirchComposable
public fun Spacer(modifier: Modifier = Modifier) {
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Spacer(modifier)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchSpacerNode, BirchApplier>(
        factory = { factory.spacer() },
        update = {
            set(modifier) { this.modifier = it }
        },
    )
}

/**
 * Image leaf rendered with each platform's **native** image view.
 *
 * [source] accepts a [ImageSource.LocalFile], [ImageSource.Bytes], or
 * [ImageSource.Remote] link. Remote links are fetched through
 * [dev.babananick.birch.core.image.LocalBirchImageNetworkEngine] / [ImageNetworkEngine] so
 * callers can plug in Ktor, OkHttp, Retrofit, or a cache; local files and byte
 * arrays go straight to the native view. [contentScale] maps to the native
 * scaling mode; [contentDescription] is the accessibility label (`null` =
 * decorative). Sizing comes from [modifier]; with no explicit size the image's
 * intrinsic dimensions are used.
 */
@Composable
@BirchComposable
public fun Image(
    source: ImageSource,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    contentDescription: String? = null,
    style: StyleSpec? = null,
    networkEngine: ImageNetworkEngine? = null,
) {
    val effective = componentStyle(DefaultStyleKeys.Image, style)
    val resolvedEngine = networkEngine ?: LocalBirchImageNetworkEngine.current
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Image(source, modifier, contentScale, contentDescription, effective, resolvedEngine)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchImageNode, BirchApplier>(
        factory = { factory.image() },
        update = {
            set(source) { this.source = it }
            set(contentScale) { this.contentScale = it }
            set(contentDescription) { this.contentDescription = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
            set(resolvedEngine) { this.networkEngine = it }
        },
    )
}

/**
 * Foreign/platform UI leaf. Renderers supporting embedded platform views interpret
 * [spec] via [BirchHostNode]; in direct-renderer mode, [BirchDirectRenderer.Host]
 * handles it inline.
 */
@Composable
@BirchComposable
public fun Host(
    spec: Any?,
    modifier: Modifier = Modifier,
    style: StyleSpec? = null,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Host(modifier, effective, spec)
        return
    }
    val factory = LocalWidgetFactory.current
    ReusableComposeNode<BirchHostNode, BirchApplier>(
        factory = { factory.host() },
        update = {
            set(spec) { this.spec = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
    )
}
