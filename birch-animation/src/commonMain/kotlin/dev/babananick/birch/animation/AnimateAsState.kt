package dev.babananick.birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember

/**
 * State-based animation API (ROADMAP E2). Each helper holds an `Animatable` in
 * the composition and animates toward the target whenever it (or the spec)
 * changes; mid-flight retargeting interrupts smoothly from the current value.
 */

import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp

/** Convenience factories (type is inferred from use). */
public fun <T> tween(
    durationMillis: Int = 300,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing,
): TweenSpec<T> = TweenSpec(durationMillis, delayMillis, easing)

public fun <T> spring(
    dampingRatio: Float = Spring.DefaultDampingRatio,
    stiffness: Float = Spring.DefaultStiffness,
    visibilityThreshold: T? = null,
): SpringSpec<T> = SpringSpec(dampingRatio, stiffness, visibilityThreshold)

public fun <T> snap(delayMillis: Int = 0): SnapSpec<T> = SnapSpec(delayMillis)

@Composable
public fun animateFloatAsState(
    targetValue: Float,
    spec: AnimationSpec<Float> = spring(),
): State<Float> = animateValueAsState(targetValue, FloatToVector, spec)

@Composable
public fun animateColorAsState(
    targetValue: Color,
    spec: AnimationSpec<Color> = spring(),
): State<Color> = animateValueAsState(targetValue, ColorToVector, spec)

@Composable
public fun animateDpAsState(
    targetValue: Dp,
    spec: AnimationSpec<Dp> = spring(),
): State<Dp> = animateValueAsState(targetValue, DpToVector, spec)

@Composable
public fun <T> animateValueAsState(
    targetValue: T,
    converter: TwoWayConverter<T>,
    spec: AnimationSpec<T>,
): State<T> {
    // The key includes targetValue so a change launches a new animation; the
    // remembered Animatable carries the current value across recompositions.
    val anim = remember { Animatable(targetValue, converter) }
    LaunchedEffect(targetValue, spec) {
        if (anim.value != targetValue || anim.isRunning) {
            anim.animateTo(targetValue, spec)
        }
    }
    return anim
}
