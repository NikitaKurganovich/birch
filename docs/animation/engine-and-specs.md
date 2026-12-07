# Animation Engine & Specs

This deep dive explains how `:birch-animation` works internally — `Animatable<T>`, cancellation-based interruption, spring physics, cubic-bezier easing, and custom `TwoWayConverter<T>` implementations. For everyday usage, start with [Animations Overview](animations.md).

## Why Birch implements its own vector engine

`androidx.compose.animation:animation-core` hard-depends on Compose UI (`MotionDurationScale`, `InfiniteAnimationPolicy`, `ui-graphics`, `ui-util`) and only publishes `android`, `jvmStubs`, and `linuxx64Stubs` (whose stubs throw `NotImplementedError`), while JetBrains' `org.jetbrains.compose.animation:animation-core` omits Linux/Windows Native (`linuxX64`, `mingwX64`) and pulls in Compose UI + Skiko across Birch's 11 targets. `:birch-animation` instead implements compact 1-D vector interpolation (`AnimationVector`) directly on top of `androidx.compose.runtime.MonotonicFrameClock`.

## `Animatable<T>`

`Animatable<T>(initialValue, converter)` implements Compose's `State<T>` (`value` is snapshot-backed, so reading it recomposes callers per frame):

```kotlin
val progress = remember { Animatable(0f, FloatToVector) }

LaunchedEffect(trigger) {
    progress.snapTo(0f)
    progress.animateTo(1f, tween(durationMillis = 400, easing = EaseOutEasing))
}
```

Key properties and methods:
- `value: T` — Current animated value (snapshot `State<T>`).
- `targetValue: T` — Target of the latest `animateTo` or `snapTo`.
- `isRunning: Boolean` — `true` while an `animateTo` loop is active.
- `suspend fun animateTo(target: T, spec: AnimationSpec<T> = tween())` — Drives `value` from its current position toward `target` using `currentCoroutineContext()[MonotonicFrameClock]`.
- `suspend fun snapTo(target: T)` — Cancels any running animation and jumps immediately to `target`.
- `suspend fun stop()` — Cancels any running animation, leaving `value` in place.

### Interruption model

`Animatable` increments a monotonic `generation` token and cancels the previous `activeJob` with `CancellationException("Animation superseded")` (`supersede` in `Animatable.kt`). Any earlier running loop cancels or observes `token != generation` on its next frame boundary and exits cleanly, while the new call continues smoothly from the current `state.value`.

## `AnimationSpec<T>` implementations

| Spec | Parameters | Execution model |
|---|---|---|
| `TweenSpec<T>` | `durationMillis = 300`, `delayMillis = 0`, `easing = FastOutSlowInEasing` | Anchors `startNanos` on the first frame tick, computes clamped fraction in `0f..1f`, transforms via `easing`, and linearly interpolates vectors |
| `SpringSpec<T>` | `dampingRatio = 1f`, `stiffness = 1500f`, `visibilityThreshold: T? = null` | Exact closed-form analytical damped harmonic oscillator per vector component (`stepAnalyticalSpring` in `Animatable.kt`, handling underdamped, critically damped, and overdamped regimes — unconditionally stable for any frame step `dt >= 0`). Settles only when **both** displacement and velocity fall within threshold (`Spring.DefaultVisibilityThreshold = 0.01f`), then snaps cleanly to `target` |
| `SnapSpec<T>` | `delayMillis = 0` | Optional `kotlinx.coroutines.delay`, then assigns `target` immediately |

## `Easing` & `CubicBezierEasing`

`Easing` is a `fun interface` mapping `fraction: Float` (`0f..1f`) to progress:

- `LinearEasing` — Identity (`fraction`).
- `FastOutSlowInEasing` — `CubicBezierEasing(0.4f, 0f, 0.2f, 1f)` (Material standard curve).
- `EaseOutEasing` — `CubicBezierEasing(0f, 0f, 0.58f, 1f)`.
- `CubicBezierEasing(x1, y1, x2, y2)` — Solves `x(t) = fraction` via 8 iterations of Newton–Raphson with a 24-step bisection fallback when slope is near zero or Newton leaves `[0, 1]`.

## Custom `TwoWayConverter<T>`

Built-in converters are `FloatToVector`, `DpToVector`, and `ColorToVector` (4-component linear sRGB ARGB). You can animate custom types by implementing `TwoWayConverter<T>` and constructing vectors with the public `AnimationVector(vararg values: Float)` factory.

## Key files & symbols

- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/Animatable.kt` — `Animatable`
- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/LazyListScrollAnimation.kt` — `LazyListState.animateScrollToItem`
- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/AnimationSpec.kt` — `AnimationVector`, `TwoWayConverter`, `FloatToVector`, `DpToVector`, `ColorToVector`, `AnimationSpec`, `TweenSpec`, `SpringSpec`, `SnapSpec`, `Spring`
- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/Easing.kt` — `Easing`, `LinearEasing`, `FastOutSlowInEasing`, `EaseOutEasing`, `CubicBezierEasing`
- `birch-animation/src/jvmTest/kotlin/dev/babananick/birch/animation/AnimatableTest.kt` — Unit tests for tween, spring, interruption, and converters
- `birch-animation/src/jvmTest/kotlin/dev/babananick/birch/animation/LazyScrollAnimationTest.kt` — Unit tests for `animateScrollToItem`
