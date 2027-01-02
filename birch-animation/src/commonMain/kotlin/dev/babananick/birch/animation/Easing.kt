package dev.babananick.birch.animation

import androidx.compose.runtime.Immutable
import dev.babananick.birch.core.widgets.OverlayEasing

/**
 * A time→progress curve, [0f, 1f] in → [0f, 1f] out (overshoot may exceed 1 for
 * under-damped springs at the spec level, but easings stay in range).
 */
@Immutable
public fun interface Easing {
    public fun transform(fraction: Float): Float
}

@Immutable
public data object LinearEasing : Easing {
    override fun transform(fraction: Float): Float = fraction
}

/** Material standard curve: cubic-bezier(0.4, 0.0, 0.2, 1.0). */
@Immutable
public data object FastOutSlowInEasing : Easing by CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** Decelerating exit: cubic-bezier(0.0, 0.0, 0.58, 1.0). */
@Immutable
public data object EaseOutEasing : Easing by CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * A CSS/Compose-style cubic-bezier easing solved by numeric root-finding on the
 * x(t) parameterization — the same curves web and iOS use.
 */
@Immutable
public data class CubicBezierEasing(
    private val x1: Float,
    private val y1: Float,
    private val x2: Float,
    private val y2: Float,
) : Easing {

    private val delegate: OverlayEasing = OverlayEasing.cubicBezier(x1, y1, x2, y2)

    override fun transform(fraction: Float): Float = delegate.transform(fraction)
}
