package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable
import kotlin.jvm.JvmInline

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
    val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
    val r = (red.coerceIn(0f, 1f) * 255f).toInt()
    val g = (green.coerceIn(0f, 1f) * 255f).toInt()
    val b = (blue.coerceIn(0f, 1f) * 255f).toInt()
    return Color(((a shl 24) or (r shl 16) or (g shl 8) or b).toUInt())
}

public fun Color(red: Int, green: Int, blue: Int, alpha: Float = 1f): Color =
    Color(alpha, red / 255f, green / 255f, blue / 255f)

public enum class FontWeight {
    Thin, ExtraLight, Light, Normal, Medium, SemiBold, Bold, ExtraBold, Black
}

public enum class FontFamily { Default, Serif, Monospace }

public enum class TextAlign { Start, Center, End }

/** Text appearance. Color is resolved through [dev.babananick.birch.core.style.StyleSpec] unless set here. */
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
    )
}

/** Structural insets — layout, not paint; the strict counterpart of [dev.babananick.birch.core.ui.Modifier.padding]. */
@Immutable
public data class Padding(
    public val left: Dp = Dp.Zero,
    public val top: Dp = Dp.Zero,
    public val right: Dp = Dp.Zero,
    public val bottom: Dp = Dp.Zero,
) {
    public val horizontal: Dp get() = left + right
    public val vertical: Dp get() = top + bottom

    public companion object {
        public val Zero: Padding = Padding()
    }
}
