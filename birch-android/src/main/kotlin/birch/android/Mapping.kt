package birch.android

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier as AndroidxModifier
import birch.core.BirchNode
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontFamily
import birch.core.ui.FontWeight
import birch.core.ui.GrowElement
import birch.core.ui.Modifier as BirchModifier
import birch.core.ui.PaddingElement
import birch.core.ui.SafeAreaElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.TextAlign
import birch.core.ui.TextStyle
import birch.core.ui.elements
import birch.core.style.Paint
import birch.core.style.StyleSpec

/** Birch [Dp] -> Compose Dp. */
internal fun Dp.toCompose(): androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(value)

internal fun Color.toCompose(): androidx.compose.ui.graphics.Color =
    androidx.compose.ui.graphics.Color(red, green, blue, alpha)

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

internal fun TextStyle.toComposeTextStyle(): androidx.compose.ui.text.TextStyle {
    val lineSize: androidx.compose.ui.unit.TextUnit =
        if (fontSize.isSpecified) fontSize.value.sp else androidx.compose.ui.unit.TextUnit.Unspecified
    val lineHeightValue: androidx.compose.ui.unit.TextUnit =
        if (lineHeight.isSpecified) lineHeight.value.sp else androidx.compose.ui.unit.TextUnit.Unspecified
    val alignment: androidx.compose.ui.text.style.TextAlign =
        textAlign?.toCompose() ?: androidx.compose.ui.text.style.TextAlign.Unspecified
    return androidx.compose.ui.text.TextStyle(
        fontSize = lineSize,
        fontWeight = fontWeight?.toCompose(),
        fontFamily = fontFamily?.toCompose(),
        textAlign = alignment,
        lineHeight = lineHeightValue,
        color = color?.toCompose() ?: androidx.compose.ui.graphics.Color.Unspecified,
    )
}

/** StyleSpec paint (background, border, corner radius) as a Compose modifier.
 *  Applied before the structural modifier so, like CSS, the paint covers padding. */
internal fun StyleSpec.paintModifier(): AndroidxModifier {
    var m: AndroidxModifier = AndroidxModifier
    val shape = cornerRadius?.let { RoundedCornerShape(it.toCompose()) } ?: RectangleShape
    backgroundBrush(this)?.let { m = m.background(it, shape) }
    val width = borderWidth
    if (width != null && width.value > 0f) {
        m = m.border(
            width = width.toCompose(),
            color = borderColor?.toCompose() ?: androidx.compose.ui.graphics.Color.Transparent,
            shape = shape,
        )
    }
    return m
}

/**
 * Visual transforms as the OUTERMOST layer: scale and opacity must wrap the
 * paint (background/border) too, or a scaled box keeps an unscaled background
 * and an opacity fade never dims the background — exactly what CSS `scale` /
 * `opacity` do on web. `BirchModifier.background(...).graphicsLayer{...}` does NOT
 * transform the background: modifiers earlier in the chain draw outside the
 * layer.
 */
@Composable
internal fun BirchNode.visualLayer(): AndroidxModifier {
    val scale = modifier.elements().filterIsInstance<ScaleElement>().firstOrNull()
    val alpha = style.opacity
    if (scale == null && (alpha == null || alpha >= 1f)) return AndroidxModifier
    return AndroidxModifier.graphicsLayer {
        if (scale != null) {
            scaleX = scale.scaleX
            scaleY = scale.scaleY
        }
        if (alpha != null) this.alpha = alpha
    }
}

/** Birch structural [BirchModifier] -> Compose [AndroidxModifier]. */
@Composable
internal fun BirchModifier.toAndroidxModifier(): AndroidxModifier {
    var m: AndroidxModifier = AndroidxModifier
    // SizeElements are consolidated and applied once: `BirchModifier.width(w).height(h)`
    // produces two Birch SizeElements, and rebuilding two chained fixed-size
    // modifiers every animation frame is both wasteful and a positional-diffing
    // edge case in Compose's modifier update pass.
    var width: androidx.compose.ui.unit.Dp? = null
    var height: androidx.compose.ui.unit.Dp? = null
    fun applySize() {
        width?.let { m = m.width(it) }
        height?.let { m = m.height(it) }
        width = null
        height = null
    }
    for (element in elements()) {
        when (element) {
            is PaddingElement -> {
                applySize()
                m = m.padding(
                    start = element.padding.left.toCompose(),
                    top = element.padding.top.toCompose(),
                    end = element.padding.right.toCompose(),
                    bottom = element.padding.bottom.toCompose(),
                )
            }
            is SizeElement -> {
                // Later elements win per axis (same as the other renderers).
                if (element.width.isSpecified) width = element.width.toCompose()
                if (element.height.isSpecified) height = element.height.toCompose()
            }
            // Visual-only scale is applied by visualLayer() (outermost) so it
            // transforms the paint as well — nothing to do here.
            is ScaleElement -> Unit
            // System safe areas (status bar / cutout / nav bar) via Compose's
            // native inset padding, restricted to the opted-in sides.
            is SafeAreaElement -> {
                var sides: androidx.compose.foundation.layout.WindowInsetsSides? = null
                fun include(s: androidx.compose.foundation.layout.WindowInsetsSides) {
                    sides = sides?.plus(s) ?: s
                }
                if (element.top) include(androidx.compose.foundation.layout.WindowInsetsSides.Top)
                if (element.bottom) include(androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
                if (element.start) include(androidx.compose.foundation.layout.WindowInsetsSides.Left)
                if (element.end) include(androidx.compose.foundation.layout.WindowInsetsSides.Right)
                sides?.let {
                    // systemBars + displayCutout, deliberately NOT safeDrawing:
                    // the keyboard (IME) is transient and shouldn't reserve layout
                    // room in the app's root.
                    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    m = m.windowInsetsPadding(insets.only(it))
                }
            }
            // Weight requires layout scope; Android containers handle GrowElement inline.
            is GrowElement -> Unit
        }
    }
    applySize()
    return m
}

/** Birch [birch.core.style.Paint] -> Compose brush. */
internal fun backgroundBrush(spec: StyleSpec): Brush? = when (val p = spec.background) {
    is Paint.Solid -> SolidColor(p.color.toCompose())
    // v1: gradient angle is not expressed; Compose's linearGradient is axis-based.
    is Paint.Gradient -> Brush.linearGradient(p.colors.map { it.toCompose() })
    is Paint.Glass -> SolidColor(androidx.compose.ui.graphics.Color(1f, 1f, 1f, 0.22f))
    null -> null
}
