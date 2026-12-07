package dev.babananick.birch.animation

import androidx.compose.runtime.MonotonicFrameClock
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.ui.Dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Smoothly scrolls [LazyListState] to item [index] positioned at [scrollOffset] dp
 * past the viewport start using [spec] on the active [MonotonicFrameClock].
 *
 * Supersedes any in-flight scroll animation on the same [LazyListState]. If no
 * renderer scroll driver is attached yet, falls back to [LazyListState.scrollToItem].
 */
public suspend fun LazyListState.animateScrollToItem(
    index: Int,
    scrollOffset: Float = 0f,
    spec: AnimationSpec<Float> = tween(),
) {
    val clampedIndex = index.coerceAtLeast(0)
    val clampedOffset = scrollOffset.coerceAtLeast(0f)
    val activeDriver = currentDriver()
    if (activeDriver == null) {
        scrollToItem(clampedIndex, clampedOffset)
        return
    }

    val token = beginScrollAnimation()
    setScrollInProgress(true)
    try {
        val start = activeDriver.currentScrollOffset
        val initialTarget = activeDriver.targetScrollOffsetFor(clampedIndex, clampedOffset)
        if (abs(initialTarget - start) < 0.5f) {
            activeDriver.scrollToItem(clampedIndex, clampedOffset)
            return
        }

        val clock = currentCoroutineContext()[MonotonicFrameClock]
            ?: error("animateScrollToItem requires a MonotonicFrameClock; every Birch host provides one.")

        when (spec) {
            is SnapSpec -> {
                if (spec.delayMillis > 0) delay(spec.delayMillis.toLong())
                if (!isScrollAnimationCurrent(token)) return
                activeDriver.scrollToItem(clampedIndex, clampedOffset)
            }
            is TweenSpec -> {
                if (spec.durationMillis == 0 && spec.delayMillis == 0) {
                    activeDriver.scrollToItem(clampedIndex, clampedOffset)
                    return
                }
                var startNanos = -1L
                val durationNanos = spec.durationMillis * 1_000_000L
                while (true) {
                    if (!isScrollAnimationCurrent(token)) return
                    val now = clock.withFrameNanos { it }
                    if (!isScrollAnimationCurrent(token)) return
                    if (startNanos < 0L) {
                        startNanos = now + spec.delayMillis * 1_000_000L
                        continue
                    }
                    val fraction = when {
                        now < startNanos -> 0f
                        durationNanos <= 0L -> 1f
                        else -> ((now - startNanos).toFloat() / durationNanos).coerceIn(0f, 1f)
                    }
                    val target = activeDriver.targetScrollOffsetFor(clampedIndex, clampedOffset)
                    val eased = spec.easing.transform(fraction)
                    val nextOffset = start + (target - start) * eased
                    activeDriver.scrollToAbsoluteOffset(nextOffset)
                    if (fraction >= 1f) {
                        activeDriver.scrollToItem(clampedIndex, clampedOffset)
                        return
                    }
                }
            }
            is SpringSpec -> {
                var pos = start.toDouble()
                var vel = 0.0
                var lastNanos = -1L
                val omega0 = sqrt(spec.stiffness.toDouble())
                val zeta = spec.dampingRatio.toDouble()
                val threshold = (spec.visibilityThreshold ?: 0.5f).toDouble()
                while (true) {
                    if (!isScrollAnimationCurrent(token)) return
                    val now = clock.withFrameNanos { it }
                    if (!isScrollAnimationCurrent(token)) return
                    if (lastNanos < 0L) {
                        lastNanos = now
                        continue
                    }
                    val dt = ((now - lastNanos).coerceAtLeast(0L)) / 1_000_000_000.0
                    lastNanos = now
                    val target = activeDriver.targetScrollOffsetFor(clampedIndex, clampedOffset).toDouble()
                    val (x1, v1) = stepAnalyticalSpring(pos - target, vel, dt, omega0, zeta)
                    pos = target + x1
                    vel = v1
                    activeDriver.scrollToAbsoluteOffset(pos.toFloat())
                    if (abs(target - pos) <= threshold && abs(vel) <= threshold) {
                        activeDriver.scrollToItem(clampedIndex, clampedOffset)
                        return
                    }
                }
            }
        }
    } finally {
        if (isScrollAnimationCurrent(token)) {
            setScrollInProgress(false)
        }
    }
}

/** Convenience overload taking a [Dp] offset past the start of item [index]. */
public suspend fun LazyListState.animateScrollToItem(
    index: Int,
    scrollOffset: Dp,
    spec: AnimationSpec<Float> = tween(),
) {
    animateScrollToItem(index, scrollOffset.value, spec)
}
