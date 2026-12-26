package dev.babananick.birch.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier as ComposeModifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp as ComposeDp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp as BirchDp
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier as BirchModifier
import dev.babananick.birch.core.ui.ResolvedSafeArea
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.resolve

internal fun FontWeight.toCompose(): androidx.compose.ui.text.font.FontWeight =
    when (this) {
        FontWeight.Thin -> androidx.compose.ui.text.font.FontWeight.Thin
        FontWeight.ExtraLight -> androidx.compose.ui.text.font.FontWeight.ExtraLight
        FontWeight.Light -> androidx.compose.ui.text.font.FontWeight.Light
        FontWeight.Normal -> androidx.compose.ui.text.font.FontWeight.Normal
        FontWeight.Medium -> androidx.compose.ui.text.font.FontWeight.Medium
        FontWeight.SemiBold -> androidx.compose.ui.text.font.FontWeight.SemiBold
        FontWeight.Bold -> androidx.compose.ui.text.font.FontWeight.Bold
        FontWeight.ExtraBold -> androidx.compose.ui.text.font.FontWeight.ExtraBold
        FontWeight.Black -> androidx.compose.ui.text.font.FontWeight.Black
    }

internal fun FontFamily.toCompose(): androidx.compose.ui.text.font.FontFamily =
    when (this) {
        FontFamily.Default -> androidx.compose.ui.text.font.FontFamily.Default
        FontFamily.Serif -> androidx.compose.ui.text.font.FontFamily.Serif
        FontFamily.Monospace -> androidx.compose.ui.text.font.FontFamily.Monospace
    }

internal fun TextAlign.toCompose(): androidx.compose.ui.text.style.TextAlign =
    when (this) {
        TextAlign.Start -> androidx.compose.ui.text.style.TextAlign.Start
        TextAlign.Center -> androidx.compose.ui.text.style.TextAlign.Center
        TextAlign.End -> androidx.compose.ui.text.style.TextAlign.End
    }

@Composable
internal expect fun FontSource.toComposeFontFamily(): androidx.compose.ui.text.font.FontFamily

@Composable
internal fun TextStyle.toComposeTextStyle(): androidx.compose.ui.text.TextStyle {
    val lineSize: TextUnit =
        if (fontSize.isSpecified) fontSize.value.sp else TextUnit.Unspecified
    val lineHeightValue: TextUnit =
        if (lineHeight.isSpecified) lineHeight.value.sp else TextUnit.Unspecified
    val alignment: androidx.compose.ui.text.style.TextAlign =
        textAlign?.toCompose() ?: androidx.compose.ui.text.style.TextAlign.Unspecified
    return androidx.compose.ui.text.TextStyle(
        fontSize = lineSize,
        fontWeight = fontWeight?.toCompose(),
        fontFamily = fontSource?.toComposeFontFamily() ?: fontFamily?.toCompose(),
        textAlign = alignment,
        lineHeight = lineHeightValue,
        color = color?.toComposeColor() ?: ComposeColor.Unspecified,
    )
}

/** Birch [Paint] -> Compose [Brush]. */
internal fun backgroundBrush(spec: StyleSpec): Brush? = when (val p = spec.background) {
    is Paint.Solid -> SolidColor(p.color.toComposeColor())
    is Paint.Gradient -> when (p.colors.size) {
        0 -> null
        1 -> SolidColor(p.colors[0].toComposeColor())
        else -> Brush.linearGradient(p.colors.map { it.toComposeColor() })
    }
    is Paint.Glass -> SolidColor(ComposeColor(1f, 1f, 1f, 0.22f))
    null -> null
}

internal fun BirchDp.toSafeNonNegativeComposeDp(): ComposeDp =
    if (!isSpecified || !value.isFinite() || value <= 0f) 0.dp else value.dp

/**
 * StyleSpec paint (background, border, corner radius) as a Compose modifier.
 * Placed after size modifiers and before inset modifiers so backgrounds/borders
 * wrap padding with CSS `box-sizing: border-box` semantics.
 */
internal fun StyleSpec.paintModifier(): ComposeModifier {
    var m: ComposeModifier = ComposeModifier
    val shape = cornerRadius?.let { RoundedCornerShape(it.toSafeNonNegativeComposeDp()) } ?: RectangleShape
    backgroundBrush(this)?.let { m = m.background(it, shape) }
    val width = borderWidth
    if (width != null && width.value.isFinite() && width.value > 0f) {
        m = m.border(
            width = width.toSafeNonNegativeComposeDp(),
            color = borderColor?.toComposeColor() ?: ComposeColor.Transparent,
            shape = shape,
        )
    }
    return m
}

