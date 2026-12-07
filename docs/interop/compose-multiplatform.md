# Compose Multiplatform Interop (`birch-compose`)

`:birch-compose` provides bidirectional interoperability between **Birch** (`birch-core`) and **Compose Multiplatform (CMP)** across Android, Desktop JVM, iOS, and Web (`js` and `wasmJs`).

Use it to:
- **Embed Birch inside existing CMP screens** with `BirchView` (`ComposeDirect` zero-mirror rendering or opt-in `NativeIfAvailable`).
- **Embed CMP widgets inside Birch screens** with `ComposeView` (for example, Material 3 `DatePicker`, `Slider`, `TextField`, or third-party CMP components).
- **Migrate incrementally** between CMP and Birch with arbitrary nesting (`CMP -> Birch -> CMP -> ...`) and shared `mutableStateOf` / ViewModel state.

## Gradle setup

Add `:birch-compose` alongside `:birch-core` in any shared module (or platform source set) that uses interop:

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":birch-core"))
            implementation(project(":birch-compose"))
        }
    }
}
```

> **Bundle-size tip:** `:birch-core`, `:birch-animation`, `:birch-web`, `:birch-ios`, and `:birch-gtk` have zero Compose UI / Skiko dependencies. Apps that do not depend on `:birch-compose` pay zero Skiko binary or Wasm bundle overhead.

## Birch inside CMP: `BirchView`

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.babananick.birch.compose.BirchRenderMode
import dev.babananick.birch.compose.BirchView
import dev.babananick.birch.compose.toBirchTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column as BirchColumn
import dev.babananick.birch.core.widgets.Text as BirchText

@Composable
fun ProfileCard(name: String, onEdit: () -> Unit) {
    Column(Modifier.padding(16.dp)) {
        Text("CMP Header", style = MaterialTheme.typography.titleMedium)

        BirchView(
            modifier = Modifier.fillMaxWidth(),
            renderMode = BirchRenderMode.ComposeDirect, // default
            theme = MaterialTheme.colorScheme.toBirchTheme(),
        ) {
            BirchColumn(arrangement = Arrangement.spacedBy(8.dp)) {
                BirchText(name)
                Button(onClick = onEdit) {
                    BirchText("Edit")
                }
            }
        }
    }
}
```

### Render modes (`BirchRenderMode`)

| Mode | Behavior | When to use |
|---|---|---|
| `BirchRenderMode.ComposeDirect` *(default)* | Emits Birch widgets directly into CMP's active `UiApplier` via `LocalBirchDirectRenderer` without allocating `BirchNode`s or a child `Composition`. | Default everywhere (Android, Desktop JVM, iOS, Web). Wraps intrinsic height cleanly in `LazyColumn`, avoids WebGL/Metal duplication and z-order glitches. |
| `BirchRenderMode.NativeIfAvailable` | Hosts native Birch (`HtmlElementView` on Web, `UIKitView` on iOS) using a `LinkedBirchComposition` attached to CMP's `Recomposer`. Falls back to `ComposeDirect` on Android & Desktop JVM. | Only when you specifically need native DOM/UIKit widget peers inside a CMP surface. |

## CMP inside Birch: `ComposeView`

```kotlin
import androidx.compose.material3.DatePicker
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import dev.babananick.birch.compose.ComposeView
import dev.babananick.birch.compose.toMaterialColorScheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text

@Composable
fun BookingScreen(selectedDate: MutableState<Long?>) {
    Column(
        modifier = Modifier.grow(1f).padding(16.dp),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Choose date")

        ComposeView(modifier = Modifier.height(380.dp)) {
            val dateState = rememberDatePickerState(initialSelectedDateMillis = selectedDate.value)
            LaunchedEffect(dateState.selectedDateMillis) {
                selectedDate.value = dateState.selectedDateMillis
            }
            MaterialTheme(colorScheme = LocalBirchTheme.current.toMaterialColorScheme()) {
                DatePicker(state = dateState)
            }
        }

        Button(onClick = { /* confirm */ }) {
            Text("Confirm")
        }
    }
}
```

## Theme & unit bridges

`:birch-compose` provides opt-in converters in package `dev.babananick.birch.compose`:
- `BirchTheme.toMaterialColorScheme()` / `BirchTheme.toMaterialColorScheme(isDark)` — maps `BirchPresetThemes` tokens and default style slots to a Material 3 `ColorScheme`.
- `ColorScheme.toBirchTheme(radius = 12.dp)` — derives a `BirchTheme` from an enclosing Material 3 `ColorScheme`.
- `BirchColor.toComposeColor()` / `ComposeColor.toBirchColor()`
- `BirchDp.toComposeDp()` / `ComposeDp.toBirchDp()`

## Compile-time applier safety (`@BirchComposable`)

All Birch widget composables (`Box`, `Column`, `Row`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, `Text`, `Button`, `Switch`, `Checkbox`, `RadioButton`, `Spacer`, `Host`, `DevOverlay`) and `ComposeView` are annotated with `@BirchComposable` (`@ComposableTargetMarker`).

