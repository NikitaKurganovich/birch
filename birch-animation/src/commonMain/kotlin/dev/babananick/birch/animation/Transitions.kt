package dev.babananick.birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.widgets.Box
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Fade-only transitions (ROADMAP E3). All are pure composition — every renderer
 * already honors `StyleSpec.opacity` and stacks `Box` children, so no renderer
 * changes were needed. Slide/expand is deferred until a size/offset modifier
 * exists (tracked as a follow-up in the plan).
 */

/** Enter transition: fades composed content in from its current alpha to 1. */
@Immutable
public data class FadeIn(public val spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150))

/** Exit transition: fades composed content out, then removes it from composition. */
@Immutable
public data class FadeOut(public val spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150))

public fun fadeIn(spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150)): FadeIn = FadeIn(spec)
public fun fadeOut(spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150)): FadeOut = FadeOut(spec)

/** One currently-composed state in a [Crossfade]. */
private class CrossfadeEntry<T>(val state: T, initialAlpha: Float = 0f) {
    val alpha = Animatable(initialAlpha, FloatToVector)
}

/**
 * Crossfades between content for different [targetState]s: the outgoing content
 * fades out concurrently while the incoming content fades in over it
 * (inside a stacked `Box`), then is removed.
 */
@Composable
@BirchComposable
public fun <T> Crossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    animationSpec: AnimationSpec<Float> = TweenSpec(durationMillis = 300),
    content: @Composable @BirchComposable (T) -> Unit,
) {
    val entries = remember {
        mutableStateListOf(CrossfadeEntry(targetState, initialAlpha = 1f))
    }

    LaunchedEffect(targetState, animationSpec) {
        val entry = entries.firstOrNull { it.state == targetState }
            ?: CrossfadeEntry(targetState, initialAlpha = 0f).also { entries.add(it) }
        val outgoing = entries.filter { it !== entry }
        if (outgoing.isEmpty() && entry.alpha.value == 1f && !entry.alpha.isRunning) {
            return@LaunchedEffect
        }
        // Fade every outgoing entry out concurrently with the incoming fade-in.
        // Running cleanup for all non-target entries here guarantees a superseded
        // effect never strands old entries at partial alpha.
        coroutineScope {
            for (e in outgoing) {
                launch {
                    e.alpha.animateTo(0f, animationSpec)
                    entries.remove(e)
                }
            }
            if (entry.alpha.value != 1f || entry.alpha.isRunning) {
                launch {
                    entry.alpha.animateTo(1f, animationSpec)
                }
            }
        }
    }

    Box(modifier = modifier) {
        for (entry in entries) {
            key(entry.state) {
                Box(style = style { opacity = entry.alpha.value }) {
                    content(entry.state)
                }
            }
        }
    }
}

/**
 * Fade-only [AnimatedVisibility]: entering fades in; exiting keeps the content
 * composed while its alpha animates to 0, then removes it from composition.
 */
@Composable
@BirchComposable
public fun AnimatedVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: FadeIn = fadeIn(),
    exit: FadeOut = fadeOut(),
    content: @Composable @BirchComposable () -> Unit,
) {
    var isShown by remember { mutableStateOf(visible) }
    val alpha = remember { Animatable(if (visible) 1f else 0f, FloatToVector) }

    LaunchedEffect(visible, enter, exit) {
        if (visible) {
            isShown = true
            if (alpha.value != 1f || alpha.isRunning) {
                alpha.animateTo(1f, enter.spec)
            }
        } else {
            if (alpha.value != 0f || alpha.isRunning) {
                alpha.animateTo(0f, exit.spec)
            }
            isShown = false
        }
    }

    if (isShown) {
        Box(modifier = modifier, style = style { opacity = alpha.value }) {
            content()
        }
    }
}

/** Convenience for rendering a subtree at an animated [State<Float>] opacity. */
@Composable
@BirchComposable
public fun Fade(
    opacity: State<Float>,
    modifier: Modifier = Modifier,
    content: @Composable @BirchComposable () -> Unit,
) {
    val fraction = opacity.value
    Box(modifier = modifier, style = style { this.opacity = fraction }) {
        content()
    }
}
