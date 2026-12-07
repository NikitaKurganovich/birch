# Quick Start

Write your UI once in Kotlin Multiplatform `commonMain` using Birch composables, then mount that same composable on Web, Android, Desktop, or iOS. Birch uses only `androidx.compose.runtime` — no Compose UI or Skia dependency in shared code.

## 1. Write a shared composable

Every Birch UI is a standard `@Composable` function built from `dev.babananick.birch.core.widgets.*`, `dev.babananick.birch.core.ui.*`, and `dev.babananick.birch.core.style.*`.

```kotlin
import androidx.compose.runtime.*
import dev.babananick.birch.core.ui.*
import dev.babananick.birch.core.widgets.*

@Composable
fun CounterApp() {
    var count by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier.safeArea().padding(all = 24.dp).grow(1f),
        arrangement = Arrangement.spacedBy(16.dp),
        alignment = Alignment.Center,
    ) {
        Text(
            text = "Taps: $count",
            textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.Bold),
        )
        Row(arrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { count-- }) { Text("Decrement") }
            Button(onClick = { count++ }) { Text("Increment") }
        }
    }
}
```

Key things to notice:
- State uses normal Compose Runtime APIs (`remember`, `mutableStateOf`, `LaunchedEffect`).
- Layout structure goes in `Modifier` (`padding`, `grow`, `safeArea`); paint goes in `style { }` (see [Modifier vs. Style](../styling/modifier-vs-style.md)).
- `Column` and `Row` use `Arrangement.spacedBy(...)` for gaps rather than a `spacing` parameter.

## 2. Mount on each platform

Each platform module provides a thin host entry point that creates the platform `WidgetFactory`, frame clock, and root container.

### Web (`birch-web` — js IR & wasmJs)

```kotlin
import dev.babananick.birch.web.startBirchWeb

fun main() {
    startBirchWeb(containerId = "birch-root") {
        CounterApp()
    }
}
```

### Android (`birch-android`)

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import dev.babananick.birch.android.setBirchContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setBirchContent { CounterApp() }
    }
}
```

You can also embed `BirchView { CounterApp() }` inside an existing Jetpack Compose UI hierarchy.

### Desktop (`birch-gtk` — Linux / macOS / Windows)

```kotlin
import dev.babananick.birch.gtk.BirchGtk

fun main() {
    BirchGtk.runWindow(title = "Birch Counter", width = 420, height = 520) {
        CounterApp()
    }
}
```

### iOS (`birch-ios` — UIKit or SwiftUI)

Because `@Composable` functions are not directly callable from Swift, expose a tiny Kotlin facade in `iosMain`:

```kotlin
import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.BirchKitHost
import dev.babananick.birch.ios.swiftui.SwiftUIBridge

object MyApp {
    fun start(): BirchKitHost = BirchKit.start { CounterApp() }
    fun startSwiftUI(bridge: SwiftUIBridge): BirchKitHost =
        BirchKit.startSwiftUI(bridge) { CounterApp() }
}
```

Then mount `host.view` in your `UIViewController` (see [iOS UIKit Renderer](../renderers/ios-uikit.md) or [iOS SwiftUI Renderer](../renderers/ios-swiftui.md)).

## Next steps

- Set up your local toolchains in [Environment Setup](environment-setup.md).
- Run the interactive gallery in [Running the Samples & Tests](running-samples.md).
- Understand how Birch works under the hood in [Mental Model](../core/mental-model.md).

## Key files & symbols

- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/CounterApp.kt` — `CounterApp`
- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/BirchWeb.kt` — `startBirchWeb`
- `birch-android/src/main/kotlin/dev/babananick/birch/android/BirchView.kt` — `BirchView`, `ComponentActivity.setBirchContent`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/BirchKit.kt` — `BirchKit.start`, `BirchKit.startSwiftUI`, `BirchKitHost`
