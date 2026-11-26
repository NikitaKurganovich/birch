# Android Renderer (`birch-android`)

`birch-android` is a **mirror renderer**: it runs your Birch UI inside a child Compose Runtime composition (targeting `BirchApplier`) and mirrors the resulting `BirchNode` tree into real Jetpack Compose UI composables (`foundation.layout.*`, `material3.*`).

## Entry points

### Hosting a full Activity (`setBirchContent`)

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import birch.android.setBirchContent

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

## How the mirror works

```text
  Parent Jetpack Compose UI
    └── BirchView { content() }
          ├── Child Composition(BirchApplier(rootNode), rememberCompositionContext())
          │     └── mutates BirchNode tree (snapshot-backed NodeProp<T> + SnapshotStateList)
          └── RenderNode(rootNode)
                └── reads node properties inside Compose UI -> automatic recomposition!
```

Because every `BirchNode` property in `birch-core` is backed by Compose `mutableStateOf` (`NodeProp<T>`) and children live in a `SnapshotStateList`, `RenderNode` subscribes automatically when reading `node.text`, `node.style`, `node.modifier`, or `node.children`. `birch-android` needs zero node property overrides and shares the parent Activity's recomposer and frame clock.

## Compose UI mapping

| Birch | Jetpack Compose UI |
|---|---|
| Root | `Box(Modifier.fillMaxSize())` (overlay root; children with `grow` fill size) |
| `Column` / `Row` | `foundation.layout.Column` / `Row` with 1:1 `Arrangement` and `Alignment` |
| `ScrollableColumn` | `Column` with `Modifier.verticalScroll(rememberScrollState())` |
| `LazyColumn` / `LazyRow` | `foundation.lazy.LazyColumn` / `LazyRow` pulling virtualized slots from `LazySlotManager` |
| `Box` | `foundation.layout.Box(contentAlignment)` + `BoxScope.align` / `fillMaxSize()` |
| `Text` | `material3.Text` |
| `Button` | `material3.Button` with `RoundedCornerShape`, `BorderStroke`, and `ButtonDefaults.buttonColors` |
| `Spacer` | `foundation.layout.Spacer` |
| `Modifier.scale` & `StyleSpec.opacity` | `visualLayer()` (`Modifier.graphicsLayer`) placed **outermost** so paint transforms alongside content |
| `Modifier.safeArea` | `WindowInsets.systemBars.union(WindowInsets.displayCutout).only(...)` (excludes IME) |
| `LocalDeviceTheme` | `rememberDeviceTheme()` observing `LocalConfiguration.current.uiMode` |

## Known nuances

- **Paint order:** `visualLayer()` → `paintModifier()` → `toAndroidxModifier()` → `extraModifier`. This ensures backgrounds cover structural padding (matching CSS) and scale/opacity affect backgrounds too.
- **`Paint.Gradient` angle:** Maps to `Brush.linearGradient(colors)` (custom `angleDegrees` is ignored in v1).
- **`FrameMonitor`:** Because Android delegates frames to the host Compose UI recomposer, `FrameMonitor` is not fed directly (FPS shows `0` in `DevOverlay`).

## Key files & symbols

- `birch-android/src/main/kotlin/birch/android/BirchView.kt` — `BirchView`, `ComponentActivity.setBirchContent`, `RenderNode` (internal)
- `birch-android/src/main/kotlin/birch/android/LazyListMirror.kt` — `AndroidLazyListNode` (internal)
- `birch-android/src/main/kotlin/birch/android/Mapping.kt` — `paintModifier`, `visualLayer`, `toAndroidxModifier`, `backgroundBrush` (all internal)
- `birch-android/src/main/kotlin/birch/android/DeviceThemeAndroid.kt` — `rememberDeviceTheme`
- `samples/birch/android/src/main/kotlin/birch/example/android/MainActivity.kt` — Sample Android Activity
