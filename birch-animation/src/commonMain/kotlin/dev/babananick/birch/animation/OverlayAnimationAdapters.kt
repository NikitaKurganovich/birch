package dev.babananick.birch.animation

import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayEasing

/** Adapts a `birch-animation` [Easing] into an [OverlayEasing]. */
public fun Easing.toOverlayEasing(): OverlayEasing = OverlayEasing { fraction -> transform(fraction) }

/** Builds an [OverlayAnimation.Fade] from this [TweenSpec] and optional [exit] spec. */
public fun TweenSpec<Float>.toOverlayFade(
    exit: TweenSpec<Float> = this,
): OverlayAnimation.Fade = OverlayAnimation.Fade(
    enterDurationMillis = durationMillis,
    exitDurationMillis = exit.durationMillis,
    easing = easing.toOverlayEasing(),
)

/** Builds an [OverlayAnimation.ScaleFade] from this [TweenSpec] and optional [exit] spec. */
public fun TweenSpec<Float>.toOverlayScaleFade(
    initialScale: Float = 0.92f,
    exit: TweenSpec<Float> = this,
): OverlayAnimation.ScaleFade = OverlayAnimation.ScaleFade(
    initialScale = initialScale,
    enterDurationMillis = durationMillis,
    exitDurationMillis = exit.durationMillis,
    easing = easing.toOverlayEasing(),
)

/** Builds an [OverlayAnimation.SlideFromBottom] from this [TweenSpec] and optional [exit] spec. */
public fun TweenSpec<Float>.toOverlaySlideFromBottom(
    exit: TweenSpec<Float> = this,
): OverlayAnimation.SlideFromBottom = OverlayAnimation.SlideFromBottom(
    enterDurationMillis = durationMillis,
    exitDurationMillis = exit.durationMillis,
    easing = easing.toOverlayEasing(),
)
