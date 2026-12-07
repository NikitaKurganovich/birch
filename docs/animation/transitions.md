# Transitions & Visibility

`:birch-animation` provides pure-composition transition containers built on `Box` stacking and `StyleSpec.opacity`. Because every Birch renderer honors `Box` and `opacity`, transitions work identically across platforms without renderer-specific code.

## `Crossfade`

Transitions smoothly between views representing different states. Outgoing content fades out before being removed, while incoming content fades in inside a stacked `Box`:

```kotlin
import dev.babananick.birch.animation.Crossfade
import dev.babananick.birch.animation.tween

var tab by remember { mutableStateOf(0) }

Crossfade(
    targetState = tab,
    animationSpec = tween(durationMillis = 300),
) { activeTab ->
    when (activeTab) {
        0 -> Text("Overview")
        else -> Text("Settings")
    }
}
```

If `targetState` changes rapidly while a crossfade is still running, the newest `LaunchedEffect` cleans up all stale entries so old views are never stranded at partial opacity.

## `AnimatedVisibility`

Fades content in when `visible` becomes `true`, and keeps content composed while fading out to `0f` before removing it from the tree:

```kotlin
import dev.babananick.birch.animation.AnimatedVisibility
import dev.babananick.birch.animation.fadeIn
import dev.babananick.birch.animation.fadeOut
import dev.babananick.birch.animation.tween

AnimatedVisibility(
    visible = showBanner,
    enter = fadeIn(tween(durationMillis = 200)),
    exit = fadeOut(tween(durationMillis = 150)),
) {
    Text("Saved successfully")
}
```

Both `fadeIn(...)` and `fadeOut(...)` default to `TweenSpec(durationMillis = 150)`.

> **v1 scope:** `AnimatedVisibility` is fade-only today. Slide and expand transitions are deferred until an offset modifier lands (see [Roadmap & Design Decisions](../plans/roadmap.md)).

## `Fade`

A lightweight helper that renders any subtree using an existing `State<Float>` opacity without managing its own animation lifecycle:

```kotlin
val alpha = animateFloatAsState(if (dimmed) 0.4f else 1f)
Fade(opacity = alpha) {
    Text("Subtle caption")
}
```

## Combining animations with `Modifier.scale`

Because `Modifier.scale` is visual-only (it does not alter layout bounds), scaling a widget inside a tight `Column` can overlap siblings. If you want neighbors to shift smoothly as a widget scales, wrap it in a sized `Box` whose dimensions track the same animated factor (as in `AnimationDemo`):

```kotlin
val animatedScale by animateFloatAsState(scale, spring(stiffness = 400f))

Box(
    modifier = Modifier
        .width((animatedScale * 100).dp)
        .height((animatedScale * 60).dp),
    alignment = Alignment2D.Center,
) {
    Box(
        modifier = Modifier.size(100.dp, 60.dp).scale(animatedScale),
        alignment = Alignment2D.Center,
        style = style { background = SolidColor(Color(0xFF3D5AFEu)); cornerRadius = 8.dp },
    ) {
        Text("Scaled", textStyle = TextStyle(color = Color.White))
    }
}
```

## Key files & symbols

- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/Transitions.kt` — `Crossfade`, `AnimatedVisibility`, `Fade`, `FadeIn`, `FadeOut`, `fadeIn`, `fadeOut`
- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/AnimationDemo.kt` — `AnimationDemo`
