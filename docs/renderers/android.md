# Android Renderer (`birch-android`)

`birch-android` is a thin Android compatibility facade over [`:birch-compose`](../interop/compose-multiplatform.md), rendering Birch composables **directly into Jetpack Compose UI's `UiApplier`** via `LocalBirchDirectRenderer` (zero `BirchNode` mirroring, zero child `Composition`, zero blank first frame).

On Android, `org.jetbrains.compose.*` Gradle coordinates resolve directly to Google's `androidx.compose.*` artifacts with **zero Skiko dependency**.

## Entry points

### Hosting a full Activity (`setBirchContent`)

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import dev.babananick.birch.android.setBirchContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent {
            MyApp()
        }
    }
}
```

`setBirchContent` wraps `BirchView` in `MaterialTheme` so unstyled Material-backed widgets (like `Button`) resolve sensible fallback colors. Call `enableEdgeToEdge()` beforehand and use `Modifier.safeArea()` on your root container for system-bar insets.

### Embedding inside an existing Compose UI screen (`BirchView`)

```kotlin
@Composable
fun HybridScreen() {
    // Inside any Jetpack Compose UI tree
    BirchView {
        MyBirchWidget()
    }
}
```

An overload accepting `modifier: Modifier` and `theme: BirchTheme?` is also provided, delegating straight to `dev.babananick.birch.compose.BirchView` in `ComposeDirect` mode.

## How direct rendering works

```mermaid
flowchart TD
    Parent["Parent Jetpack Compose UI (UiApplier)"] --> View["BirchView { content() }"]
    View --> Provider["CompositionLocalProvider(LocalBirchDirectRenderer provides ComposeDirectRenderer)"]
    Provider --> Content["content() — Birch widgets emit directly into enclosing UiApplier!"]
```

Every core Birch widget checks `LocalBirchDirectRenderer.current` after resolving its `StyleSpec` and emits straight into Compose UI without allocating `BirchNode`, `NodeProp`, or a child `Composition`. Nested `ComposeView { ... }` blocks execute inline inside the exact same `UiApplier`.

## Compose UI mapping

| Birch | Jetpack Compose UI |
|---|---|
| `Box` | Custom `BirchBoxLayout` (`MeasurePolicy`) handling `grow` and `BoxScope.align` via `BirchChildLayoutData` |
| `Column` / `Row` | Custom `BirchLinearLayout` (`MeasurePolicy`) with 1:1 `Arrangement`, `Alignment`, and `SubcomposeLayout`-safe cross-axis fill |
| `ScrollableColumn` | `BirchLinearLayout` with `Modifier.verticalScroll(rememberScrollState())` between outer border-box paint and inner insets |
| `LazyColumn` / `LazyRow` | `foundation.lazy.LazyColumn` / `LazyRow` driven directly from `LazyItemProvider` |
| `Text` | `material3.Text` |
| `Button` | `material3.Button` with `RoundedCornerShape`, `BorderStroke`, and `ButtonDefaults.buttonColors` |
| `Switch` | `material3.Switch` (maps `style.foreground` to `checkedTrackColor`) |
| `Checkbox` | `material3.Checkbox` (maps `style.foreground` to `checkedColor`) |
| `RadioButton` | `material3.RadioButton` (maps `style.foreground` to `selectedColor`) |
| `Spacer` | `foundation.layout.Spacer` |
| `ComposeView` (`Host`) | Direct inline `BirchBoxLayout` clearing `LocalBirchDirectRenderer` and forwarding bridged locals |
| `Modifier.scale` & `StyleSpec.opacity` | `visualLayer()` (`Modifier.graphicsLayer`) placed **outermost** so paint transforms alongside content |
| `Modifier.safeArea` | `WindowInsets.systemBars.union(WindowInsets.displayCutout).only(...)` (excludes IME) |
| `LocalDeviceTheme` | `isSystemInDarkTheme()` (and `rememberDeviceTheme()` in `dev.babananick.birch.android`) |

## Known nuances

- **Paint & border-box order:** `birchChildLayoutData` → `visualLayer()` → `toComposeSizeModifier()` → `paintModifier()` → `toComposeInsetModifier()`. Outer explicit sizes match CSS `box-sizing: border-box` and backgrounds cover structural padding.
- **`Paint.Gradient` angle:** Maps to `Brush.linearGradient(colors)` (custom `angleDegrees` is ignored in v1).
- **`DevOverlay`:** Reads live `apply/s` and `changed/s` via `BirchDevTools.installObserver()`; `nodes` and `prop/s` report `"N/A (direct)"`, and `fps` reports `"N/A (hosted)"` when no `FrameMonitor` ticks are recorded.

## Key files & symbols

- `birch-android/src/main/kotlin/dev/babananick/birch/android/BirchView.kt` — `BirchView`, `ComponentActivity.setBirchContent` (compatibility facade)
- `birch-android/src/main/kotlin/dev/babananick/birch/android/DeviceThemeAndroid.kt` — `rememberDeviceTheme`
- `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeDirectRenderer.kt` — Direct `UiApplier` renderer
- `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/BirchLayout.kt` — `BirchLinearLayout`, `BirchBoxLayout`, `BirchChildLayoutData`
- `birch-compose/src/commonMain/kotlin/dev/babananick/birch/compose/ComposeLazyList.kt` — Direct `LazyColumn` / `LazyRow` implementation
- `samples/birch/android/src/main/kotlin/dev/babananick/birch/sample/birchandroid/MainActivity.kt` — Sample Android Activity
