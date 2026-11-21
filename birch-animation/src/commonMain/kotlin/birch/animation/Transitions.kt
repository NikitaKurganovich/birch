package birch.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.style.StyleSpec
import birch.core.style.style
import birch.core.ui.Modifier
import birch.core.widgets.Box

/**
 * Fade-only transitions (ROADMAP E3). All are pure composition — every renderer
 * already honors `StyleSpec.opacity` and stacks `Box` children, so no renderer
 * changes were needed. Slide/expand is deferred until a size/offset modifier
 * exists (tracked as a follow-up in the plan).
 */

/** Enter transition: fades composed content in from its current alpha to 1. */
public class FadeIn(public val spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150))

/** Exit transition: fades composed content out, then removes it from composition. */
public class FadeOut(public val spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150))

public fun fadeIn(spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150)): FadeIn = FadeIn(spec)
public fun fadeOut(spec: AnimationSpec<Float> = TweenSpec(durationMillis = 150)): FadeOut = FadeOut(spec)

/** One currently-composed state in a [Crossfade]. */
private class CrossfadeEntry<T>(val state: T) {
    val alpha = Animatable(0f, FloatToVector)
}

/**
 * Crossfades between content for different [targetState]s: the outgoing content
 * stays composed at full alpha while the incoming content fades in over it
 * (inside a stacked `Box`), then is removed.
 */
@Composable
public fun <T> Crossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    animationSpec: AnimationSpec<Float> = TweenSpec(durationMillis = 300),
    content: @Composable (T) -> Unit,
) {
    val entries = remember { mutableStateListOf<CrossfadeEntry<T>>() }

    LaunchedEffect(targetState, animationSpec) {
        val entry = entries.firstOrNull { it.state == targetState }
            ?: CrossfadeEntry(targetState).also { entries.add(it) }
        // Fade every other entry out, then remove it. Doing this HERE (not only
        // after the fade-in completes) means a superseded effect can never strand
        // old entries at partial alpha: the newest effect always re-runs this
        // cleanup loop for whatever is left over.
        for (e in entries.toList()) {
            if (e === entry) continue
            e.alpha.animateTo(0f, animationSpec)
            entries.remove(e)
        }
        entry.alpha.animateTo(1f, animationSpec)
    }

    Box(modifier = modifier) {
        for (entry in entries) {
            Box(style = style { opacity = entry.alpha.value }) {
                content(entry.state)
            }
        }
    }
}

/**
 * Fade-only [AnimatedVisibility]: entering fades in; exiting keeps the content
 * composed while its alpha animates to 0, then removes it from composition.
 */
@Composable
public fun AnimatedVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: FadeIn = fadeIn(),
    exit: FadeOut = fadeOut(),
    content: @Composable () -> Unit,
) {
    var isShown by remember { mutableStateOf(visible) }
    val alpha = remember { Animatable(if (visible) 1f else 0f, FloatToVector) }

    LaunchedEffect(visible) {
        if (visible) {
            isShown = true
            alpha.animateTo(1f, enter.spec)
        } else {
            alpha.animateTo(0f, exit.spec)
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
public fun Fade(
    opacity: State<Float>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val fraction = opacity.value
    Box(modifier = modifier, style = style { this.opacity = fraction }) {
        content()
    }
}
