package dev.babananick.birch.core.style

import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.TextStyle

/**
 * How a surface is painted. Mapped per renderer:
 *  - web: CSS background / `backdrop-filter`
 *  - iOS: `UIColor` / `UIVisualEffectView` + `UIGlassEffect` (iOS 26)
 *  - GTK4: `GtkCssProvider` fills / translucent fill for glass
 *  - Android mirror: Compose `Brush` / scrim approximation
 */
@Immutable
public sealed interface Paint {
    @Immutable
    public data class Solid(public val color: Color) : Paint
    @Immutable
    public data class Gradient(public val colors: List<Color>, public val angleDegrees: Float = 0f) : Paint
    @Immutable
    public data object Glass : Paint
}

/** Sugar for [Paint.Solid]: `style { background = SolidColor(Color.Red) }`. */
public fun SolidColor(color: Color): Paint.Solid = Paint.Solid(color)

/**
 * The resolved paint record a renderer consumes. Built via [style] { } or a theme's
 * `style(key) { }`; precedence is inline > theme component default > renderer fallback.
 */
@Immutable
public data class StyleSpec(
    public val background: Paint? = null,
    public val foreground: Color? = null,
    public val cornerRadius: Dp? = null,
    public val borderWidth: Dp? = null,
    public val borderColor: Color? = null,
    public val textStyle: TextStyle? = null,
    public val opacity: Float? = null,
) {
    /** [over] wins on every set field. */
    public fun merge(over: StyleSpec): StyleSpec = StyleSpec(
        background = over.background ?: background,
        foreground = over.foreground ?: foreground,
        cornerRadius = over.cornerRadius ?: cornerRadius,
        borderWidth = over.borderWidth ?: borderWidth,
        borderColor = over.borderColor ?: borderColor,
        textStyle = when {
            textStyle == null -> over.textStyle
            over.textStyle == null -> textStyle
            else -> textStyle.merge(over.textStyle)
        },
        opacity = over.opacity ?: opacity,
    )
}

/** Marker for the style DSL. */
@DslMarker
public annotation class BirchStyleDsl

@BirchStyleDsl
public class StyleBuilder internal constructor() {
    public var background: Paint? = null
    public var foreground: Color? = null
    public var cornerRadius: Dp? = null
    public var borderWidth: Dp? = null
    public var borderColor: Color? = null
    public var textStyle: TextStyle? = null
    public var opacity: Float? = null

    public fun background(color: Color) {
        background = SolidColor(color)
    }

    internal fun build(): StyleSpec = StyleSpec(
        background = background,
        foreground = foreground,
        cornerRadius = cornerRadius,
        borderWidth = borderWidth,
        borderColor = borderColor,
        textStyle = textStyle,
        opacity = opacity,
    )
}

/** Builds an inline [StyleSpec]: `style { background(Color.Red); cornerRadius(12.dp) }`. */
public fun style(block: StyleBuilder.() -> Unit): StyleSpec = StyleBuilder().apply(block).build()
