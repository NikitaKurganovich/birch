package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable
import kotlin.jvm.JvmInline
import kotlin.math.roundToInt

/**
 * Density-independent length unit. Deliberately Birch-owned (not `androidx.compose.ui.unit.Dp`)
 * so the core has no dependency on compose-ui and every renderer maps it natively.
 */
@JvmInline
public value class Dp(public val value: Float) {
    public operator fun plus(other: Dp): Dp = Dp(value + other.value)
    public operator fun minus(other: Dp): Dp = Dp(value - other.value)
    public operator fun times(factor: Float): Dp = Dp(value * factor)
    public val isSpecified: Boolean get() = !value.isNaN()

    public companion object {
        public val Zero: Dp = Dp(0f)
        public val Unspecified: Dp = Dp(Float.NaN)
    }
}

public val Float.dp: Dp get() = Dp(this)
public val Int.dp: Dp get() = Dp(toFloat())

/** Simple ARGB color (0xAARRGGBB). */
@JvmInline
public value class Color(public val argb: UInt) {
    public val alpha: Float get() = ((argb shr 24) and 0xFFu).toFloat() / 255f
    public val red: Float get() = ((argb shr 16) and 0xFFu).toFloat() / 255f
    public val green: Float get() = ((argb shr 8) and 0xFFu).toFloat() / 255f
    public val blue: Float get() = (argb and 0xFFu).toFloat() / 255f

    public fun copy(
        alpha: Float = this.alpha,
        red: Float = this.red,
        green: Float = this.green,
        blue: Float = this.blue,
    ): Color = Color(alpha, red, green, blue)

    public companion object {
        public val Transparent: Color = Color(0x00000000u)
        public val Black: Color = Color(0xFF000000u)
        public val White: Color = Color(0xFFFFFFFFu)
    }
}

public fun Color(alpha: Float, red: Float, green: Float, blue: Float): Color {
    val a = alpha.toChannelByte()
    val r = red.toChannelByte()
    val g = green.toChannelByte()
    val b = blue.toChannelByte()
    return Color(((a shl 24) or (r shl 16) or (g shl 8) or b).toUInt())
}

private fun Float.toChannelByte(): Int =
    if (isNaN()) 0 else (coerceIn(0f, 1f) * 255f).roundToInt()

public fun Color(red: Int, green: Int, blue: Int, alpha: Float = 1f): Color =
    Color(alpha, red / 255f, green / 255f, blue / 255f)

public enum class FontWeight {
    Thin, ExtraLight, Light, Normal, Medium, SemiBold, Bold, ExtraBold, Black
}

public enum class FontFamily { Default, Serif, Monospace }

public enum class TextAlign { Start, Center, End }

/**
 * Text appearance. On [dev.babananick.birch.core.widgets.Text], color precedence is explicit
 * `textStyle.color`, inline `style.foreground`, inline `style.textStyle.color`, inherited
 * container foreground (`Button`, overlays, or explicit inline container `style.foreground`),
 * inherited container `textStyle.color`, theme `DefaultStyleKeys.Text` foreground, theme
 * `DefaultStyleKeys.Text` text style color, then the platform default.
 *
 * On [dev.babananick.birch.core.BirchTextNode] directly, `resolveTextColor(node.textStyle, node.style)`
 * applies (`node.textStyle.color` > `style.foreground` > `style.textStyle.color`).
 */
@Immutable
public data class TextStyle(
    public val fontSize: Dp = Dp.Unspecified,
    public val fontWeight: FontWeight? = null,
    public val fontFamily: FontFamily? = null,
    public val color: Color? = null,
    public val textAlign: TextAlign? = null,
    public val lineHeight: Dp = Dp.Unspecified,
    /** Optional richer typeface source; when set it wins over [fontFamily]. */
    public val fontSource: FontSource? = null,
    public val letterSpacing: Dp = Dp.Unspecified,
) {
    /** Merges [over] onto this style; set fields win and unspecified fields inherit. */
    public fun merge(over: TextStyle): TextStyle = copy(
        fontSize = if (over.fontSize.isSpecified) over.fontSize else fontSize,
        fontWeight = over.fontWeight ?: fontWeight,
        fontFamily = over.fontFamily ?: fontFamily,
        color = over.color ?: color,
        textAlign = over.textAlign ?: textAlign,
        lineHeight = if (over.lineHeight.isSpecified) over.lineHeight else lineHeight,
        fontSource = when {
            over.fontSource != null -> over.fontSource
            over.fontFamily != null -> null
            else -> fontSource
        },
        letterSpacing = if (over.letterSpacing.isSpecified) over.letterSpacing else letterSpacing,
    )
}

/** Logical structural insets backing [Modifier.padding]. */
@Immutable
public data class Padding(
    public val start: Dp = Dp.Zero,
    public val top: Dp = Dp.Zero,
    public val end: Dp = Dp.Zero,
    public val bottom: Dp = Dp.Zero,
) {
    public val horizontal: Dp get() = start + end
    public val vertical: Dp get() = top + bottom

    public companion object {
        public val Zero: Padding = Padding()
    }
}

/** Physical (non-RTL-mirrored) structural insets backing [Modifier.absolutePadding]. */
@Immutable
public data class AbsolutePadding(
    public val left: Dp = Dp.Zero,
    public val top: Dp = Dp.Zero,
    public val right: Dp = Dp.Zero,
    public val bottom: Dp = Dp.Zero,
) {
    public val horizontal: Dp get() = left + right
    public val vertical: Dp get() = top + bottom

    public companion object {
        public val Zero: AbsolutePadding = AbsolutePadding()
    }
}