- **Regular screens and containers only need `@Composable`:** `@BirchComposable` is a `@ComposableTargetMarker` (like Compose UI's `@UiComposable`), not a replacement for `@Composable`. The Compose compiler infers the Birch target automatically from the Birch widgets a `@Composable` function calls — including reusable slot containers (`fun AppCard(content: @Composable () -> Unit)`) — while still flagging accidental mixing of Birch and CMP widgets without a `BirchView` / `ComposeView` boundary.
- **Declarations without a body (`@file:BirchComposable` and `BirchContent`):** When writing `interface`, `abstract`, or `expect` composables, custom `ComposeNode` primitives, or stored slot lambdas:
  - Add `@file:BirchComposable` once at the top of the file so every `@Composable` declaration inside it targets Birch without repeating `@BirchComposable` on each function.
  - Use `BirchContent` (`typealias BirchContent = @Composable @BirchComposable () -> Unit`) for stored UI slots in data models, interfaces, or custom host entry-point wrappers:

```kotlin
@file:BirchComposable

package com.example.ui

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchContent

interface CardRenderer {
    @Composable
    fun Render()
}

data class SectionItem(
    val title: String,
    val content: BirchContent,
)
```

- Node-less runtime utilities (`rememberPresetTheme()`, `rememberLazyListState()`, `animateFloatAsState()`, `animateDpAsState()`, `animateColorAsState()`) remain open-target and work in both Birch and CMP compositions.

## Platform behavior & caveats

- **Android & Desktop JVM:** `BirchView` and `ComposeView` always run inside the single enclosing `UiApplier` with zero extra `View` or surface allocation. `:birch-android` delegates directly to `:birch-compose` (zero Skiko dependency on Android).
- **Web (`ComposeView` inside `startBirchWeb`):** Each native `ComposeView` mounts one `ComposeViewport(el)` backed by WebGL (browsers cap active WebGL contexts around 8–16) and bundles Skiko Web (~2–4 MB). Prefer one `ComposeView` per screen section rather than placing it inside every row of a `LazyColumn` or loop, and supply bounded sizing (`Modifier.height(...)` or `Modifier.grow(1f)`) when possible to avoid first-frame wrap-content relayout jumps.
- **iOS (`ComposeView` inside `BirchKit`):** Native `ComposeView` mounts an unopaque `ComposeUIView` (`opaque = false`) inside `BirchHostContainerView` (which handles responder-chain `UIViewController` parenting and `intrinsicContentSize`). Prefer `BirchKit.viewController { ... }` for root hosting and include `CADisableMinimumFrameDurationOnPhone = true` in `Info.plist`. For `BirchView(NativeIfAvailable)`, `UIKitView` uses `UIKitInteropInteractionMode.NonCooperative` so interactive Birch controls inside CMP scroll containers respond immediately.
- **Desktop Kotlin/Native (`birch-gtk`):** CMP Desktop targets JVM only, not Kotlin/Native. Apps shipping native GTK4 binaries alongside CMP targets should isolate `ComposeView` behind an `expect`/`actual` composable between `cmpMain` (`android`, `ios*`, `js`, `wasmJs`, optional `jvm`) and `nativeMain` (`linuxX64`, `macos*`, `mingwX64`).
- **Custom `CompositionLocal`s:** Never bridge `currentCompositionLocalContext` into a standalone CMP root — use `ComposeView(locals = arrayOf(...))` so CMP's `LocalDensity`, `LocalLayoutDirection`, and `LocalLifecycleOwner` stay intact.

## Examples & showcase app

See the unified cross-platform showcase under `samples/showcase/interop/` (`:samples:showcase:interop:shared`, `:samples:showcase:interop:app`, `:samples:showcase:interop:android`, `:samples:showcase:interop:gtk`, and `samples/showcase/interop/ios/`), featuring:
- Shared `@BirchExport("user-area")` `BirchScreen` (`UserAreaScreen`) with `BackHandler` and `NativeSlot("native-widget")` hosted inside CMP (`NativeScreenInteropDemo`), HTML/JS/Wasm Shadow DOM + Light DOM `<slot>`, Android Compose (`UserAreaBirchView`) & Legacy `ViewGroup` (`BirchAndroidView`), C11 GTK4 host, and UIKit / Direct SwiftUI.
- Recursive bidirectional `Birch -> ComposeView (Material 3) -> BirchView` nesting and `toMaterialColorScheme()` / `toBirchTheme()` theme syncing (`BidirectionalInteropDemo`).
- Enclosing CMP screens hosting `BirchView` islands with live `BirchRenderMode` switching (`CmpHostingBirchDemo`).
- Birch screens using `ComposeView` escape hatches for `OutlinedTextField`, `FilterChip`, `LinearProgressIndicator`, and `LazyVerticalGrid` (`EscapeHatchWidgetsDemo`).

## Incremental CMP → Birch migration playbook

1. Add `:birch-compose` to your shared `commonMain` module.
2. Convert leaf cards and components to Birch and embed them in existing CMP screens with `BirchView(theme = MaterialTheme.colorScheme.toBirchTheme())`.
3. Flip entire screens to Birch while keeping mature CMP components wrapped in `ComposeView`.
4. Switch host entry points (`setBirchContent`, `startBirchWeb`, `BirchKit.viewController`) once root shells are Birch.
5. Remove remaining `ComposeView` islands and drop `:birch-compose` to reclaim pure-Birch binary and Web bundle sizes.
