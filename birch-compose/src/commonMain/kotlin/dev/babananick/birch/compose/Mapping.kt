package dev.babananick.birch.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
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
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.ResolvedSafeArea
import dev.babananick.birch.core.ui.TextAlign
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.widgets.OverlayVisualTransform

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
internal fun TextStyle.toComposeTextStyle(
    colorOverride: ComposeColor? = null,
): androidx.compose.ui.text.TextStyle {
    if (this == TextStyle.Default && (colorOverride == null || colorOverride == ComposeColor.Unspecified)) {
        return androidx.compose.ui.text.TextStyle.Default
    }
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
        color = colorOverride ?: color?.toComposeColor() ?: ComposeColor.Unspecified,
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
internal fun visualLayer(resolved: ResolvedModifier, style: StyleSpec): ComposeModifier {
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

/**
 * Single combined hardware layer for overlay surfaces (scale + opacity + overlay animation).
 */
internal fun overlayVisualLayer(
    resolved: ResolvedModifier,
    style: StyleSpec,
    visual: OverlayVisualTransform,
): ComposeModifier {
    val scale = resolved.scale
    val baseAlpha = style.opacity ?: 1f
    val combinedAlpha = baseAlpha * visual.alpha
    val combinedScaleX = (scale?.scaleX ?: 1f) * visual.scale
    val combinedScaleY = (scale?.scaleY ?: 1f) * visual.scale
    if (combinedAlpha >= 1f && combinedScaleX == 1f && combinedScaleY == 1f && visual.slideYFraction == 0f) {
        return ComposeModifier
    }
    return ComposeModifier.graphicsLayer {
        alpha = combinedAlpha
        scaleX = combinedScaleX
        scaleY = combinedScaleY
        translationY = visual.slideYFraction * size.height
    }
}

/** Resolves logical and physical padding for Compose content padding. */
internal fun ResolvedModifier.contentPaddingOrNull(): PaddingValues? =
    if (hasAnyPadding) {
        ResolvedPaddingValues(
            leftLtr = resolvedLeft(isRtl = false),
            rightLtr = resolvedRight(isRtl = false),
            leftRtl = resolvedLeft(isRtl = true),
            rightRtl = resolvedRight(isRtl = true),
            top = resolvedTop,
            bottom = resolvedBottom,
        )
    } else {
        null
    }

@Immutable
private data class ResolvedPaddingValues(
    val leftLtr: Float,
    val rightLtr: Float,
    val leftRtl: Float,
    val rightRtl: Float,
    val top: Float,
    val bottom: Float,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): ComposeDp =
        (if (layoutDirection == LayoutDirection.Rtl) leftRtl else leftLtr).dp

    override fun calculateRightPadding(layoutDirection: LayoutDirection): ComposeDp =
        (if (layoutDirection == LayoutDirection.Rtl) rightRtl else rightLtr).dp

    override fun calculateTopPadding(): ComposeDp = top.dp
    override fun calculateBottomPadding(): ComposeDp = bottom.dp
}

@Composable
internal fun rememberResolvedModifier(modifier: BirchModifier): ResolvedModifier =
    remember(modifier) { modifier.resolve() }

/** Applies the resolved width and height. */
internal fun ResolvedModifier.toComposeSizeModifier(): ComposeModifier {
    var m: ComposeModifier = ComposeModifier
    if (hasExplicitWidth) m = m.width(width.toSafeNonNegativeComposeDp())
    if (hasExplicitHeight) m = m.height(height.toSafeNonNegativeComposeDp())
    return m
}

@Composable
internal fun ResolvedModifier.toComposeSafeAreaModifier(): ComposeModifier =
    ComposeModifier.withSafeArea(safeArea)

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
internal fun ResolvedModifier.toComposeInsetModifier(): ComposeModifier {
    val paddingValues = contentPaddingOrNull()
    val padded = if (paddingValues == null) ComposeModifier else ComposeModifier.padding(paddingValues)
    return padded.withSafeArea(safeArea)
}

/** Complete border-box Compose modifier stack for a Birch widget. */
@Composable
internal fun birchBoxModifier(
    modifier: BirchModifier,
    style: StyleSpec,
    isForeignHost: Boolean = false,
    extraBeforeInset: ComposeModifier = ComposeModifier,
): ComposeModifier {
    val resolved = rememberResolvedModifier(modifier)
    val base = remember(resolved, style, isForeignHost, extraBeforeInset) {
        var m: ComposeModifier = ComposeModifier
            .birchChildLayoutData(resolved, isForeignHost = isForeignHost)
            .then(visualLayer(resolved, style))
            .then(resolved.toComposeSizeModifier())
            .then(style.paintModifier())
            .then(extraBeforeInset)
        resolved.contentPaddingOrNull()?.let { m = m.padding(it) }
        m
    }
    return if (resolved.safeArea.isAny) base.withSafeArea(resolved.safeArea) else base
}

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
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toSafeNonNegativeComposeDp())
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
            androidx.compose.foundation.layout.Arrangement.spacedBy(space.toSafeNonNegativeComposeDp())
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
