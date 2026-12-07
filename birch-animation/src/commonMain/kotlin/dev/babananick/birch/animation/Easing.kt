package dev.babananick.birch.animation

import androidx.compose.runtime.Immutable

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

    init {
        require(x1 in 0f..1f && x2 in 0f..1f) {
            "CubicBezier control point X coordinates must be in [0, 1], got x1=$x1, x2=$x2"
        }
    }

    override fun transform(fraction: Float): Float {
        val x = fraction.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        // Solve x(t) = x for t by Newton-Raphson, falling back to bisection when
        // the derivative vanishes or Newton steps outside [0, 1].
        var t = x
        for (i in 0 until 8) {
            val dx = bezierX(t) - x
            if (dx.abs() <= 1e-6f) return bezierY(t)
            val slope = bezierXd(t)
            if (slope.abs() < 1e-6f) break
            t -= dx / slope
            if (t < 0f || t > 1f) break
        }
        if (t < 0f || t > 1f || (bezierX(t) - x).abs() > 1e-5f) {
            var lo = 0f
            var hi = 1f
            t = x
            repeat(24) {
                val mid = (lo + hi) / 2f
                if (bezierX(mid) < x) lo = mid else hi = mid
            }
            t = (lo + hi) / 2f
        }
        return bezierY(t)
    }

    private fun bezierX(t: Float): Float = cx * t + bx * t * t + ax * t * t * t
    private fun bezierXd(t: Float): Float = cx + 2f * bx * t + 3f * ax * t * t
    private fun bezierY(t: Float): Float = cy * t + by * t * t + ay * t * t * t

    private val cx = 3f * x1
    private val bx = 3f * (x2 - x1) - cx
    private val ax = 1f - cx - bx
    private val cy = 3f * y1
    private val by = 3f * (y2 - y1) - cy
    private val ay = 1f - cy - by
}

private fun Float.abs(): Float = if (this < 0f) -this else this