/**
 * Outermost visual layer for scale + opacity so paint (background/border)
 * transforms together with child content.
 */
internal fun visualLayer(modifier: BirchModifier, style: StyleSpec): ComposeModifier {
    val resolved = modifier.resolve()
    val scale = resolved.scale
    val alpha = style.opacity
    if (scale == null && (alpha == null || alpha >= 1f)) return ComposeModifier
    return ComposeModifier.graphicsLayer {
        if (scale != null) {
            scaleX = scale.scaleX
            scaleY = scale.scaleY
        }
        if (alpha != null) this.alpha = alpha
    }
}

/** Resolves logical and physical padding for Compose content padding. */
internal fun BirchModifier.contentPaddingOrNull(): PaddingValues? {
    val resolved = resolve()
    if (!resolved.hasAnyPadding) return null

    val logical = if (resolved.hasPadding) {
        val padding = resolved.padding
        PaddingValues(
            start = padding.start.toSafeNonNegativeComposeDp(),
            top = padding.top.toSafeNonNegativeComposeDp(),
            end = padding.end.toSafeNonNegativeComposeDp(),
            bottom = padding.bottom.toSafeNonNegativeComposeDp(),
        )
    } else {
        null
    }
    val absolute = if (resolved.hasAbsolutePadding) {
        val padding = resolved.absolutePadding
        PaddingValues.Absolute(
            left = padding.left.toSafeNonNegativeComposeDp(),
            top = padding.top.toSafeNonNegativeComposeDp(),
            right = padding.right.toSafeNonNegativeComposeDp(),
            bottom = padding.bottom.toSafeNonNegativeComposeDp(),
        )
    } else {
        null
    }
    return when {
        logical == null -> absolute
        absolute == null -> logical
        else -> CombinedPaddingValues(logical, absolute)
    }
}

private class CombinedPaddingValues(
    private val logical: PaddingValues,
    private val absolute: PaddingValues,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): ComposeDp =
        sum(logical.calculateLeftPadding(layoutDirection), absolute.calculateLeftPadding(layoutDirection))

    override fun calculateRightPadding(layoutDirection: LayoutDirection): ComposeDp =
        sum(logical.calculateRightPadding(layoutDirection), absolute.calculateRightPadding(layoutDirection))

    override fun calculateTopPadding(): ComposeDp =
        sum(logical.calculateTopPadding(), absolute.calculateTopPadding())

    override fun calculateBottomPadding(): ComposeDp =
        sum(logical.calculateBottomPadding(), absolute.calculateBottomPadding())

    private fun sum(first: ComposeDp, second: ComposeDp): ComposeDp =
        (first.value.toDouble() + second.value.toDouble()).coerceAtMost(Float.MAX_VALUE.toDouble()).toFloat().dp
}

/** Applies the resolved width and height. */
internal fun BirchModifier.toComposeSizeModifier(): ComposeModifier {
    val resolved = resolve()
    var m: ComposeModifier = ComposeModifier
    if (resolved.hasExplicitWidth) m = m.width(resolved.width.toSafeNonNegativeComposeDp())
    if (resolved.hasExplicitHeight) m = m.height(resolved.height.toSafeNonNegativeComposeDp())
    return m
}

@Composable
internal fun BirchModifier.toComposeSafeAreaModifier(): ComposeModifier {
    val resolved = resolve()
    return ComposeModifier.withSafeArea(resolved.safeArea)
}

@Composable
private fun ComposeModifier.withSafeArea(safeArea: ResolvedSafeArea): ComposeModifier {
    if (!safeArea.isAny) return this

    var sides: WindowInsetsSides? = null
    fun include(side: WindowInsetsSides) {
        sides = sides?.plus(side) ?: side
    }
    if (safeArea.top) include(WindowInsetsSides.Top)
    if (safeArea.bottom) include(WindowInsetsSides.Bottom)
    if (safeArea.start) include(WindowInsetsSides.Start)
    if (safeArea.end) include(WindowInsetsSides.End)

    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    return windowInsetsPadding(insets.only(checkNotNull(sides)))
}

