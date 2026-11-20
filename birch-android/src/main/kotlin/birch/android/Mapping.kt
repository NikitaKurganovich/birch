package birch.android

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier as ComposeModifier
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontFamily
import birch.core.ui.FontWeight
import birch.core.ui.GrowElement
import birch.core.ui.Modifier
import birch.core.ui.PaddingElement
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

/** Birch structural [Modifier] -> Compose [ComposeModifier]. */
internal fun Modifier.toComposeModifier(): ComposeModifier {
    var m: ComposeModifier = ComposeModifier
    for (element in elements()) {
        when (element) {
            is PaddingElement -> m = m.padding(
                start = element.padding.left.toCompose(),
                top = element.padding.top.toCompose(),
                end = element.padding.right.toCompose(),
                bottom = element.padding.bottom.toCompose(),
            )
            is SizeElement -> {
                if (element.width.isSpecified) m = m.width(element.width.toCompose())
                if (element.height.isSpecified) m = m.height(element.height.toCompose())
            }
            // Visual-only scale around the layout center; layout is untouched.
            is ScaleElement -> m = m.graphicsLayer {
                scaleX = element.scaleX
                scaleY = element.scaleY
            }
            // Weight requires layout scope; Android containers handle GrowElement inline.
            is GrowElement -> Unit
        }
    }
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
