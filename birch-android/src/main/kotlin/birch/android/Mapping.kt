package birch.android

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
import androidx.compose.ui.Modifier as AndroidxModifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import birch.core.BirchNode
import birch.core.style.Paint
import birch.core.style.StyleSpec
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
internal fun BirchNode.visualLayer(): AndroidxModifier {
    val scale = modifier.elements().filterIsInstance<ScaleElement>().lastOrNull()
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

/** Extracts summed [PaddingElement]s as [PaddingValues] for widgets (like Material Button) that take contentPadding. */
internal fun BirchModifier.contentPaddingOrNull(): PaddingValues? {
    var left = 0f
    var top = 0f
    var right = 0f
    var bottom = 0f
    var hasPadding = false
    for (element in elements()) {
        if (element is PaddingElement) {
            left += element.padding.left.value
            top += element.padding.top.value
            right += element.padding.right.value
            bottom += element.padding.bottom.value
            hasPadding = true
        }
    }
    return if (hasPadding) {
        PaddingValues(start = left.dp, top = top.dp, end = right.dp, bottom = bottom.dp)
    } else {
        null
    }
}

/** Only the consolidated width/height [SizeElement]s (used before `verticalScroll`). */
internal fun BirchModifier.toAndroidxSizeModifier(): AndroidxModifier {
    var width: androidx.compose.ui.unit.Dp? = null
    var height: androidx.compose.ui.unit.Dp? = null
    for (element in elements()) {
        if (element is SizeElement) {
            if (element.width.isSpecified) width = element.width.toCompose()
            if (element.height.isSpecified) height = element.height.toCompose()
        }
    }
    var m: AndroidxModifier = AndroidxModifier
    width?.let { m = m.width(it) }
    height?.let { m = m.height(it) }
    return m
}

/** Only the [PaddingElement] and [SafeAreaElement] insets (used after `verticalScroll`). */
@Composable
internal fun BirchModifier.toAndroidxInsetModifier(): AndroidxModifier =
    toAndroidxModifier(includeSize = false, includePadding = true)

/** Birch structural [BirchModifier] -> Compose [AndroidxModifier]. */
@Composable
internal fun BirchModifier.toAndroidxModifier(
    includeSize: Boolean = true,
    includePadding: Boolean = true,
): AndroidxModifier {
    var m: AndroidxModifier = AndroidxModifier
    // SizeElements are consolidated and applied once: `BirchModifier.width(w).height(h)`
    // produces two Birch SizeElements, and rebuilding two chained fixed-size
    // modifiers every animation frame is both wasteful and a positional-diffing
    // edge case in Compose's modifier update pass.
    var width: androidx.compose.ui.unit.Dp? = null
    var height: androidx.compose.ui.unit.Dp? = null
    fun applySize() {
        if (includeSize) {
            width?.let { m = m.width(it) }
            height?.let { m = m.height(it) }
        }
        width = null
        height = null
    }
    for (element in elements()) {
        when (element) {
            is PaddingElement -> {
                applySize()
                if (includePadding) {
                    m = m.padding(
                        start = element.padding.left.toCompose(),
                        top = element.padding.top.toCompose(),
                        end = element.padding.right.toCompose(),
                        bottom = element.padding.bottom.toCompose(),
                    )
                }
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
                applySize()
                var sides: WindowInsetsSides? = null
                fun include(s: WindowInsetsSides) {
                    sides = sides?.plus(s) ?: s
                }
                if (element.top) include(WindowInsetsSides.Top)
                if (element.bottom) include(WindowInsetsSides.Bottom)
                if (element.start) include(WindowInsetsSides.Start)
                if (element.end) include(WindowInsetsSides.End)
                sides?.let {
                    // systemBars + displayCutout, deliberately NOT safeDrawing:
                    // the keyboard (IME) is transient and shouldn't reserve layout
                    // room in the app's root.
                    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    m = m.windowInsetsPadding(insets.only(it))
                }
            }
            // Weight and Box align require layout scope; Android containers handle them inline.
            is GrowElement -> Unit
            else -> Unit
        }
    }
    applySize()
    return m
}

/** Birch [birch.core.style.Paint] -> Compose brush. */
internal fun backgroundBrush(spec: StyleSpec): Brush? = when (val p = spec.background) {
    is Paint.Solid -> SolidColor(p.color.toCompose())
    // v1: gradient angle is not expressed; Compose's linearGradient is axis-based.
    is Paint.Gradient -> when (p.colors.size) {
        0 -> null
        1 -> SolidColor(p.colors[0].toCompose())
        else -> Brush.linearGradient(p.colors.map { it.toCompose() })
    }
    is Paint.Glass -> SolidColor(androidx.compose.ui.graphics.Color(1f, 1f, 1f, 0.22f))
    null -> null
}