/** Applies resolved padding and safe-area insets inside the painted border-box. */
@Composable
internal fun BirchModifier.toComposeInsetModifier(): ComposeModifier {
    val resolved = resolve()
    var m: ComposeModifier = ComposeModifier
    if (resolved.hasPadding) {
        val padding = resolved.padding
        m = m.padding(
            start = padding.start.toSafeNonNegativeComposeDp(),
            top = padding.top.toSafeNonNegativeComposeDp(),
            end = padding.end.toSafeNonNegativeComposeDp(),
            bottom = padding.bottom.toSafeNonNegativeComposeDp(),
        )
    }
    if (resolved.hasAbsolutePadding) {
        val padding = resolved.absolutePadding
        m = m.absolutePadding(
            left = padding.left.toSafeNonNegativeComposeDp(),
            top = padding.top.toSafeNonNegativeComposeDp(),
            right = padding.right.toSafeNonNegativeComposeDp(),
            bottom = padding.bottom.toSafeNonNegativeComposeDp(),
        )
    }
    return m.withSafeArea(resolved.safeArea)
}

/** Complete border-box Compose modifier stack for a Birch widget. */
@Composable
internal fun birchBoxModifier(
    modifier: BirchModifier,
    style: StyleSpec,
    isForeignHost: Boolean = false,
): ComposeModifier =
    ComposeModifier
        .birchChildLayoutData(modifier, isForeignHost = isForeignHost)
        .then(visualLayer(modifier, style))
        .then(modifier.toComposeSizeModifier())
        .then(style.paintModifier())
        .then(modifier.toComposeInsetModifier())

internal fun Alignment.toComposeHorizontalAlignment(): androidx.compose.ui.Alignment.Horizontal =
    when (this) {
        Alignment.Start,
        Alignment.Fill,
        -> androidx.compose.ui.Alignment.Start
        Alignment.Center -> androidx.compose.ui.Alignment.CenterHorizontally
        Alignment.End -> androidx.compose.ui.Alignment.End
    }

internal fun Alignment.toComposeVerticalAlignment(): androidx.compose.ui.Alignment.Vertical =
    when (this) {
        Alignment.Start,
        Alignment.Fill,
        -> androidx.compose.ui.Alignment.Top
        Alignment.Center -> androidx.compose.ui.Alignment.CenterVertically
        Alignment.End -> androidx.compose.ui.Alignment.Bottom
    }

internal fun Alignment2D.toComposeAlignment(): androidx.compose.ui.Alignment =
    when (this) {
        Alignment2D.TopStart -> androidx.compose.ui.Alignment.TopStart
        Alignment2D.TopCenter -> androidx.compose.ui.Alignment.TopCenter
        Alignment2D.TopEnd -> androidx.compose.ui.Alignment.TopEnd
        Alignment2D.CenterStart -> androidx.compose.ui.Alignment.CenterStart
        Alignment2D.Center -> androidx.compose.ui.Alignment.Center
        Alignment2D.CenterEnd -> androidx.compose.ui.Alignment.CenterEnd
        Alignment2D.BottomStart -> androidx.compose.ui.Alignment.BottomStart
        Alignment2D.BottomCenter -> androidx.compose.ui.Alignment.BottomCenter
        Alignment2D.BottomEnd -> androidx.compose.ui.Alignment.BottomEnd
    }

internal fun Arrangement.toVerticalComposeArrangement():
    androidx.compose.foundation.layout.Arrangement.Vertical =
    when (this) {
        is Arrangement.SpacedBy ->
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toComposeDp())
        is Arrangement.Start ->
            androidx.compose.foundation.layout.Arrangement.Top
        is Arrangement.End ->
            androidx.compose.foundation.layout.Arrangement.Bottom
        is Arrangement.Center ->
            androidx.compose.foundation.layout.Arrangement.Center
        is Arrangement.SpaceBetween ->
            androidx.compose.foundation.layout.Arrangement.SpaceBetween
        is Arrangement.SpaceAround ->
            androidx.compose.foundation.layout.Arrangement.SpaceAround
        is Arrangement.SpaceEvenly ->
            androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }

internal fun Arrangement.toHorizontalComposeArrangement():
    androidx.compose.foundation.layout.Arrangement.Horizontal =
    when (this) {
        is Arrangement.SpacedBy ->
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toComposeDp())
        is Arrangement.Start ->
            androidx.compose.foundation.layout.Arrangement.Start
        is Arrangement.End ->
            androidx.compose.foundation.layout.Arrangement.End
        is Arrangement.Center ->
            androidx.compose.foundation.layout.Arrangement.Center
        is Arrangement.SpaceBetween ->
            androidx.compose.foundation.layout.Arrangement.SpaceBetween
        is Arrangement.SpaceAround ->
            androidx.compose.foundation.layout.Arrangement.SpaceAround
        is Arrangement.SpaceEvenly ->
            androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    }
