# Birch

**Declarative UI for Kotlin Multiplatform, rendered natively everywhere.**

Birch runs on the **Compose Runtime only** (`androidx.compose.runtime` — no Compose UI or Skia in shared code) and renders your widget tree with each platform's own toolkit:

| Target | Renderer | Module |
|---|---|---|
| **Web (`js` IR + `wasmJs`)** | Native DOM via `kotlinx-browser` | `birch-web` |
| **Android** | Jetpack Compose UI mirror renderer | `birch-android` |
| **Desktop (raylib)** | raylib immediate-mode renderer (Kotlin/Native) | `birch-raylib` |
| **Desktop (GTK4)** | Native GTK4 widgets + `GtkCssProvider` (Kotlin/Native) | `birch-gtk` |
| **iOS** | UIKit peers (`BirchKit`) + SwiftUI bridge (Phase 2 scaffold) | `birch-ios`, `birch-swiftui` |

One shared composable renders natively on every target:

```kotlin
@Composable
fun CounterApp() {
    var count by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier.safeArea().padding(all = 24.dp).grow(1f),
        arrangement = Arrangement.spacedBy(16.dp),
        alignment = Alignment.Center,
    ) {
        Text("Taps: $count", textStyle = TextStyle(fontSize = 18.dp))
        Button(onClick = { count++ }) { Text("Increment") }
    }
}
```

## Documentation

Read the hosted docs at **[nikitakurganovich.github.io/birch](https://nikitakurganovich.github.io/birch/)** (also available for LLMs at `/llms.txt` and `/toc.md`), or browse locally starting at the **[Table of Contents](docs/toc.md)** — every topic lives in a short, focused page designed for both humans and LLMs.

- **[Quick Start](docs/getting-started/quick-start.md)** — Write a composable and mount it on any platform.
- **[Environment Setup](docs/getting-started/environment-setup.md)** — JDK 21, Android SDK, raylib, GTK4, and Xcode setup.
- **[Running the Samples & Tests](docs/getting-started/running-samples.md)** — Run the Birch & native demo galleries and unit tests.
- **[Native vs. Birch Comparison](samples/COMPARISON.md)** — Binary size, build time, RAM, and frame/latency comparison.
- **[Mental Model](docs/core/mental-model.md)** — How Birch turns composables into native platform UI.
- **[Built-in Widgets](docs/core/widgets.md)** · **[Modifiers](docs/layout/modifiers.md)** · **[Themes & Typed Tokens](docs/styling/themes-and-tokens.md)** · **[Animations](docs/animation/animations.md)**
- **[Renderers Overview](docs/renderers/overview.md)** · **[Roadmap & Plans](docs/plans/roadmap.md)**

## Quick commands

Requires **JDK 21**:

```bash
./gradlew :birch-core:jvmTest :birch-animation:jvmTest   # unit tests
./gradlew :birch-gtk:linuxX64Test                         # GTK4 desktop unit tests (Linux; needs GTK4)
./gradlew :samples:birch:app:jsBrowserDevelopmentRun     # Birch web sample (http://localhost:8080)
./gradlew :samples:birch:android:assembleDebug           # Birch Android APK
./gradlew :samples:birch:raylib:runDebugExecutableLinuxX64 # Birch raylib desktop sample (Linux; needs raylib)
./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64    # Birch GTK4 desktop sample (Linux; needs GTK4)
open samples/birch/ios/BirchExample.xcodeproj            # Birch iOS sample (macOS + Xcode)

make -C samples/native/desktop run                       # Native C + raylib desktop sample
./gradlew :samples:native:android:assembleDebug          # Native Jetpack Compose Android APK
```

For the full run matrix (including native Web/Desktop/Android samples), IDE run configurations, and troubleshooting, see [Running the Samples & Tests](docs/getting-started/running-samples.md).
