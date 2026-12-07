# Animations Overview

The `:birch-animation` module brings Compose-style declarative animations to every Birch target (Web, Android, Desktop, iOS, JVM) using only `birch-core` and `androidx.compose.runtime` — no Compose UI dependency.

## State-based animations (`animate*AsState`)

For most UI motion, pass a target value to one of the `animate*AsState` composables. Whenever `targetValue` changes, Birch smoothly animates from the current value to the new target (even if an animation is already mid-flight):

```kotlin
import androidx.compose.runtime.*
import dev.babananick.birch.animation.*
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.*
import dev.babananick.birch.core.widgets.*

@Composable
fun AnimatedCard() {
    var expanded by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (expanded) 1.25f else 1f,
        spec = spring(stiffness = 400f),
    )
    val gap by animateDpAsState(
        targetValue = if (expanded) 24.dp else 8.dp,
        spec = tween(durationMillis = 250),
    )
    val tint by animateColorAsState(
        targetValue = if (expanded) Color(0xFF3D5AFEu) else Color(0xFF8E99B0u),
        spec = tween(durationMillis = 200),
    )

    Column(arrangement = Arrangement.spacedBy(gap), alignment = Alignment.Center) {
        Box(
            modifier = Modifier.size(120.dp, 64.dp).scale(scale),
            style = style { background = SolidColor(tint); cornerRadius = 10.dp },
        )
        Button(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Reset" else "Expand")
        }
    }
}
```

### Available helpers

| Composable | Animates | Default `spec` |
|---|---|---|
| `animateFloatAsState(targetValue, spec)` | `Float` | `spring()` |
| `animateDpAsState(targetValue, spec)` | `Dp` | `spring()` |
| `animateColorAsState(targetValue, spec)` | `Color` (linear sRGB ARGB) | `spring()` |
| `animateValueAsState(targetValue, converter, spec)` | Any custom type `T` with a `TwoWayConverter<T>` | *(required)* |

### Quick spec factories

- `spring(dampingRatio = 1f, stiffness = 1500f, visibilityThreshold = null)` — Physics-based spring; feels natural on mid-flight interruptions.
- `tween(durationMillis = 300, delayMillis = 0, easing = FastOutSlowInEasing)` — Fixed-duration curve.
- `snap(delayMillis = 0)` — Instant jump (optionally delayed).

## How frames are driven

Every Birch host installs a `MonotonicFrameClock` in its composition coroutine context (`requestAnimationFrame` on web, Choreographer via Compose on Android, `GdkFrameClock` on GTK4, `CADisplayLink` on iOS). `birch-animation` reads that clock automatically — no platform-specific setup is required.

## Going deeper

- Want `Crossfade` and `AnimatedVisibility`? Read [Transitions & Visibility](transitions.md).
- Want manual `Animatable<T>`, custom `TwoWayConverter`, spring physics details, or `CubicBezierEasing`? Read [Animation Engine & Specs](engine-and-specs.md).

## Key files & symbols

- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/AnimateAsState.kt` — `animateFloatAsState`, `animateDpAsState`, `animateColorAsState`, `animateValueAsState`, `tween`, `spring`, `snap`
- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/AnimationDemo.kt` — `AnimationDemo`
